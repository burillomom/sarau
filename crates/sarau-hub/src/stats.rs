use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ListeningStats {
    pub range: String,
    pub total_plays: u64,
    pub total_listened_ms: u64,
    pub unique_tracks: u64,
    pub unique_albums: u64,
    pub unique_artists: u64,
    pub peak_hour: Option<u8>,
    pub top_albums: Vec<StatAlbum>,
    pub top_artists: Vec<StatArtist>,
    pub top_tracks: Vec<StatTrack>,
    pub top_genres: Vec<StatGenre>,
    pub by_hour: Vec<HourBucket>,
    pub by_device: Vec<StatDevice>,
    pub recent: Vec<RecentPlay>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatAlbum {
    pub album_id: Option<String>,
    pub album: String,
    pub artist: String,
    pub artist_id: Option<String>,
    pub cover_art_id: Option<String>,
    pub plays: u64,
    pub listened_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatArtist {
    pub artist_id: Option<String>,
    pub artist: String,
    pub cover_art_id: Option<String>,
    pub plays: u64,
    pub listened_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatTrack {
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub artist_id: Option<String>,
    pub album: String,
    pub album_id: Option<String>,
    pub cover_art_id: Option<String>,
    pub plays: u64,
    pub listened_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatGenre {
    pub genre: String,
    pub plays: u64,
    pub listened_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HourBucket {
    pub hour: u8,
    pub plays: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatDevice {
    pub device_id: String,
    pub device_name: String,
    pub device_kind: String,
    pub plays: u64,
    pub listened_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RecentPlay {
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub artist_id: Option<String>,
    pub album: String,
    pub album_id: Option<String>,
    pub cover_art_id: Option<String>,
    pub device_name: String,
    pub played_at_ms: u64,
}

/// Returns `(canonical_range_label, since_epoch_ms)`.
pub fn parse_range(
    range: Option<&str>,
    now_ms: u64,
    tz_offset_min: i32,
) -> (&'static str, Option<u64>) {
    const DAY_MS: u64 = 24 * 60 * 60 * 1000;
    match range.unwrap_or("30d").trim().to_ascii_lowercase().as_str() {
        "7d" => ("7d", Some(now_ms.saturating_sub(7 * DAY_MS))),
        "30d" => ("30d", Some(now_ms.saturating_sub(30 * DAY_MS))),
        "year" | "1y" => {
            // Start of current calendar year in user's local timezone offset.
            // tz_offset_min follows JS Date.getTimezoneOffset() (UTC - local, in minutes).
            let local_ms = (now_ms as i64) - (tz_offset_min as i64 * 60_000);
            let local_days = local_ms.div_euclid(DAY_MS as i64);
            let (year, _, _) = civil_from_days(local_days);
            let start_days = days_from_civil(year, 1, 1);
            let start_utc_ms = start_days * (DAY_MS as i64) + (tz_offset_min as i64 * 60_000);
            ("year", Some(start_utc_ms.max(0) as u64))
        }
        "all" => ("all", None),
        _ => ("30d", Some(now_ms.saturating_sub(30 * DAY_MS))),
    }
}

/// Formats the local calendar month key (`YYYY-MM`) for `now_ms`.
pub fn current_month_key(now_ms: u64, tz_offset_min: i32) -> String {
    const DAY_MS: i64 = 24 * 60 * 60 * 1000;
    let local_ms = (now_ms as i64) - (tz_offset_min as i64 * 60_000);
    let local_days = local_ms.div_euclid(DAY_MS);
    let (year, month, _) = civil_from_days(local_days);
    format!("{year:04}-{month:02}")
}

/// Converts an epoch millisecond timestamp to its local calendar month key (`YYYY-MM`).
pub fn month_key_for_ms(ts_ms: u64, tz_offset_min: i32) -> String {
    current_month_key(ts_ms, tz_offset_min)
}

/// Parses `YYYY-MM` into `(canonical_label, since_ms_inclusive, until_ms_exclusive)` in UTC epoch ms.
pub fn parse_month(month: &str, tz_offset_min: i32) -> Option<(String, u64, u64)> {
    const DAY_MS: i64 = 24 * 60 * 60 * 1000;
    let trimmed = month.trim();
    let (y_str, m_str) = trimmed.split_once('-')?;
    if y_str.len() != 4 || m_str.len() != 2 {
        return None;
    }
    let year: i64 = y_str.parse().ok()?;
    let m: u32 = m_str.parse().ok()?;
    if !(1970..=2200).contains(&year) || !(1..=12).contains(&m) {
        return None;
    }
    let (next_year, next_m) = if m == 12 {
        (year + 1, 1)
    } else {
        (year, m + 1)
    };
    let offset_ms = tz_offset_min as i64 * 60_000;
    let start_ms = days_from_civil(year, m, 1) * DAY_MS + offset_ms;
    let end_ms = days_from_civil(next_year, next_m, 1) * DAY_MS + offset_ms;
    Some((
        format!("{year:04}-{m:02}"),
        start_ms.max(0) as u64,
        end_ms.max(0) as u64,
    ))
}

/// Howard Hinnant's civil-from-days algorithm (epoch 1970-01-01).
fn civil_from_days(z: i64) -> (i64, u32, u32) {
    let z = z + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    (y + i64::from(m <= 2), m as u32, d as u32)
}

fn days_from_civil(y: i64, m: u32, d: u32) -> i64 {
    let y = y - i64::from(m <= 2);
    let era = y.div_euclid(400);
    let yoe = y.rem_euclid(400);
    let mp = i64::from(m) + if m > 2 { -3 } else { 9 };
    let doy = (153 * mp + 2) / 5 + i64::from(d) - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_month_bounds_with_timezone_and_year_rollover() {
        // 2026-12 in UTC-3 (JS getTimezoneOffset = 180)
        let (label, start, end) = parse_month("2026-12", 180).unwrap();
        assert_eq!(label, "2026-12");
        let day_ms = 24 * 60 * 60 * 1000u64;
        assert_eq!(end - start, 31 * day_ms);
        assert_eq!(month_key_for_ms(start, 180), "2026-12");
        assert_eq!(month_key_for_ms(start - 1, 180), "2026-11");
        assert_eq!(month_key_for_ms(end, 180), "2027-01");

        // Feb leap year vs non-leap year
        let (_, feb24_s, feb24_e) = parse_month("2024-02", 0).unwrap();
        assert_eq!(feb24_e - feb24_s, 29 * day_ms);
        let (_, feb25_s, feb25_e) = parse_month("2025-02", 0).unwrap();
        assert_eq!(feb25_e - feb25_s, 28 * day_ms);

        assert!(parse_month("2026-13", 0).is_none());
        assert!(parse_month("bad", 0).is_none());
    }
}
