use std::collections::HashSet;
use std::time::Duration;

use reqwest::Client;
use sarau_core::{Album, ArtistDiscographyCheck, MissingAlbum, Track};
use serde::Deserialize;

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const CACHE_TTL_MS: u64 = 7 * 24 * 60 * 60 * 1000;
const USER_AGENT: &str = "Sarau/0.5.1 (https://github.com/burillomom/sarau)";

/// Derives a concise audio format badge for an album from its tracks (e.g. "FLAC 24-bit", "FLAC", "MP3").
pub fn format_album_audio_label(tracks: &[Track]) -> Option<String> {
    let mut best_lossless: Option<(String, u32)> = None;
    let mut fallback: Option<String> = None;

    for t in tracks {
        let ext = t
            .suffix
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                t.content_type
                    .as_deref()
                    .and_then(|ct| ct.split('/').nth(1))
                    .map(|s| s.trim().to_ascii_uppercase())
            });
        let Some(mut fmt) = ext else {
            continue;
        };
        if fmt == "MPEG" {
            fmt = "MP3".into();
        } else if fmt == "MP4" || fmt == "M4A" {
            fmt = "AAC".into();
        } else if fmt == "X-FLAC" {
            fmt = "FLAC".into();
        } else if fmt == "X-WAV" {
            fmt = "WAV".into();
        }

        let is_lossless = matches!(
            fmt.as_str(),
            "FLAC" | "ALAC" | "WAV" | "AIFF" | "DSD" | "APE"
        );
        if is_lossless {
            let depth = t.bit_depth.unwrap_or(16);
            let replace = match &best_lossless {
                None => true,
                Some((_, d)) => depth > *d,
            };
            if replace {
                let label = if fmt == "FLAC" && depth >= 24 {
                    format!("FLAC {depth}-bit")
                } else {
                    fmt
                };
                best_lossless = Some((label, depth));
            }
        } else if fallback.is_none() {
            fallback = Some(fmt);
        }
    }

    best_lossless.map(|(l, _)| l).or(fallback)
}

/// Normalizes album titles for reliable matching against MusicBrainz release-groups.
pub fn normalize_album_title(raw: &str) -> String {
    let mut cleaned = String::with_capacity(raw.len());
    let mut paren_depth = 0usize;
    let mut bracket_depth = 0usize;
    for ch in raw.chars() {
        match ch {
            '(' => paren_depth += 1,
            ')' => paren_depth = paren_depth.saturating_sub(1),
            '[' => bracket_depth += 1,
            ']' => bracket_depth = bracket_depth.saturating_sub(1),
            _ if paren_depth == 0 && bracket_depth == 0 => cleaned.push(ch),
            _ => {}
        }
    }

    // Strip common trailing edition suffixes after " - " or ": ".
    let mut base = cleaned.trim();
    for sep in [" - ", " — ", " – "] {
        if let Some((head, tail)) = base.split_once(sep) {
            let tl = tail.to_ascii_lowercase();
            if tl.contains("deluxe")
                || tl.contains("remaster")
                || tl.contains("expanded")
                || tl.contains("edition")
                || tl.contains("anniversary")
                || tl.contains("special")
                || tl.contains("bonus")
            {
                base = head.trim();
            }
        }
    }

    let mut out = String::with_capacity(base.len());
    for ch in base.chars() {
        let mapped = match ch.to_ascii_lowercase() {
            'á' | 'à' | 'â' | 'ã' | 'ä' => 'a',
            'é' | 'è' | 'ê' | 'ë' => 'e',
            'í' | 'ì' | 'î' | 'ï' => 'i',
            'ó' | 'ò' | 'ô' | 'õ' | 'ö' => 'o',
            'ú' | 'ù' | 'û' | 'ü' => 'u',
            'ç' => 'c',
            'ñ' => 'n',
            c if c.is_ascii_alphanumeric() => c,
            c if c.is_whitespace() => ' ',
            _ => continue,
        };
        if mapped == ' ' && out.ends_with(' ') {
            continue;
        }
        out.push(mapped);
    }
    out.trim().to_owned()
}

pub fn compute_missing_albums(
    owned: &[Album],
    release_groups: &[MbReleaseGroup],
) -> (usize, usize, Vec<MissingAlbum>) {
    let owned_mbids: HashSet<String> = owned
        .iter()
        .filter_map(|a| a.musicbrainz_id.as_deref())
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty())
        .collect();
    let owned_titles: HashSet<String> = owned
        .iter()
        .map(|a| normalize_album_title(&a.name))
        .filter(|s| !s.is_empty())
        .collect();

    let mut seen_titles = HashSet::new();
    let mut total_studio = 0usize;
    let mut owned_studio = 0usize;
    let mut missing = Vec::new();

    for rg in release_groups {
        let is_album = rg
            .primary_type
            .as_deref()
            .is_some_and(|t| t.eq_ignore_ascii_case("Album"));
        let has_secondary = !rg.secondary_types.is_empty();
        if !is_album || has_secondary {
            continue;
        }
        let norm_title = normalize_album_title(&rg.title);
        if norm_title.is_empty() || !seen_titles.insert(norm_title.clone()) {
            continue;
        }

        total_studio += 1;
        let mbid_lower = rg.id.trim().to_ascii_lowercase();
        let is_owned = owned_mbids.contains(&mbid_lower) || owned_titles.contains(&norm_title);
        if is_owned {
            owned_studio += 1;
        } else {
            let release_date = rg
                .first_release_date
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned);
            let year = release_date
                .as_deref()
                .and_then(|d| d.get(0..4))
                .and_then(|y| y.parse::<u32>().ok());
            missing.push(MissingAlbum {
                mbid: rg.id.clone(),
                title: rg.title.clone(),
                year,
                release_date,
                cover_url: format!(
                    "https://coverartarchive.org/release-group/{}/front-250",
                    rg.id
                ),
            });
        }
    }

    missing.sort_by(|a, b| {
        b.year
            .unwrap_or(0)
            .cmp(&a.year.unwrap_or(0))
            .then_with(|| a.title.cmp(&b.title))
    });

    (total_studio, owned_studio, missing)
}

#[derive(Debug, Deserialize)]
struct MbArtistSearchResp {
    #[serde(default)]
    artists: Vec<MbArtistItem>,
}

#[derive(Debug, Deserialize)]
struct MbArtistItem {
    id: String,
    #[serde(default)]
    score: u32,
}

#[derive(Debug, Deserialize)]
struct MbReleaseGroupResp {
    #[serde(rename = "release-groups", default)]
    release_groups: Vec<MbReleaseGroup>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct MbReleaseGroup {
    pub id: String,
    pub title: String,
    #[serde(rename = "primary-type")]
    pub primary_type: Option<String>,
    #[serde(rename = "secondary-types", default)]
    pub secondary_types: Vec<String>,
    #[serde(rename = "first-release-date")]
    pub first_release_date: Option<String>,
}

#[derive(Debug, Deserialize)]
struct WikiSummaryResp {
    extract: Option<String>,
    #[serde(rename = "type")]
    summary_type: Option<String>,
}

pub async fn fetch_artist_discography(
    store: &SessionStore,
    artist_id: &str,
    artist_name: &str,
    existing_mbid: Option<&str>,
    owned_albums: &[Album],
    needs_bio: bool,
    lang: &str,
) -> ArtistDiscographyCheck {
    let cache_key = format!(
        "{artist_id}::{}",
        if lang.starts_with("pt") { "pt" } else { lang }
    );
    let now = now_ms();
    if let Some(cached_json) = store.get_artist_discography_cache(&cache_key, now, CACHE_TTL_MS) {
        if let Ok(parsed) = serde_json::from_str::<ArtistDiscographyCheck>(&cached_json) {
            return parsed;
        }
    }

    let Ok(http) = Client::builder()
        .user_agent(USER_AGENT)
        .timeout(Duration::from_secs(6))
        .build()
    else {
        return ArtistDiscographyCheck::default();
    };

    let mbid = match existing_mbid
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned)
    {
        Some(id) => Some(id),
        None => search_musicbrainz_artist(&http, artist_name).await,
    };

    let (total_studio_albums, owned_studio_albums, missing_albums) = if let Some(ref id) = mbid {
        let rgs = fetch_musicbrainz_release_groups(&http, id).await;
        if rgs.is_empty() {
            (0, 0, Vec::new())
        } else {
            compute_missing_albums(owned_albums, &rgs)
        }
    } else {
        (0, 0, Vec::new())
    };

    let biography = if needs_bio {
        fetch_wikipedia_summary(&http, artist_name, lang).await
    } else {
        None
    };

    let result = ArtistDiscographyCheck {
        musicbrainz_id: mbid,
        biography,
        total_studio_albums,
        owned_studio_albums,
        missing_albums,
    };

    if let Ok(json) = serde_json::to_string(&result) {
        store.save_artist_discography_cache(&cache_key, &json, now);
    }

    result
}

async fn search_musicbrainz_artist(http: &Client, artist_name: &str) -> Option<String> {
    let query = format!("artist:\"{}\"", artist_name.replace('"', ""));
    let resp = http
        .get("https://musicbrainz.org/ws/2/artist/")
        .query(&[("query", query.as_str()), ("fmt", "json"), ("limit", "1")])
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let parsed: MbArtistSearchResp = resp.json().await.ok()?;
    parsed
        .artists
        .into_iter()
        .find(|a| a.score >= 85)
        .map(|a| a.id)
}

async fn fetch_musicbrainz_release_groups(http: &Client, mbid: &str) -> Vec<MbReleaseGroup> {
    let resp = match http
        .get("https://musicbrainz.org/ws/2/release-group")
        .query(&[
            ("artist", mbid),
            ("type", "album"),
            ("limit", "100"),
            ("fmt", "json"),
        ])
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r,
        _ => return Vec::new(),
    };
    resp.json::<MbReleaseGroupResp>()
        .await
        .map(|r| r.release_groups)
        .unwrap_or_default()
}

async fn fetch_wikipedia_summary(http: &Client, artist_name: &str, lang: &str) -> Option<String> {
    let primary = if lang.starts_with("pt") {
        "pt"
    } else if lang.starts_with("es") {
        "es"
    } else {
        "en"
    };
    let langs = if primary == "en" {
        vec!["en"]
    } else {
        vec![primary, "en"]
    };

    for code in langs {
        let slug = urlencoding_slug(artist_name);
        let url = format!("https://{code}.wikipedia.org/api/rest_v1/page/summary/{slug}");
        let Ok(resp) = http.get(&url).timeout(Duration::from_secs(4)).send().await else {
            continue;
        };
        if !resp.status().is_success() {
            continue;
        }
        let Ok(data) = resp.json::<WikiSummaryResp>().await else {
            continue;
        };
        if data.summary_type.as_deref() == Some("disambiguation") {
            continue;
        }
        if let Some(extract) = data
            .extract
            .map(|s| s.trim().to_owned())
            .filter(|s| s.len() > 40)
        {
            return Some(extract);
        }
    }
    None
}

fn urlencoding_slug(raw: &str) -> String {
    let replaced = raw.trim().replace(' ', "_");
    url::form_urlencoded::byte_serialize(replaced.as_bytes()).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn track_with(suffix: &str, bit_depth: Option<u32>) -> Track {
        Track {
            id: "t1".into(),
            title: "Song".into(),
            artist: "Band".into(),
            artist_id: None,
            album: "Alb".into(),
            album_id: None,
            duration_ms: 180_000,
            track_number: Some(1),
            disc_number: Some(1),
            year: Some(2003),
            cover_art_id: None,
            content_type: None,
            suffix: Some(suffix.into()),
            bit_rate: None,
            bit_depth,
            sampling_rate: None,
            genre: None,
            starred: false,
        }
    }

    fn owned_album(name: &str, mbid: Option<&str>) -> Album {
        Album {
            id: "a1".into(),
            name: name.into(),
            artist: "Los Hermanos".into(),
            artist_id: None,
            year: Some(2003),
            release_date: None,
            song_count: 15,
            duration_ms: 3_000_000,
            cover_art_id: None,
            genre: None,
            genres: Vec::new(),
            audio_format: None,
            musicbrainz_id: mbid.map(str::to_owned),
            starred: false,
        }
    }

    #[test]
    fn formats_album_audio_badges() {
        assert_eq!(
            format_album_audio_label(&[track_with("flac", Some(16))]).as_deref(),
            Some("FLAC")
        );
        assert_eq!(
            format_album_audio_label(&[track_with("flac", Some(24))]).as_deref(),
            Some("FLAC 24-bit")
        );
        assert_eq!(
            format_album_audio_label(&[track_with("mp3", None)]).as_deref(),
            Some("MP3")
        );
    }

    #[test]
    fn normalizes_editions_and_diffs_missing_studio_albums() {
        assert_eq!(
            normalize_album_title("Bloco do Eu Sozinho (Deluxe Remaster)"),
            "bloco do eu sozinho"
        );
        assert_eq!(
            normalize_album_title("S.C.I.E.N.C.E. - Expanded Edition"),
            "science"
        );

        let owned = vec![
            owned_album("Ventura (Remastered)", None),
            owned_album("4", Some("mbid-4")),
        ];
        let rgs = vec![
            MbReleaseGroup {
                id: "mbid-1".into(),
                title: "Bloco do Eu Sozinho".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec![],
                first_release_date: Some("2001-01-01".into()),
            },
            MbReleaseGroup {
                id: "mbid-2".into(),
                title: "Ventura".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec![],
                first_release_date: Some("2003-04-01".into()),
            },
            MbReleaseGroup {
                id: "mbid-4".into(),
                title: "Quatro".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec![],
                first_release_date: Some("2005".into()),
            },
            MbReleaseGroup {
                id: "mbid-live".into(),
                title: "Ao Vivo no Cine Iris".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec!["Live".into()],
                first_release_date: Some("2004".into()),
            },
        ];

        let (total, owned_count, missing) = compute_missing_albums(&owned, &rgs);
        assert_eq!(total, 3);
        assert_eq!(owned_count, 2);
        assert_eq!(missing.len(), 1);
        assert_eq!(missing[0].title, "Bloco do Eu Sozinho");
        assert_eq!(missing[0].year, Some(2001));
    }
}
