use std::collections::HashSet;
use std::sync::OnceLock;
use std::time::Duration;

use reqwest::{Client, StatusCode};
use sarau_core::{Album, ArtistDiscographyCheck, ExternalAlbum, MissingAlbum, Track};
use serde::de::DeserializeOwned;
use serde::Deserialize;
use tokio::sync::Mutex;
use tokio::time::Instant;

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const CACHE_TTL_MS: u64 = 7 * 24 * 60 * 60 * 1000;
const USER_AGENT: &str = concat!(
    "Sarau/",
    env!("CARGO_PKG_VERSION"),
    " (+https://github.com/burillomom/sarau)"
);
const MB_MIN_INTERVAL: Duration = Duration::from_millis(1150);
const MB_BACKOFF_MS: [u64; 3] = [1500, 2500, 4000];

pub(crate) enum MbOutcome<T> {
    Ok(T),
    NotFound,
    Failed,
}

fn shared_http() -> &'static Client {
    static CLIENT: OnceLock<Client> = OnceLock::new();
    CLIENT.get_or_init(|| {
        Client::builder()
            .user_agent(USER_AGENT)
            .timeout(Duration::from_secs(8))
            .build()
            .expect("failed to build shared metadata http client")
    })
}

fn mb_last_call() -> &'static Mutex<Option<Instant>> {
    static LAST: OnceLock<Mutex<Option<Instant>>> = OnceLock::new();
    LAST.get_or_init(|| Mutex::new(None))
}

async fn wait_mb_slot() {
    let mut guard = mb_last_call().lock().await;
    if let Some(prev) = *guard {
        let elapsed = prev.elapsed();
        if elapsed < MB_MIN_INTERVAL {
            tokio::time::sleep(MB_MIN_INTERVAL - elapsed).await;
        }
    }
    *guard = Some(Instant::now());
}

pub(crate) async fn mb_get_json_status<T: DeserializeOwned>(
    url: &str,
    query: &[(&str, &str)],
) -> MbOutcome<T> {
    let http = shared_http();
    let mut backoffs = MB_BACKOFF_MS.iter().copied();
    loop {
        wait_mb_slot().await;
        let resp = match http.get(url).query(query).send().await {
            Ok(r) => r,
            Err(_) => {
                if let Some(wait_ms) = backoffs.next() {
                    tokio::time::sleep(Duration::from_millis(wait_ms)).await;
                    continue;
                }
                return MbOutcome::Failed;
            }
        };

        let status = resp.status();
        if status.is_success() {
            return match resp.json::<T>().await {
                Ok(data) => MbOutcome::Ok(data),
                Err(_) => MbOutcome::Failed,
            };
        }
        if status == StatusCode::NOT_FOUND {
            return MbOutcome::NotFound;
        }
        if status == StatusCode::SERVICE_UNAVAILABLE || status == StatusCode::TOO_MANY_REQUESTS {
            if let Some(default_wait) = backoffs.next() {
                let retry_after_ms = resp
                    .headers()
                    .get(reqwest::header::RETRY_AFTER)
                    .and_then(|v| v.to_str().ok())
                    .and_then(|s| s.trim().parse::<u64>().ok())
                    .map(|secs| secs.saturating_mul(1000).clamp(1000, 10_000));
                tokio::time::sleep(Duration::from_millis(
                    retry_after_ms.unwrap_or(default_wait),
                ))
                .await;
                continue;
            }
        }
        return MbOutcome::Failed;
    }
}

pub(crate) async fn mb_get_json<T: DeserializeOwned>(
    url: &str,
    query: &[(&str, &str)],
) -> Option<T> {
    match mb_get_json_status(url, query).await {
        MbOutcome::Ok(v) => Some(v),
        MbOutcome::NotFound | MbOutcome::Failed => None,
    }
}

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
            let tl = tail.trim().to_ascii_lowercase();
            if tl == "ep"
                || tl == "single"
                || tl.contains("deluxe")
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
    name: String,
    #[serde(default)]
    score: u32,
}

#[derive(Debug, Deserialize)]
struct MbArtistRelationsResp {
    #[serde(default)]
    relations: Vec<MbUrlRelation>,
}

#[derive(Debug, Deserialize)]
struct MbUrlRelation {
    #[serde(default)]
    url: Option<MbUrlResource>,
}

#[derive(Debug, Deserialize)]
struct MbUrlResource {
    #[serde(default)]
    resource: String,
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
struct WikidataEntitiesResp {
    #[serde(default)]
    entities: std::collections::HashMap<String, WikidataEntity>,
}

#[derive(Debug, Deserialize)]
struct WikidataEntity {
    #[serde(default)]
    sitelinks: std::collections::HashMap<String, WikidataSitelink>,
}

#[derive(Debug, Deserialize)]
struct WikidataSitelink {
    title: String,
}

#[derive(Debug, Deserialize)]
struct WikiSummaryResp {
    extract: Option<String>,
    description: Option<String>,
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
    let lang_bucket = if lang.starts_with("pt") {
        "pt"
    } else if lang.starts_with("es") {
        "es"
    } else {
        "en"
    };
    let cache_key = format!("v2::{artist_id}::{lang_bucket}");
    let now = now_ms();
    if let Some(cached_json) = store.get_artist_discography_cache(&cache_key, now, CACHE_TTL_MS) {
        if let Ok(parsed) = serde_json::from_str::<ArtistDiscographyCheck>(&cached_json) {
            return parsed;
        }
    }

    let (mbid, prefetched_rgs, mb_ok) = match existing_mbid
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned)
    {
        Some(id) => (Some(id), None, true),
        None => resolve_musicbrainz_artist(artist_name, owned_albums).await,
    };

    let (total_studio_albums, owned_studio_albums, missing_albums, rgs_ok) =
        if let Some(ref id) = mbid {
            let rgs_outcome = match prefetched_rgs {
                Some(rgs) => MbOutcome::Ok(rgs),
                None => fetch_musicbrainz_release_groups(id).await,
            };
            match rgs_outcome {
                MbOutcome::Ok(rgs) => {
                    let (t, o, m) = compute_missing_albums(owned_albums, &rgs);
                    (t, o, m, true)
                }
                MbOutcome::NotFound => (0, 0, Vec::new(), true),
                MbOutcome::Failed => (0, 0, Vec::new(), false),
            }
        } else {
            (0, 0, Vec::new(), mb_ok)
        };

    let biography = if needs_bio {
        fetch_artist_biography(mbid.as_deref(), artist_name, lang_bucket).await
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

    // Never poison the 7-day cache when MusicBrainz failed transiently (e.g. 503 / timeout).
    if rgs_ok {
        if let Ok(json) = serde_json::to_string(&result) {
            store.save_artist_discography_cache(&cache_key, &json, now);
        }
    }

    result
}

async fn resolve_musicbrainz_artist(
    artist_name: &str,
    owned_albums: &[Album],
) -> (Option<String>, Option<Vec<MbReleaseGroup>>, bool) {
    let query = format!("artist:\"{}\"", artist_name.replace('"', ""));
    let outcome = mb_get_json_status::<MbArtistSearchResp>(
        "https://musicbrainz.org/ws/2/artist/",
        &[("query", query.as_str()), ("fmt", "json"), ("limit", "5")],
    )
    .await;

    let parsed = match outcome {
        MbOutcome::Ok(p) => p,
        MbOutcome::NotFound => return (None, None, true),
        MbOutcome::Failed => return (None, None, false),
    };

    let mut candidates: Vec<MbArtistItem> = parsed
        .artists
        .into_iter()
        .filter(|a| a.score >= 85)
        .collect();
    if candidates.is_empty() {
        return (None, None, true);
    }

    let target_lower = artist_name.trim().to_lowercase();
    let exact: Vec<MbArtistItem> = candidates
        .iter()
        .filter(|a| a.name.trim().to_lowercase() == target_lower)
        .map(|a| MbArtistItem {
            id: a.id.clone(),
            name: a.name.clone(),
            score: a.score,
        })
        .collect();

    if exact.len() > 1 && !owned_albums.is_empty() {
        let owned_norm: HashSet<String> = owned_albums
            .iter()
            .map(|a| normalize_album_title(&a.name))
            .filter(|s| !s.is_empty())
            .collect();
        let mut first_fetched: Option<(String, Vec<MbReleaseGroup>)> = None;
        for cand in exact.into_iter().take(3) {
            if let MbOutcome::Ok(rgs) = fetch_musicbrainz_release_groups(&cand.id).await {
                let matches_owned = rgs
                    .iter()
                    .any(|rg| owned_norm.contains(&normalize_album_title(&rg.title)));
                if matches_owned {
                    return (Some(cand.id), Some(rgs), true);
                }
                if first_fetched.is_none() {
                    first_fetched = Some((cand.id, rgs));
                }
            }
        }
        if let Some((id, rgs)) = first_fetched {
            return (Some(id), Some(rgs), true);
        }
    }

    if let Some(exact_one) = candidates
        .iter()
        .position(|a| a.name.trim().to_lowercase() == target_lower)
    {
        return (Some(candidates.remove(exact_one).id), None, true);
    }
    (Some(candidates.remove(0).id), None, true)
}

async fn fetch_musicbrainz_release_groups(mbid: &str) -> MbOutcome<Vec<MbReleaseGroup>> {
    let outcome = mb_get_json_status::<MbReleaseGroupResp>(
        "https://musicbrainz.org/ws/2/release-group",
        &[
            ("artist", mbid),
            ("type", "album"),
            ("limit", "100"),
            ("fmt", "json"),
        ],
    )
    .await;
    match outcome {
        MbOutcome::Ok(r) => MbOutcome::Ok(r.release_groups),
        MbOutcome::NotFound => MbOutcome::NotFound,
        MbOutcome::Failed => MbOutcome::Failed,
    }
}

async fn fetch_artist_biography(
    mbid: Option<&str>,
    artist_name: &str,
    lang: &str,
) -> Option<String> {
    let http = shared_http();

    // 1) Exact Wikipedia link via MusicBrainz -> Wikidata/Wikipedia relations.
    if let Some(id) = mbid {
        if let Some(bio) = fetch_bio_via_musicbrainz_links(http, id, lang).await {
            return Some(bio);
        }
    }

    // 2) Fallback: music-disambiguated Wikipedia titles first.
    let disambig_candidates: Vec<(&str, String)> = match lang {
        "pt" => vec![
            ("pt", format!("{artist_name} (banda)")),
            ("pt", format!("{artist_name} (músico)")),
            ("pt", format!("{artist_name} (cantor)")),
            ("pt", format!("{artist_name} (cantora)")),
            ("pt", format!("{artist_name} (grupo musical)")),
            ("en", format!("{artist_name} (band)")),
            ("en", format!("{artist_name} (musician)")),
            ("en", format!("{artist_name} (singer)")),
            ("en", format!("{artist_name} (rapper)")),
        ],
        "es" => vec![
            ("es", format!("{artist_name} (banda)")),
            ("es", format!("{artist_name} (músico)")),
            ("es", format!("{artist_name} (cantante)")),
            ("en", format!("{artist_name} (band)")),
            ("en", format!("{artist_name} (musician)")),
            ("en", format!("{artist_name} (singer)")),
        ],
        _ => vec![
            ("en", format!("{artist_name} (band)")),
            ("en", format!("{artist_name} (musician)")),
            ("en", format!("{artist_name} (singer)")),
            ("en", format!("{artist_name} (rapper)")),
        ],
    };

    for (code, title) in disambig_candidates {
        if let Some(data) = fetch_wiki_summary_raw(http, code, &title).await {
            if let Some(extract) = data
                .extract
                .map(|s| s.trim().to_owned())
                .filter(|s| s.len() > 40)
            {
                return Some(extract);
            }
        }
    }

    // 3) Last resort: bare artist name, strictly validated to be a music/artist article.
    let bare_langs = if lang == "en" {
        vec!["en"]
    } else {
        vec![lang, "en"]
    };
    for code in bare_langs {
        if let Some(data) = fetch_wiki_summary_raw(http, code, artist_name).await {
            if let Some(extract) = data
                .extract
                .map(|s| s.trim().to_owned())
                .filter(|s| s.len() > 40)
            {
                if is_music_wikipedia_summary(data.description.as_deref(), &extract) {
                    return Some(extract);
                }
            }
        }
    }

    None
}

async fn fetch_bio_via_musicbrainz_links(http: &Client, mbid: &str, lang: &str) -> Option<String> {
    let url = format!("https://musicbrainz.org/ws/2/artist/{mbid}");
    let rels =
        mb_get_json::<MbArtistRelationsResp>(&url, &[("inc", "url-rels"), ("fmt", "json")]).await?;

    let mut wikidata_qid: Option<String> = None;
    let mut direct_wiki: Vec<(String, String)> = Vec::new();
    for rel in rels.relations {
        let Some(res) = rel.url.map(|u| u.resource) else {
            continue;
        };
        if wikidata_qid.is_none() {
            if let Some(qid) = extract_wikidata_qid(&res) {
                wikidata_qid = Some(qid);
            }
        }
        if let Some(parsed) = parse_wikipedia_url(&res) {
            direct_wiki.push(parsed);
        }
    }

    let site_order: Vec<(&str, &str)> = match lang {
        "pt" => vec![("pt", "ptwiki"), ("en", "enwiki")],
        "es" => vec![("es", "eswiki"), ("en", "enwiki")],
        _ => vec![("en", "enwiki")],
    };

    if let Some(qid) = wikidata_qid {
        if let Ok(resp) = http
            .get("https://www.wikidata.org/w/api.php")
            .query(&[
                ("action", "wbgetentities"),
                ("ids", qid.as_str()),
                ("props", "sitelinks"),
                ("format", "json"),
            ])
            .timeout(Duration::from_secs(5))
            .send()
            .await
        {
            if resp.status().is_success() {
                if let Ok(data) = resp.json::<WikidataEntitiesResp>().await {
                    if let Some(entity) = data.entities.get(&qid) {
                        for (code, site_key) in &site_order {
                            if let Some(link) = entity.sitelinks.get(*site_key) {
                                if let Some(sum) =
                                    fetch_wiki_summary_raw(http, code, &link.title).await
                                {
                                    if let Some(extract) = sum
                                        .extract
                                        .map(|s| s.trim().to_owned())
                                        .filter(|s| s.len() > 40)
                                    {
                                        return Some(extract);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    for (code, _) in &site_order {
        if let Some((_, title)) = direct_wiki.iter().find(|(c, _)| c == code) {
            if let Some(sum) = fetch_wiki_summary_raw(http, code, title).await {
                if let Some(extract) = sum
                    .extract
                    .map(|s| s.trim().to_owned())
                    .filter(|s| s.len() > 40)
                {
                    return Some(extract);
                }
            }
        }
    }

    None
}

async fn fetch_wiki_summary_raw(http: &Client, code: &str, title: &str) -> Option<WikiSummaryResp> {
    let slug = urlencoding_slug(title);
    let url = format!("https://{code}.wikipedia.org/api/rest_v1/page/summary/{slug}");
    let resp = http
        .get(&url)
        .timeout(Duration::from_secs(4))
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data = resp.json::<WikiSummaryResp>().await.ok()?;
    if data.summary_type.as_deref() == Some("disambiguation") {
        return None;
    }
    Some(data)
}

fn extract_wikidata_qid(url: &str) -> Option<String> {
    if !url.contains("wikidata.org/wiki/") {
        return None;
    }
    let qid = url.split("/wiki/").nth(1)?.split(['?', '#']).next()?.trim();
    if qid.starts_with('Q') && qid.len() > 1 && qid[1..].chars().all(|c| c.is_ascii_digit()) {
        Some(qid.to_owned())
    } else {
        None
    }
}

fn parse_wikipedia_url(url: &str) -> Option<(String, String)> {
    let rest = url
        .strip_prefix("https://")
        .or_else(|| url.strip_prefix("http://"))?;
    let (host, path) = rest.split_once('/')?;
    let lang = host.strip_suffix(".wikipedia.org")?;
    let raw_title = path.strip_prefix("wiki/")?.split(['?', '#']).next()?;
    let decoded = url::form_urlencoded::parse(format!("t={raw_title}").as_bytes())
        .find(|(k, _)| k == "t")
        .map(|(_, v)| v.into_owned())
        .unwrap_or_else(|| raw_title.to_owned());
    let title = decoded.replace('_', " ").trim().to_owned();
    if title.is_empty() {
        None
    } else {
        Some((lang.to_owned(), title))
    }
}

fn is_music_wikipedia_summary(description: Option<&str>, extract: &str) -> bool {
    let combined = format!("{} {}", description.unwrap_or(""), extract).to_lowercase();
    const REJECT_MARKERS: &[&str] = &[
        "bíblia",
        "biblia",
        "bible",
        "oração",
        "oracao",
        "liturgia",
        "substantivo",
        "verbete",
        "expressão usada",
        "termo encontrado",
        "expression used",
        "chemical element",
        "elemento químico",
        "município",
        "cidade ",
    ];
    if REJECT_MARKERS.iter().any(|m| combined.contains(m)) {
        return false;
    }
    const MUSIC_KEYWORDS: &[&str] = &[
        "band",
        "banda",
        "musician",
        "músico",
        "musico",
        "música",
        "musica",
        "singer",
        "cantor",
        "cantora",
        "rapper",
        "composer",
        "compositor",
        "álbum",
        "album",
        "discografia",
        "discography",
        "rock",
        "metal",
        "punk",
        "pop",
        "jazz",
        "hip hop",
        "hip-hop",
        "indie",
        "mpb",
        "grunge",
        "grupo musical",
        "dupla",
        "quarteto",
        "trio",
        "disco",
        "vocalist",
        "vocalista",
        "guitarist",
        "guitarrista",
        "drummer",
        "baterista",
        "dj",
        "produtor musical",
        "record producer",
        "songwriter",
        "gravadora",
        "record label",
    ];
    MUSIC_KEYWORDS.iter().any(|kw| combined.contains(kw))
}

fn urlencoding_slug(raw: &str) -> String {
    let replaced = raw.trim().replace(' ', "_");
    url::form_urlencoded::byte_serialize(replaced.as_bytes()).collect()
}

#[derive(Debug, Deserialize)]
struct MbReleaseGroupSearchResp {
    #[serde(rename = "release-groups", default)]
    release_groups: Vec<MbReleaseGroupSearchItem>,
}

#[derive(Debug, Deserialize)]
struct MbReleaseGroupSearchItem {
    id: String,
    title: String,
    #[serde(rename = "primary-type")]
    primary_type: Option<String>,
    #[serde(rename = "secondary-types", default)]
    secondary_types: Vec<String>,
    #[serde(rename = "first-release-date")]
    first_release_date: Option<String>,
    #[serde(rename = "artist-credit", default)]
    artist_credit: Vec<MbArtistCreditItem>,
    #[serde(default)]
    score: u32,
}

#[derive(Debug, Deserialize)]
struct MbArtistCreditItem {
    #[serde(default)]
    name: String,
    #[serde(default)]
    artist: Option<MbNamedOnly>,
}

#[derive(Debug, Deserialize)]
struct MbNamedOnly {
    #[serde(default)]
    name: String,
}

#[derive(Debug, Deserialize)]
struct MbReleaseMediaResp {
    #[serde(default)]
    releases: Vec<MbReleaseMediaItem>,
}

#[derive(Debug, Deserialize)]
struct MbReleaseMediaItem {
    #[serde(default)]
    media: Vec<MbMediumCount>,
}

#[derive(Debug, Deserialize)]
struct MbMediumCount {
    #[serde(rename = "track-count", default)]
    track_count: u32,
}

const DISCOVER_CACHE_TTL_MS: u64 = 10 * 60 * 1000;
const DISCOVER_CACHE_MAX: usize = 128;

type DiscoverCacheMap = std::collections::HashMap<String, (u64, Vec<ExternalAlbum>)>;

fn discover_cache() -> &'static std::sync::Mutex<DiscoverCacheMap> {
    static CACHE: OnceLock<std::sync::Mutex<DiscoverCacheMap>> = OnceLock::new();
    CACHE.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

#[derive(Debug, Deserialize)]
struct ItunesSearchResp {
    #[serde(default)]
    results: Vec<ItunesAlbumItem>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ItunesAlbumItem {
    collection_id: u64,
    #[serde(default)]
    collection_name: String,
    #[serde(default)]
    artist_name: String,
    #[serde(default)]
    artwork_url100: Option<String>,
    #[serde(default)]
    release_date: Option<String>,
    #[serde(default)]
    track_count: u32,
}

fn strip_release_suffix(title: &str) -> (String, Option<&'static str>) {
    let trimmed = title.trim();
    for sep in [" - ", " — ", " – "] {
        if let Some((head, tail)) = trimmed.rsplit_once(sep) {
            let head_trimmed = head.trim();
            if head_trimmed.is_empty() {
                continue;
            }
            let tail_lower = tail.trim().to_ascii_lowercase();
            if tail_lower == "single" {
                return (head_trimmed.to_owned(), Some("single"));
            }
            if tail_lower == "ep" {
                return (head_trimmed.to_owned(), Some("ep"));
            }
        }
    }
    (trimmed.to_owned(), None)
}

fn base_release_rank(release_type: &str) -> u8 {
    match release_type {
        "album" => 0,
        "ep" => 1,
        "single" => 2,
        _ => 3,
    }
}

fn release_priority_tier(release_type: &str, clean_title: &str, query: &str) -> u8 {
    match release_type {
        "album" => 0,
        "ep" => {
            let norm_query = normalize_album_title(query);
            let norm_title = normalize_album_title(clean_title);
            let mentions_ep = norm_query.split_whitespace().any(|w| w == "ep");
            if mentions_ep || (!norm_title.is_empty() && norm_title == norm_query) {
                0
            } else {
                1
            }
        }
        "single" => 2,
        _ => 3,
    }
}

fn parse_itunes_albums(
    items: Vec<ItunesAlbumItem>,
    query: &str,
    limit: usize,
) -> Vec<ExternalAlbum> {
    let mut best: std::collections::HashMap<String, (u8, usize, ExternalAlbum)> =
        std::collections::HashMap::new();
    for (idx, item) in items.into_iter().enumerate() {
        let raw_title = item.collection_name.trim();
        let artist = item.artist_name.trim();
        if raw_title.is_empty() || artist.is_empty() || item.track_count == 0 {
            continue;
        }
        let (clean_title, suffix_type) = strip_release_suffix(raw_title);
        let release_type = match suffix_type {
            Some(rt) => rt,
            None if item.track_count <= 2 => "single",
            None if item.track_count <= 5 => "ep",
            None => "album",
        };
        let rank = base_release_rank(release_type);
        let dedup_key = format!(
            "{}::{}",
            normalize_album_title(artist),
            normalize_album_title(&clean_title)
        );
        if let Some((existing_rank, _, _)) = best.get(&dedup_key) {
            if rank >= *existing_rank {
                continue;
            }
        }
        let release_date = item
            .release_date
            .as_deref()
            .and_then(|d| d.get(0..10))
            .filter(|s| !s.is_empty())
            .map(str::to_owned);
        let year = release_date
            .as_deref()
            .and_then(|d| d.get(0..4))
            .and_then(|y| y.parse::<u32>().ok());
        let cover_url = item
            .artwork_url100
            .as_deref()
            .map(|u| u.replace("100x100bb", "400x400bb"))
            .unwrap_or_default();
        let first_idx = best.get(&dedup_key).map(|(_, i, _)| *i).unwrap_or(idx);
        best.insert(
            dedup_key,
            (
                rank,
                first_idx,
                ExternalAlbum {
                    mbid: format!("itunes-{}", item.collection_id),
                    title: clean_title,
                    artist: artist.to_owned(),
                    year,
                    release_date,
                    cover_url,
                    release_type: Some(release_type.to_owned()),
                },
            ),
        );
    }

    let mut ranked: Vec<(u8, usize, ExternalAlbum)> = best
        .into_values()
        .map(|(_, first_idx, entry)| {
            let tier = release_priority_tier(
                entry.release_type.as_deref().unwrap_or("album"),
                &entry.title,
                query,
            );
            (tier, first_idx, entry)
        })
        .collect();
    ranked.sort_by_key(|(tier, first_idx, _)| (*tier, *first_idx));
    ranked
        .into_iter()
        .take(limit)
        .map(|(_, _, entry)| entry)
        .collect()
}

pub async fn search_external_albums(query: &str, limit: usize) -> Vec<ExternalAlbum> {
    let trimmed = query.trim();
    if trimmed.chars().count() < 2 {
        return Vec::new();
    }
    let cache_key = trimmed.to_lowercase();
    let now = now_ms();
    if let Ok(guard) = discover_cache().lock() {
        if let Some((ts, cached)) = guard.get(&cache_key) {
            if now.saturating_sub(*ts) <= DISCOVER_CACHE_TTL_MS {
                return cached.iter().take(limit).cloned().collect();
            }
        }
    }

    // Primary: fast iTunes Search API (~250-380ms, no 1 req/s rate lock).
    let mut results = Vec::new();
    if let Ok(resp) = shared_http()
        .get("https://itunes.apple.com/search")
        .query(&[
            ("term", trimmed),
            ("media", "music"),
            ("entity", "album"),
            ("country", "BR"),
            ("limit", "40"),
        ])
        .timeout(Duration::from_secs(4))
        .send()
        .await
    {
        if resp.status().is_success() {
            if let Ok(parsed) = resp.json::<ItunesSearchResp>().await {
                results = parse_itunes_albums(parsed.results, trimmed, limit);
            }
        }
    }

    // Fallback: MusicBrainz release-group search only if iTunes returned nothing.
    if results.is_empty() {
        results = search_external_albums_musicbrainz(trimmed, limit).await;
    }

    if !results.is_empty() {
        if let Ok(mut guard) = discover_cache().lock() {
            if guard.len() >= DISCOVER_CACHE_MAX {
                guard.clear();
            }
            guard.insert(cache_key, (now, results.clone()));
        }
    }

    results
}

fn parse_musicbrainz_external_albums(
    release_groups: Vec<MbReleaseGroupSearchItem>,
    query: &str,
    limit: usize,
) -> Vec<ExternalAlbum> {
    let mut best: std::collections::HashMap<String, (u8, usize, ExternalAlbum)> =
        std::collections::HashMap::new();
    for (idx, rg) in release_groups.into_iter().enumerate() {
        if rg.score < 55 || !rg.secondary_types.is_empty() {
            continue;
        }
        let Some(release_type) = rg.primary_type.as_deref().and_then(|t| {
            if t.eq_ignore_ascii_case("Album") {
                Some("album")
            } else if t.eq_ignore_ascii_case("EP") {
                Some("ep")
            } else if t.eq_ignore_ascii_case("Single") {
                Some("single")
            } else {
                None
            }
        }) else {
            continue;
        };
        let artist = rg
            .artist_credit
            .first()
            .and_then(|c| {
                let n = c.name.trim();
                if !n.is_empty() {
                    Some(n.to_owned())
                } else {
                    c.artist
                        .as_ref()
                        .map(|a| a.name.trim().to_owned())
                        .filter(|s| !s.is_empty())
                }
            })
            .unwrap_or_else(|| "Unknown Artist".into());
        let (clean_title, _) = strip_release_suffix(&rg.title);
        let rank = base_release_rank(release_type);
        let dedup_key = format!(
            "{}::{}",
            normalize_album_title(&artist),
            normalize_album_title(&clean_title)
        );
        if let Some((existing_rank, _, _)) = best.get(&dedup_key) {
            if rank >= *existing_rank {
                continue;
            }
        }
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
        let first_idx = best.get(&dedup_key).map(|(_, i, _)| *i).unwrap_or(idx);
        best.insert(
            dedup_key,
            (
                rank,
                first_idx,
                ExternalAlbum {
                    mbid: rg.id.clone(),
                    title: clean_title,
                    artist,
                    year,
                    release_date,
                    cover_url: format!(
                        "https://coverartarchive.org/release-group/{}/front-250",
                        rg.id
                    ),
                    release_type: Some(release_type.to_owned()),
                },
            ),
        );
    }

    let mut ranked: Vec<(u8, usize, ExternalAlbum)> = best
        .into_values()
        .map(|(_, first_idx, entry)| {
            let tier = release_priority_tier(
                entry.release_type.as_deref().unwrap_or("album"),
                &entry.title,
                query,
            );
            (tier, first_idx, entry)
        })
        .collect();
    ranked.sort_by_key(|(tier, first_idx, _)| (*tier, *first_idx));
    ranked
        .into_iter()
        .take(limit)
        .map(|(_, _, entry)| entry)
        .collect()
}

async fn search_external_albums_musicbrainz(trimmed: &str, limit: usize) -> Vec<ExternalAlbum> {
    let Some(resp) = mb_get_json::<MbReleaseGroupSearchResp>(
        "https://musicbrainz.org/ws/2/release-group/",
        &[("query", trimmed), ("limit", "30"), ("fmt", "json")],
    )
    .await
    else {
        return Vec::new();
    };

    parse_musicbrainz_external_albums(resp.release_groups, trimmed, limit)
}

pub async fn fetch_expected_track_count(rg_mbid: &str) -> Option<u32> {
    if let Some(itunes_id) = rg_mbid.strip_prefix("itunes-") {
        if !itunes_id.is_empty() && itunes_id.bytes().all(|b| b.is_ascii_digit()) {
            let resp = shared_http()
                .get("https://itunes.apple.com/lookup")
                .query(&[("id", itunes_id)])
                .timeout(Duration::from_secs(5))
                .send()
                .await
                .ok()?;
            if resp.status().is_success() {
                if let Ok(parsed) = resp.json::<ItunesSearchResp>().await {
                    return parsed
                        .results
                        .into_iter()
                        .find_map(|r| (r.track_count > 0).then_some(r.track_count));
                }
            }
            return None;
        }
    }

    let resp = mb_get_json::<MbReleaseMediaResp>(
        "https://musicbrainz.org/ws/2/release",
        &[
            ("release-group", rg_mbid),
            ("inc", "media"),
            ("limit", "20"),
            ("fmt", "json"),
        ],
    )
    .await?;

    let mut counts: Vec<u32> = resp
        .releases
        .into_iter()
        .map(|rel| rel.media.into_iter().map(|m| m.track_count).sum::<u32>())
        .filter(|&c| c > 0)
        .collect();
    if counts.is_empty() {
        return None;
    }
    // Prefer the most common track count (mode); break ties with the smaller standard edition.
    counts.sort_unstable();
    let mut best = counts[0];
    let mut best_freq = 0usize;
    let mut cur = counts[0];
    let mut cur_freq = 0usize;
    for c in counts {
        if c == cur {
            cur_freq += 1;
        } else {
            if cur_freq > best_freq {
                best = cur;
                best_freq = cur_freq;
            }
            cur = c;
            cur_freq = 1;
        }
    }
    if cur_freq > best_freq {
        best = cur;
    }
    Some(best)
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
            genres: Vec::new(),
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

    #[test]
    fn rejects_dictionary_and_accepts_music_wikipedia_summaries() {
        assert!(!is_music_wikipedia_summary(
            Some("expressão religiosa"),
            "Amém ou ámen é um termo encontrado pela primeira vez na Bíblia hebraica e subsequentemente no Novo Testamento."
        ));
        assert!(is_music_wikipedia_summary(
            Some("American punk rock band"),
            "Amen is an American punk rock and heavy metal band formed in 1994 by Casey Chaos."
        ));
        assert!(is_music_wikipedia_summary(
            Some("banda brasileira de rock"),
            "Los Hermanos é uma banda brasileira de rock alternativo formada no Rio de Janeiro."
        ));
    }

    #[test]
    fn extracts_wikidata_qid_and_direct_wikipedia_url() {
        assert_eq!(
            extract_wikidata_qid("https://www.wikidata.org/wiki/Q461962").as_deref(),
            Some("Q461962")
        );
        assert_eq!(extract_wikidata_qid("https://example.com/wiki/Q123"), None);
        assert_eq!(
            parse_wikipedia_url("https://en.wikipedia.org/wiki/Amen_(band)"),
            Some(("en".to_owned(), "Amen (band)".to_owned()))
        );
    }

    #[test]
    fn normalizes_release_suffixes_for_eps_and_singles() {
        assert_eq!(normalize_album_title("Jar of Flies - EP"), "jar of flies");
        assert_eq!(
            normalize_album_title("Wish You Were Here - Single"),
            "wish you were here"
        );
        assert_eq!(strip_release_suffix("Sap – EP"), ("Sap".into(), Some("ep")));
        assert_eq!(
            strip_release_suffix("One — Single"),
            ("One".into(), Some("single"))
        );
        assert_eq!(
            strip_release_suffix("Episode 1"),
            ("Episode 1".into(), None)
        );
    }

    #[test]
    fn ranks_itunes_albums_eps_and_singles_dedupes_and_upgrades_artwork() {
        let items = vec![
            ItunesAlbumItem {
                collection_id: 1,
                collection_name: "Incubus - Single".into(),
                artist_name: "Munro".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("2020-01-01T00:00:00Z".into()),
                track_count: 1,
            },
            ItunesAlbumItem {
                collection_id: 2,
                collection_name: "Enjoy Incubus - EP".into(),
                artist_name: "Incubus".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("1997-01-07T00:00:00Z".into()),
                track_count: 6,
            },
            // Single appearing before full album with same normalized (artist, title)
            ItunesAlbumItem {
                collection_id: 41,
                collection_name: "Morning View - Single".into(),
                artist_name: "Incubus".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("2001-10-01T00:00:00Z".into()),
                track_count: 1,
            },
            ItunesAlbumItem {
                collection_id: 42,
                collection_name: "Morning View".into(),
                artist_name: "Incubus".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("2001-10-23T07:00:00Z".into()),
                track_count: 13,
            },
            ItunesAlbumItem {
                collection_id: 43,
                collection_name: "Morning View (Deluxe)".into(),
                artist_name: "Incubus".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("2001-10-23T07:00:00Z".into()),
                track_count: 15,
            },
            ItunesAlbumItem {
                collection_id: 50,
                collection_name: "Short Release".into(),
                artist_name: "Incubus".into(),
                artwork_url100: Some("https://is1.mzstatic.com/100x100bb.jpg".into()),
                release_date: Some("2021-01-01T00:00:00Z".into()),
                track_count: 4,
            },
        ];

        // Broad artist query: album -> ep -> single
        let parsed = parse_itunes_albums(items, "Incubus", 12);
        let types: Vec<(&str, &str)> = parsed
            .iter()
            .map(|e| (e.title.as_str(), e.release_type.as_deref().unwrap_or("")))
            .collect();
        assert_eq!(
            types,
            vec![
                ("Morning View", "album"),
                ("Enjoy Incubus", "ep"),
                ("Short Release", "ep"),
                ("Incubus", "single"),
            ]
        );
        assert_eq!(parsed[0].mbid, "itunes-42");
        assert_eq!(parsed[0].year, Some(2001));
        assert_eq!(
            parsed[0].cover_url,
            "https://is1.mzstatic.com/400x400bb.jpg"
        );
    }

    #[test]
    fn promotes_ep_when_queried_directly_and_parses_musicbrainz_types() {
        let itunes_items = vec![
            ItunesAlbumItem {
                collection_id: 10,
                collection_name: "Dirt".into(),
                artist_name: "Alice in Chains".into(),
                artwork_url100: None,
                release_date: Some("1992-09-29T00:00:00Z".into()),
                track_count: 13,
            },
            ItunesAlbumItem {
                collection_id: 11,
                collection_name: "Jar of Flies - EP".into(),
                artist_name: "Alice in Chains".into(),
                artwork_url100: None,
                release_date: Some("1994-01-25T00:00:00Z".into()),
                track_count: 7,
            },
        ];
        // Direct EP search promotes the EP to tier 0; since it's exact-match and queried directly, keep order
        assert_eq!(
            release_priority_tier("ep", "Jar of Flies", "Jar of Flies"),
            0
        );
        assert_eq!(
            release_priority_tier("ep", "Jar of Flies", "Alice in Chains ep"),
            0
        );
        assert_eq!(
            release_priority_tier("ep", "Jar of Flies", "Alice in Chains"),
            1
        );
        assert_eq!(
            release_priority_tier("single", "No Excuses", "No Excuses"),
            2
        );

        let by_artist = parse_itunes_albums(itunes_items, "Alice in Chains", 10);
        assert_eq!(by_artist[0].title, "Dirt");
        assert_eq!(by_artist[0].release_type.as_deref(), Some("album"));
        assert_eq!(by_artist[1].title, "Jar of Flies");
        assert_eq!(by_artist[1].release_type.as_deref(), Some("ep"));

        let mb_groups = vec![
            MbReleaseGroupSearchItem {
                id: "mb-single".into(),
                title: "Them Bones".into(),
                primary_type: Some("Single".into()),
                secondary_types: vec![],
                first_release_date: Some("1992".into()),
                artist_credit: vec![MbArtistCreditItem {
                    name: "Alice in Chains".into(),
                    artist: None,
                }],
                score: 90,
            },
            MbReleaseGroupSearchItem {
                id: "mb-live".into(),
                title: "Unplugged".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec!["Live".into()],
                first_release_date: Some("1996".into()),
                artist_credit: vec![MbArtistCreditItem {
                    name: "Alice in Chains".into(),
                    artist: None,
                }],
                score: 95,
            },
            MbReleaseGroupSearchItem {
                id: "mb-ep".into(),
                title: "Sap".into(),
                primary_type: Some("EP".into()),
                secondary_types: vec![],
                first_release_date: Some("1992".into()),
                artist_credit: vec![MbArtistCreditItem {
                    name: "Alice in Chains".into(),
                    artist: None,
                }],
                score: 88,
            },
            MbReleaseGroupSearchItem {
                id: "mb-album".into(),
                title: "Facelift".into(),
                primary_type: Some("Album".into()),
                secondary_types: vec![],
                first_release_date: Some("1990".into()),
                artist_credit: vec![MbArtistCreditItem {
                    name: "Alice in Chains".into(),
                    artist: None,
                }],
                score: 92,
            },
        ];
        let mb_parsed = parse_musicbrainz_external_albums(mb_groups, "Alice in Chains", 10);
        let mb_summary: Vec<(&str, &str)> = mb_parsed
            .iter()
            .map(|e| (e.title.as_str(), e.release_type.as_deref().unwrap_or("")))
            .collect();
        assert_eq!(
            mb_summary,
            vec![
                ("Facelift", "album"),
                ("Sap", "ep"),
                ("Them Bones", "single"),
            ]
        );
    }
}
