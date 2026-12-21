use std::collections::HashSet;
use std::time::Duration;

use reqwest::Client;
use sarau_core::{AlbumCredit, AlbumDetail, AlbumLinerNotes, OpenSubsonicClient};
use serde::Deserialize;

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const CACHE_TTL_MS: u64 = 14 * 24 * 60 * 60 * 1000;
const USER_AGENT: &str = "Sarau/0.6.0 (https://github.com/burillomom/sarau)";

#[derive(Debug, Deserialize)]
struct MbReleaseSearchResp {
    #[serde(default)]
    releases: Vec<MbReleaseSearchItem>,
}

#[derive(Debug, Deserialize)]
struct MbReleaseSearchItem {
    id: String,
    #[serde(default)]
    score: u32,
}

#[derive(Debug, Deserialize)]
struct MbReleaseDetail {
    id: String,
    #[serde(default)]
    date: Option<String>,
    #[serde(default)]
    country: Option<String>,
    #[serde(rename = "label-info", default)]
    label_info: Vec<MbLabelInfo>,
    #[serde(default)]
    relations: Vec<MbRelation>,
}

#[derive(Debug, Deserialize)]
struct MbLabelInfo {
    #[serde(rename = "catalog-number", default)]
    catalog_number: Option<String>,
    #[serde(default)]
    label: Option<MbNamedEntity>,
}

#[derive(Debug, Deserialize)]
struct MbRelation {
    #[serde(rename = "type", default)]
    rel_type: String,
    #[serde(default)]
    attributes: Vec<String>,
    #[serde(default)]
    artist: Option<MbNamedEntity>,
}

#[derive(Debug, Deserialize)]
struct MbNamedEntity {
    #[serde(default)]
    name: String,
}

#[derive(Debug, Deserialize)]
struct WikiSummaryResp {
    extract: Option<String>,
    #[serde(rename = "type")]
    summary_type: Option<String>,
}

struct ParsedMbRelease {
    label: Option<String>,
    catalog_number: Option<String>,
    country: Option<String>,
    release_date: Option<String>,
    credits: Vec<AlbumCredit>,
}

fn parse_mb_release(release: &MbReleaseDetail) -> ParsedMbRelease {
    let mut label = None;
    let mut catalog_number = None;
    for li in &release.label_info {
        if label.is_none() {
            if let Some(ref l) = li.label {
                let n = l.name.trim();
                if !n.is_empty() && !n.eq_ignore_ascii_case("[no label]") {
                    label = Some(n.to_owned());
                }
            }
        }
        if catalog_number.is_none() {
            if let Some(ref cat) = li.catalog_number {
                let c = cat.trim();
                if !c.is_empty() && !c.eq_ignore_ascii_case("[none]") {
                    catalog_number = Some(c.to_owned());
                }
            }
        }
    }

    let country = release
        .country
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);
    let release_date = release
        .date
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);

    let mut seen = HashSet::new();
    let mut credits = Vec::new();
    for rel in &release.relations {
        let Some(ref artist) = rel.artist else {
            continue;
        };
        let name = artist.name.trim();
        if name.is_empty() {
            continue;
        }
        let Some(role) = normalize_credit_role(&rel.rel_type, &rel.attributes) else {
            continue;
        };
        let key = format!("{}::{}", role.to_lowercase(), name.to_lowercase());
        if seen.insert(key) {
            credits.push(AlbumCredit {
                role,
                name: name.to_owned(),
            });
        }
        if credits.len() >= 24 {
            break;
        }
    }

    credits.sort_by_key(|c| credit_role_priority(&c.role));
    ParsedMbRelease {
        label,
        catalog_number,
        country,
        release_date,
        credits,
    }
}

fn normalize_credit_role(rel_type: &str, attributes: &[String]) -> Option<String> {
    let lower = rel_type.trim().to_ascii_lowercase();
    let role = match lower.as_str() {
        "producer" => "Producer",
        "mix" => "Mix",
        "mastering" => "Mastering",
        "engineer" => "Engineer",
        "recording" => "Recording",
        "composer" => "Composer",
        "lyricist" => "Lyricist",
        "arranger" => "Arranger",
        "vocal" | "vocals" => "Vocals",
        "instrument" => {
            if let Some(attr) = attributes
                .iter()
                .map(|a| a.trim())
                .find(|a| !a.is_empty() && a.len() <= 24)
            {
                return Some(title_case(attr));
            }
            "Instrument"
        }
        "art direction" => "Art direction",
        "photography" => "Photography",
        "design" | "graphic design" => "Design",
        _ => return None,
    };
    Some(role.to_owned())
}

fn credit_role_priority(role: &str) -> u8 {
    match role {
        "Producer" => 0,
        "Mix" => 1,
        "Mastering" => 2,
        "Engineer" => 3,
        "Recording" => 4,
        "Composer" => 5,
        "Lyricist" => 6,
        "Arranger" => 7,
        "Vocals" => 8,
        "Art direction" | "Design" | "Photography" => 10,
        _ => 9,
    }
}

fn title_case(raw: &str) -> String {
    let mut chars = raw.chars();
    match chars.next() {
        None => String::new(),
        Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
    }
}

pub async fn fetch_album_liner_notes(
    store: &SessionStore,
    subsonic: &OpenSubsonicClient,
    detail: &AlbumDetail,
    lang: &str,
) -> AlbumLinerNotes {
    let lang_bucket = if lang.starts_with("pt") {
        "pt"
    } else if lang.starts_with("es") {
        "es"
    } else {
        "en"
    };
    let cache_key = format!("{}::{lang_bucket}", detail.album.id);
    let now = now_ms();
    if let Some(cached_json) = store.get_album_notes_cache(&cache_key, now, CACHE_TTL_MS) {
        if let Ok(parsed) = serde_json::from_str::<AlbumLinerNotes>(&cached_json) {
            return parsed;
        }
    }

    let album_info = subsonic
        .get_album_info2(&detail.album.id)
        .await
        .unwrap_or_default();

    let mut notes = album_info.notes.filter(|n| n.trim().len() >= 20);
    let mut notes_source = notes.as_ref().map(|_| "subsonic".to_owned());
    let mut mbid = album_info
        .musicbrainz_id
        .or_else(|| detail.album.musicbrainz_id.clone());

    let http = Client::builder()
        .user_agent(USER_AGENT)
        .timeout(Duration::from_secs(6))
        .build()
        .ok();

    let mut label = None;
    let mut catalog_number = None;
    let mut country = None;
    let mut release_date = detail.album.release_date.clone();
    let mut credits = Vec::new();

    if let Some(ref client) = http {
        let release_opt = if let Some(ref id) = mbid {
            match fetch_mb_release(client, id).await {
                Some(r) => Some(r),
                None => {
                    // Navidrome sometimes stores a release-group MBID instead of a release MBID.
                    search_mb_release_by_group(client, id).await
                }
            }
        } else {
            None
        };

        let release_opt = match release_opt {
            Some(r) => Some(r),
            None => search_mb_release(client, &detail.album.name, &detail.album.artist).await,
        };

        if let Some(rel) = release_opt {
            mbid = Some(rel.id.clone());
            let parsed = parse_mb_release(&rel);
            label = parsed.label;
            catalog_number = parsed.catalog_number;
            country = parsed.country;
            if let Some(d) = parsed.release_date {
                if release_date
                    .as_deref()
                    .is_none_or(|cur| d.len() > cur.len())
                {
                    release_date = Some(d);
                }
            }
            credits = parsed.credits;
        }

        if notes.as_deref().is_none_or(|s| s.trim().len() < 40) {
            if let Some(wiki) = fetch_album_wikipedia_summary(
                client,
                &detail.album.name,
                &detail.album.artist,
                lang_bucket,
            )
            .await
            {
                notes = Some(wiki);
                notes_source = Some("wikipedia".to_owned());
            }
        }
    }

    let result = AlbumLinerNotes {
        album_id: detail.album.id.clone(),
        notes,
        notes_source,
        label,
        catalog_number,
        country,
        release_date,
        musicbrainz_id: mbid,
        credits,
    };

    if let Ok(json) = serde_json::to_string(&result) {
        store.save_album_notes_cache(&cache_key, &json, now);
    }

    result
}

async fn fetch_mb_release(http: &Client, mbid: &str) -> Option<MbReleaseDetail> {
    let url = format!("https://musicbrainz.org/ws/2/release/{mbid}");
    let resp = http
        .get(&url)
        .query(&[
            ("inc", "labels+artist-rels+release-groups"),
            ("fmt", "json"),
        ])
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    resp.json::<MbReleaseDetail>().await.ok()
}

async fn search_mb_release_by_group(http: &Client, rg_mbid: &str) -> Option<MbReleaseDetail> {
    let resp = http
        .get("https://musicbrainz.org/ws/2/release")
        .query(&[("release-group", rg_mbid), ("limit", "1"), ("fmt", "json")])
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let parsed: MbReleaseSearchResp = resp.json().await.ok()?;
    let id = parsed.releases.into_iter().next()?.id;
    fetch_mb_release(http, &id).await
}

async fn search_mb_release(
    http: &Client,
    album_name: &str,
    artist_name: &str,
) -> Option<MbReleaseDetail> {
    let query = format!(
        "release:\"{}\" AND artist:\"{}\"",
        album_name.replace('"', ""),
        artist_name.replace('"', "")
    );
    let resp = http
        .get("https://musicbrainz.org/ws/2/release/")
        .query(&[("query", query.as_str()), ("limit", "1"), ("fmt", "json")])
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let parsed: MbReleaseSearchResp = resp.json().await.ok()?;
    let id = parsed.releases.into_iter().find(|r| r.score >= 85)?.id;
    fetch_mb_release(http, &id).await
}

async fn fetch_album_wikipedia_summary(
    http: &Client,
    album_name: &str,
    artist_name: &str,
    lang: &str,
) -> Option<String> {
    let title_candidates = match lang {
        "pt" => vec![
            ("pt", format!("{album_name} (álbum de {artist_name})")),
            ("pt", format!("{album_name} (álbum)")),
            ("en", format!("{album_name} ({artist_name} album)")),
            ("en", format!("{album_name} (album)")),
        ],
        "es" => vec![
            ("es", format!("{album_name} (álbum de {artist_name})")),
            ("es", format!("{album_name} (álbum)")),
            ("en", format!("{album_name} ({artist_name} album)")),
            ("en", format!("{album_name} (album)")),
        ],
        _ => vec![
            ("en", format!("{album_name} ({artist_name} album)")),
            ("en", format!("{album_name} (album)")),
        ],
    };

    for (code, title) in title_candidates {
        let slug = urlencoding_slug(&title);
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

    #[test]
    fn parses_musicbrainz_release_label_catalog_and_credits() {
        let raw = serde_json::json!({
            "id": "0949cf8b-b528-4d84-9354-7d53e0c49b95",
            "date": "2003-04-01",
            "country": "BR",
            "label-info": [
                {
                    "catalog-number": "BMG-74321",
                    "label": { "name": "BMG Brasil" }
                }
            ],
            "relations": [
                {
                    "type": "producer",
                    "attributes": [],
                    "artist": { "name": "Alexandre Kassin" }
                },
                {
                    "type": "producer",
                    "attributes": [],
                    "artist": { "name": "Alexandre Kassin" }
                },
                {
                    "type": "mix",
                    "attributes": [],
                    "artist": { "name": "Vítor Farias" }
                },
                {
                    "type": "instrument",
                    "attributes": ["guitar"],
                    "artist": { "name": "Marcelo Camelo" }
                },
                {
                    "type": "phonographic copyright",
                    "attributes": [],
                    "artist": { "name": "BMG" }
                }
            ]
        });
        let detail: MbReleaseDetail = serde_json::from_value(raw).unwrap();
        let parsed = parse_mb_release(&detail);
        assert_eq!(parsed.label.as_deref(), Some("BMG Brasil"));
        assert_eq!(parsed.catalog_number.as_deref(), Some("BMG-74321"));
        assert_eq!(parsed.country.as_deref(), Some("BR"));
        assert_eq!(parsed.release_date.as_deref(), Some("2003-04-01"));
        assert_eq!(parsed.credits.len(), 3);
        assert_eq!(parsed.credits[0].role, "Producer");
        assert_eq!(parsed.credits[0].name, "Alexandre Kassin");
        assert_eq!(parsed.credits[1].role, "Mix");
        assert_eq!(parsed.credits[2].role, "Guitar");
    }
}
