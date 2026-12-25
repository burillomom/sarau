use std::collections::{HashMap, HashSet};
use std::path::Path;
use std::sync::{Arc, Mutex};

use anyhow::{Context, Result};
use rusqlite::{params, Connection, OptionalExtension};
use sarau_core::{
    DeviceInfo, DownloadJob, IpodSyncSelection, Lyrics, LyricsSearchHit, PersistedSession,
    PortableDevicePreset, PortableProfilesState, Track,
};

use crate::stats::{
    current_month_key, month_key_for_ms, HourBucket, ListeningStats, RecentPlay, StatAlbum,
    StatArtist, StatDevice, StatGenre, StatTrack,
};

#[derive(Clone)]
pub struct SessionStore {
    conn: Arc<Mutex<Connection>>,
}

impl SessionStore {
    pub fn open(path: &Path) -> Result<Self> {
        if let Some(parent) = path.parent() {
            if !parent.as_os_str().is_empty() {
                std::fs::create_dir_all(parent)
                    .with_context(|| format!("failed to create data dir {}", parent.display()))?;
            }
        }
        let conn = Connection::open(path)
            .with_context(|| format!("failed to open sqlite db {}", path.display()))?;
        Self::init(conn)
    }

    pub fn in_memory() -> Result<Self> {
        let conn = Connection::open_in_memory().context("failed to open in-memory sqlite db")?;
        Self::init(conn)
    }

    fn init(conn: Connection) -> Result<Self> {
        conn.execute_batch(
            "CREATE TABLE IF NOT EXISTS session_snapshots (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                payload TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS kv_settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS play_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_id TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                artist_id TEXT,
                album TEXT NOT NULL,
                album_id TEXT,
                cover_art_id TEXT,
                genre TEXT,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                listened_ms INTEGER NOT NULL DEFAULT 0,
                device_id TEXT NOT NULL DEFAULT '',
                device_name TEXT NOT NULL DEFAULT '',
                device_kind TEXT NOT NULL DEFAULT '',
                played_at_ms INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_play_history_played_at ON play_history(played_at_ms);
            CREATE INDEX IF NOT EXISTS idx_play_history_artist ON play_history(artist);
            CREATE INDEX IF NOT EXISTS idx_play_history_album_id ON play_history(album_id);
            CREATE TABLE IF NOT EXISTS album_audio_meta (
                album_id TEXT PRIMARY KEY,
                format_label TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS artist_meta_cache (
                artist_id TEXT PRIMARY KEY,
                payload TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS album_notes_cache (
                album_id TEXT PRIMARY KEY,
                payload TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS lyrics_cache (
                track_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                artist_id TEXT,
                album TEXT NOT NULL,
                album_id TEXT,
                cover_art_id TEXT,
                synced INTEGER NOT NULL DEFAULT 0,
                plain_text TEXT NOT NULL,
                search_text TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_lyrics_cache_updated ON lyrics_cache(updated_at_ms);
            CREATE TABLE IF NOT EXISTS download_jobs (
                id TEXT PRIMARY KEY,
                payload TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );",
        )?;
        Ok(Self {
            conn: Arc::new(Mutex::new(conn)),
        })
    }

    pub fn load_session(&self) -> Result<Option<PersistedSession>> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let raw: Option<String> = conn
            .query_row(
                "SELECT payload FROM session_snapshots WHERE id = 1",
                [],
                |row| row.get(0),
            )
            .optional()?;
        match raw {
            Some(json) => {
                let parsed = serde_json::from_str(&json)
                    .context("failed to deserialize persisted session snapshot")?;
                Ok(Some(parsed))
            }
            None => Ok(None),
        }
    }

    pub fn save_session(&self, session: &PersistedSession, updated_at_ms: u64) -> Result<()> {
        let json = serde_json::to_string(session)?;
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        conn.execute(
            "INSERT INTO session_snapshots (id, payload, updated_at_ms)
             VALUES (1, ?1, ?2)
             ON CONFLICT(id) DO UPDATE SET
               payload = excluded.payload,
               updated_at_ms = excluded.updated_at_ms",
            params![json, updated_at_ms as i64],
        )?;
        Ok(())
    }

    pub fn get_setting(&self, key: &str) -> Result<Option<String>> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let val = conn
            .query_row(
                "SELECT value FROM kv_settings WHERE key = ?1",
                params![key],
                |row| row.get(0),
            )
            .optional()?;
        Ok(val)
    }

    pub fn set_setting(&self, key: &str, value: &str) -> Result<()> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        conn.execute(
            "INSERT INTO kv_settings (key, value)
             VALUES (?1, ?2)
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn delete_setting(&self, key: &str) -> Result<()> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        conn.execute("DELETE FROM kv_settings WHERE key = ?1", params![key])?;
        Ok(())
    }

    pub fn load_ipod_selection(&self) -> Result<IpodSyncSelection> {
        match self.get_setting("ipod_selection")? {
            Some(raw) => serde_json::from_str(&raw)
                .context("failed to deserialize persisted ipod_selection"),
            None => Ok(IpodSyncSelection::default()),
        }
    }

    pub fn save_ipod_selection(&self, sel: &IpodSyncSelection) -> Result<()> {
        let json = serde_json::to_string(sel)?;
        self.set_setting("ipod_selection", &json)?;
        if let Some(raw) = self.get_setting("portable_profiles")? {
            if let Ok(mut state) = serde_json::from_str::<PortableProfilesState>(&raw) {
                if let Some(p) = state
                    .profiles
                    .iter_mut()
                    .find(|p| p.id == "ipod-rockbox" || p.preset == PortableDevicePreset::IpodRockbox)
                {
                    p.selection = sel.clone();
                    let pjson = serde_json::to_string(&state)?;
                    self.set_setting("portable_profiles", &pjson)?;
                }
            }
        }
        Ok(())
    }

    pub fn load_portable_profiles(&self) -> Result<PortableProfilesState> {
        let legacy = self.load_ipod_selection().unwrap_or_default();
        match self.get_setting("portable_profiles")? {
            Some(raw) => {
                let mut state: PortableProfilesState = serde_json::from_str(&raw)
                    .context("failed to deserialize persisted portable_profiles")?;
                if state.profiles.is_empty() {
                    return Ok(PortableProfilesState::default_seeded(legacy));
                }
                if !state.profiles.iter().any(|p| p.id == state.active_profile_id) {
                    state.active_profile_id = state.profiles[0].id.clone();
                }
                Ok(state)
            }
            None => Ok(PortableProfilesState::default_seeded(legacy)),
        }
    }

    pub fn save_portable_profiles(&self, state: &PortableProfilesState) -> Result<()> {
        let json = serde_json::to_string(state)?;
        self.set_setting("portable_profiles", &json)?;
        if let Some(ipod) = state
            .profiles
            .iter()
            .find(|p| p.id == "ipod-rockbox" || p.preset == PortableDevicePreset::IpodRockbox)
        {
            let sel_json = serde_json::to_string(&ipod.selection)?;
            self.set_setting("ipod_selection", &sel_json)?;
        }
        Ok(())
    }

    pub fn get_album_formats(&self, album_ids: &[String]) -> HashMap<String, String> {
        let mut out = HashMap::new();
        if album_ids.is_empty() {
            return out;
        }
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let Ok(mut stmt) =
            conn.prepare("SELECT format_label FROM album_audio_meta WHERE album_id = ?1")
        else {
            return out;
        };
        for id in album_ids {
            if let Ok(Some(label)) = stmt
                .query_row(params![id], |r| r.get::<_, String>(0))
                .optional()
            {
                out.insert(id.clone(), label);
            }
        }
        out
    }

    pub fn save_album_format(&self, album_id: &str, format_label: &str, updated_at_ms: u64) {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let _ = conn.execute(
            "INSERT INTO album_audio_meta (album_id, format_label, updated_at_ms)
             VALUES (?1, ?2, ?3)
             ON CONFLICT(album_id) DO UPDATE SET
               format_label = excluded.format_label,
               updated_at_ms = excluded.updated_at_ms",
            params![album_id, format_label, updated_at_ms as i64],
        );
    }

    pub fn get_artist_discography_cache(
        &self,
        artist_id: &str,
        now_ms: u64,
        max_age_ms: u64,
    ) -> Option<String> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let row: Option<(String, i64)> = conn
            .query_row(
                "SELECT payload, updated_at_ms FROM artist_meta_cache WHERE artist_id = ?1",
                params![artist_id],
                |r| Ok((r.get(0)?, r.get(1)?)),
            )
            .optional()
            .ok()
            .flatten();
        row.and_then(|(payload, updated_at)| {
            let age = now_ms.saturating_sub(updated_at.max(0) as u64);
            if age <= max_age_ms {
                Some(payload)
            } else {
                None
            }
        })
    }

    pub fn save_artist_discography_cache(
        &self,
        artist_id: &str,
        payload: &str,
        updated_at_ms: u64,
    ) {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let _ = conn.execute(
            "INSERT INTO artist_meta_cache (artist_id, payload, updated_at_ms)
             VALUES (?1, ?2, ?3)
             ON CONFLICT(artist_id) DO UPDATE SET
               payload = excluded.payload,
               updated_at_ms = excluded.updated_at_ms",
            params![artist_id, payload, updated_at_ms as i64],
        );
    }

    pub fn get_album_notes_cache(
        &self,
        cache_key: &str,
        now_ms: u64,
        max_age_ms: u64,
    ) -> Option<String> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let row: Option<(String, i64)> = conn
            .query_row(
                "SELECT payload, updated_at_ms FROM album_notes_cache WHERE album_id = ?1",
                params![cache_key],
                |r| Ok((r.get(0)?, r.get(1)?)),
            )
            .optional()
            .ok()
            .flatten();
        row.and_then(|(payload, updated_at)| {
            let age = now_ms.saturating_sub(updated_at.max(0) as u64);
            if age <= max_age_ms {
                Some(payload)
            } else {
                None
            }
        })
    }

    pub fn save_album_notes_cache(&self, cache_key: &str, payload: &str, updated_at_ms: u64) {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let _ = conn.execute(
            "INSERT INTO album_notes_cache (album_id, payload, updated_at_ms)
             VALUES (?1, ?2, ?3)
             ON CONFLICT(album_id) DO UPDATE SET
               payload = excluded.payload,
               updated_at_ms = excluded.updated_at_ms",
            params![cache_key, payload, updated_at_ms as i64],
        );
    }

    pub fn save_download_job(&self, job: &DownloadJob) {
        let Ok(payload) = serde_json::to_string(job) else {
            return;
        };
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let _ = conn.execute(
            "INSERT INTO download_jobs (id, payload, updated_at_ms)
             VALUES (?1, ?2, ?3)
             ON CONFLICT(id) DO UPDATE SET
               payload = excluded.payload,
               updated_at_ms = excluded.updated_at_ms",
            params![job.id, payload, job.updated_at_ms as i64],
        );
    }

    pub fn load_download_jobs(&self) -> Vec<DownloadJob> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let Ok(mut stmt) =
            conn.prepare("SELECT payload FROM download_jobs ORDER BY updated_at_ms DESC")
        else {
            return Vec::new();
        };
        let rows = match stmt.query_map([], |r| r.get::<_, String>(0)) {
            Ok(iter) => iter.flatten().collect::<Vec<_>>(),
            Err(_) => return Vec::new(),
        };
        rows.into_iter()
            .filter_map(|json| serde_json::from_str::<DownloadJob>(&json).ok())
            .collect()
    }

    pub fn delete_download_jobs(&self, ids: &[String]) {
        if ids.is_empty() {
            return;
        }
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        for id in ids {
            let _ = conn.execute("DELETE FROM download_jobs WHERE id = ?1", params![id]);
        }
    }

    pub fn has_lyrics_cache(&self, track_id: &str) -> bool {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        conn.query_row(
            "SELECT 1 FROM lyrics_cache WHERE track_id = ?1",
            params![track_id],
            |_| Ok(true),
        )
        .optional()
        .ok()
        .flatten()
        .unwrap_or(false)
    }

    pub fn count_lyrics_cache(&self) -> u64 {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        conn.query_row(
            "SELECT COUNT(*) FROM lyrics_cache WHERE plain_text != ''",
            [],
            |r| r.get::<_, i64>(0),
        )
        .unwrap_or(0)
        .max(0) as u64
    }

    pub fn upsert_lyrics_cache(&self, track: &Track, lyrics: &Lyrics, updated_at_ms: u64) {
        let lines: Vec<&str> = lyrics
            .lines
            .iter()
            .map(|l| l.text.trim())
            .filter(|t| !t.is_empty())
            .collect();
        let plain_text = lines.join("\n");
        let search_text = if plain_text.is_empty() {
            String::new()
        } else {
            fold_search_text(&plain_text)
        };
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let _ = conn.execute(
            "INSERT INTO lyrics_cache (
                track_id, title, artist, artist_id, album, album_id, cover_art_id,
                synced, plain_text, search_text, updated_at_ms
             ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)
             ON CONFLICT(track_id) DO UPDATE SET
               title = excluded.title,
               artist = excluded.artist,
               artist_id = excluded.artist_id,
               album = excluded.album,
               album_id = excluded.album_id,
               cover_art_id = excluded.cover_art_id,
               synced = excluded.synced,
               plain_text = excluded.plain_text,
               search_text = excluded.search_text,
               updated_at_ms = excluded.updated_at_ms",
            params![
                track.id,
                track.title,
                track.artist,
                track.artist_id,
                track.album,
                track.album_id,
                track.cover_art_id,
                i64::from(lyrics.synced),
                plain_text,
                search_text,
                updated_at_ms as i64,
            ],
        );
    }

    pub fn search_lyrics_cache(&self, query: &str, limit: usize) -> Vec<LyricsSearchHit> {
        let folded_q = fold_search_text(query);
        if folded_q.chars().count() < 2 {
            return Vec::new();
        }
        let pattern = format!("%{}%", escape_like(&folded_q));
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let Ok(mut stmt) = conn.prepare(
            "SELECT track_id, title, artist, artist_id, album, album_id, cover_art_id,
                    synced, plain_text
             FROM lyrics_cache
             WHERE plain_text != '' AND search_text LIKE ?1 ESCAPE '\\'
             ORDER BY updated_at_ms DESC
             LIMIT ?2",
        ) else {
            return Vec::new();
        };
        let rows = match stmt.query_map(params![pattern, (limit.max(1) * 3) as i64], |r| {
            Ok((
                r.get::<_, String>(0)?,
                r.get::<_, String>(1)?,
                r.get::<_, String>(2)?,
                r.get::<_, Option<String>>(3)?,
                r.get::<_, String>(4)?,
                r.get::<_, Option<String>>(5)?,
                r.get::<_, Option<String>>(6)?,
                r.get::<_, i64>(7)? != 0,
                r.get::<_, String>(8)?,
            ))
        }) {
            Ok(iter) => iter.flatten().collect::<Vec<_>>(),
            Err(_) => return Vec::new(),
        };

        let mut hits = Vec::new();
        for (
            track_id,
            title,
            artist,
            artist_id,
            album,
            album_id,
            cover_art_id,
            synced,
            plain_text,
        ) in rows
        {
            let lines: Vec<&str> = plain_text.lines().collect();
            let Some((matched_line, prev_line, next_line)) = find_matching_line(&lines, &folded_q)
            else {
                continue;
            };
            hits.push(LyricsSearchHit {
                track_id,
                title,
                artist,
                artist_id,
                album,
                album_id,
                cover_art_id,
                matched_line,
                prev_line,
                next_line,
                synced,
            });
            if hits.len() >= limit {
                break;
            }
        }
        hits
    }

    pub fn available_stat_months(&self, tz_offset_min: i32, now_ms: u64) -> Vec<String> {
        let mut months = HashSet::new();
        months.insert(current_month_key(now_ms, tz_offset_min));
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        if let Ok(mut stmt) = conn.prepare("SELECT played_at_ms FROM play_history") {
            if let Ok(rows) = stmt.query_map([], |r| r.get::<_, i64>(0)) {
                for ts in rows.flatten() {
                    if ts >= 0 {
                        months.insert(month_key_for_ms(ts as u64, tz_offset_min));
                    }
                }
            }
        }
        let mut sorted: Vec<String> = months.into_iter().collect();
        sorted.sort_by(|a, b| b.cmp(a));
        sorted
    }

    pub fn top_track_counts_for_artist(&self, artist_name: &str) -> HashMap<String, u64> {
        let mut out = HashMap::new();
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let Ok(mut stmt) = conn.prepare(
            "SELECT track_id, COUNT(*) as plays
             FROM play_history
             WHERE LOWER(artist) = LOWER(?1)
             GROUP BY track_id",
        ) else {
            return out;
        };
        if let Ok(rows) = stmt.query_map(params![artist_name], |r| {
            Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?.max(0) as u64))
        }) {
            for row in rows.flatten() {
                out.insert(row.0, row.1);
            }
        }
        out
    }

    pub fn record_play(
        &self,
        track: &Track,
        listened_ms: u64,
        device: Option<&DeviceInfo>,
        played_at_ms: u64,
    ) -> Result<bool> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        // Deduplicate same track recorded within 60 seconds (e.g. client scrobble + Hub tracker).
        let last_ts: Option<i64> = conn
            .query_row(
                "SELECT played_at_ms FROM play_history
                 WHERE track_id = ?1
                 ORDER BY played_at_ms DESC
                 LIMIT 1",
                params![track.id],
                |row| row.get(0),
            )
            .optional()?;
        if let Some(prev) = last_ts {
            if (played_at_ms as i64).saturating_sub(prev).abs() < 60_000 {
                return Ok(false);
            }
        }

        let (device_id, device_name, device_kind) = match device {
            Some(d) => (
                d.id.clone(),
                d.name.clone(),
                serde_json::to_value(d.kind)
                    .ok()
                    .and_then(|v| v.as_str().map(str::to_owned))
                    .unwrap_or_else(|| "unknown".into()),
            ),
            None => ("".into(), "Desconhecido".into(), "unknown".into()),
        };

        let clamped_listened = if track.duration_ms > 0 {
            listened_ms.min(track.duration_ms)
        } else {
            listened_ms
        };

        conn.execute(
            "INSERT INTO play_history (
                track_id, title, artist, artist_id, album, album_id, cover_art_id, genre,
                duration_ms, listened_ms, device_id, device_name, device_kind, played_at_ms
            ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14)",
            params![
                track.id,
                track.title,
                track.artist,
                track.artist_id,
                track.album,
                track.album_id,
                track.cover_art_id,
                track.genre,
                track.duration_ms as i64,
                clamped_listened as i64,
                device_id,
                device_name,
                device_kind,
                played_at_ms as i64,
            ],
        )?;
        Ok(true)
    }

    /// Inserts a historical play (e.g. from Rockbox `.scrobbler.log`) with idempotent
    /// deduplication against ANY existing play of the same track within ±60 seconds.
    pub fn record_historical_play(
        &self,
        track: &Track,
        listened_ms: u64,
        device_id: &str,
        device_name: &str,
        device_kind: &str,
        played_at_ms: u64,
    ) -> Result<bool> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let existing: Option<i64> = conn
            .query_row(
                "SELECT id FROM play_history
                 WHERE track_id = ?1 AND ABS(played_at_ms - ?2) < 60000
                 LIMIT 1",
                params![track.id, played_at_ms as i64],
                |row| row.get(0),
            )
            .optional()?;
        if existing.is_some() {
            return Ok(false);
        }

        let clamped_listened = if track.duration_ms > 0 {
            listened_ms.min(track.duration_ms)
        } else {
            listened_ms
        };

        conn.execute(
            "INSERT INTO play_history (
                track_id, title, artist, artist_id, album, album_id, cover_art_id, genre,
                duration_ms, listened_ms, device_id, device_name, device_kind, played_at_ms
            ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14)",
            params![
                track.id,
                track.title,
                track.artist,
                track.artist_id,
                track.album,
                track.album_id,
                track.cover_art_id,
                track.genre,
                track.duration_ms as i64,
                clamped_listened as i64,
                device_id,
                device_name,
                device_kind,
                played_at_ms as i64,
            ],
        )?;
        Ok(true)
    }

    pub fn query_stats(
        &self,
        range_label: &str,
        since_ms: Option<u64>,
        until_ms: Option<u64>,
        tz_offset_min: i32,
    ) -> Result<ListeningStats> {
        let conn = self.conn.lock().expect("sqlite mutex poisoned");
        let min_ts = since_ms.unwrap_or(0) as i64;
        let max_ts = until_ms.map(|u| u as i64).unwrap_or(i64::MAX);
        let mut stmt = conn.prepare(
            "SELECT track_id, title, artist, artist_id, album, album_id, cover_art_id, genre,
                    listened_ms, device_id, device_name, device_kind, played_at_ms
             FROM play_history
             WHERE played_at_ms >= ?1 AND played_at_ms < ?2
             ORDER BY played_at_ms DESC",
        )?;

        struct Row {
            track_id: String,
            title: String,
            artist: String,
            artist_id: Option<String>,
            album: String,
            album_id: Option<String>,
            cover_art_id: Option<String>,
            genre: Option<String>,
            listened_ms: u64,
            device_id: String,
            device_name: String,
            device_kind: String,
            played_at_ms: u64,
        }

        let rows = stmt
            .query_map(params![min_ts, max_ts], |r| {
                Ok(Row {
                    track_id: r.get(0)?,
                    title: r.get(1)?,
                    artist: r.get(2)?,
                    artist_id: r.get(3)?,
                    album: r.get(4)?,
                    album_id: r.get(5)?,
                    cover_art_id: r.get(6)?,
                    genre: r.get(7)?,
                    listened_ms: r.get::<_, i64>(8)?.max(0) as u64,
                    device_id: r.get(9)?,
                    device_name: r.get(10)?,
                    device_kind: r.get(11)?,
                    played_at_ms: r.get::<_, i64>(12)?.max(0) as u64,
                })
            })?
            .collect::<rusqlite::Result<Vec<_>>>()?;

        let mut total_plays = 0u64;
        let mut total_listened_ms = 0u64;
        let mut unique_tracks = HashSet::new();
        let mut unique_albums = HashSet::new();
        let mut unique_artists = HashSet::new();
        let mut albums: HashMap<String, StatAlbum> = HashMap::new();
        let mut artists: HashMap<String, StatArtist> = HashMap::new();
        let mut tracks: HashMap<String, StatTrack> = HashMap::new();
        let mut genres: HashMap<String, StatGenre> = HashMap::new();
        let mut devices: HashMap<String, StatDevice> = HashMap::new();
        let mut hours = [0u64; 24];
        let mut recent = Vec::new();

        for row in rows {
            total_plays += 1;
            total_listened_ms = total_listened_ms.saturating_add(row.listened_ms);
            unique_tracks.insert(row.track_id.clone());
            let alb_key = row.album_id.clone().unwrap_or_else(|| {
                format!(
                    "{}::{}",
                    row.artist.to_lowercase(),
                    row.album.to_lowercase()
                )
            });
            unique_albums.insert(alb_key.clone());
            let art_key = row
                .artist_id
                .clone()
                .unwrap_or_else(|| row.artist.to_lowercase());
            unique_artists.insert(art_key.clone());

            let local_ms = (row.played_at_ms as i64) - (tz_offset_min as i64 * 60_000);
            let hour = local_ms.div_euclid(3_600_000).rem_euclid(24) as usize;
            hours[hour] = hours[hour].saturating_add(1);

            let a_entry = albums.entry(alb_key).or_insert_with(|| StatAlbum {
                album_id: row.album_id.clone(),
                album: row.album.clone(),
                artist: row.artist.clone(),
                artist_id: row.artist_id.clone(),
                cover_art_id: row.cover_art_id.clone(),
                plays: 0,
                listened_ms: 0,
            });
            a_entry.plays += 1;
            a_entry.listened_ms = a_entry.listened_ms.saturating_add(row.listened_ms);
            if a_entry.cover_art_id.is_none() {
                a_entry.cover_art_id = row.cover_art_id.clone();
            }

            let ar_entry = artists.entry(art_key).or_insert_with(|| StatArtist {
                artist_id: row.artist_id.clone(),
                artist: row.artist.clone(),
                cover_art_id: row.cover_art_id.clone(),
                plays: 0,
                listened_ms: 0,
            });
            ar_entry.plays += 1;
            ar_entry.listened_ms = ar_entry.listened_ms.saturating_add(row.listened_ms);
            if ar_entry.cover_art_id.is_none() {
                ar_entry.cover_art_id = row.cover_art_id.clone();
            }

            let t_entry = tracks
                .entry(row.track_id.clone())
                .or_insert_with(|| StatTrack {
                    track_id: row.track_id.clone(),
                    title: row.title.clone(),
                    artist: row.artist.clone(),
                    artist_id: row.artist_id.clone(),
                    album: row.album.clone(),
                    album_id: row.album_id.clone(),
                    cover_art_id: row.cover_art_id.clone(),
                    plays: 0,
                    listened_ms: 0,
                });
            t_entry.plays += 1;
            t_entry.listened_ms = t_entry.listened_ms.saturating_add(row.listened_ms);

            if let Some(g) = row
                .genre
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                let g_entry = genres.entry(g.to_lowercase()).or_insert_with(|| StatGenre {
                    genre: g.to_owned(),
                    plays: 0,
                    listened_ms: 0,
                });
                g_entry.plays += 1;
                g_entry.listened_ms = g_entry.listened_ms.saturating_add(row.listened_ms);
            }

            let dev_key = if row.device_id.is_empty() {
                row.device_name.clone()
            } else {
                row.device_id.clone()
            };
            let d_entry = devices.entry(dev_key).or_insert_with(|| StatDevice {
                device_id: row.device_id.clone(),
                device_name: row.device_name.clone(),
                device_kind: row.device_kind.clone(),
                plays: 0,
                listened_ms: 0,
            });
            d_entry.plays += 1;
            d_entry.listened_ms = d_entry.listened_ms.saturating_add(row.listened_ms);

            if recent.len() < 20 {
                recent.push(RecentPlay {
                    track_id: row.track_id,
                    title: row.title,
                    artist: row.artist,
                    artist_id: row.artist_id,
                    album: row.album,
                    album_id: row.album_id,
                    cover_art_id: row.cover_art_id,
                    device_name: row.device_name,
                    played_at_ms: row.played_at_ms,
                });
            }
        }

        let mut top_albums: Vec<StatAlbum> = albums.into_values().collect();
        top_albums.sort_by(|a, b| {
            b.plays
                .cmp(&a.plays)
                .then_with(|| b.listened_ms.cmp(&a.listened_ms))
        });
        top_albums.truncate(12);

        let mut top_artists: Vec<StatArtist> = artists.into_values().collect();
        top_artists.sort_by(|a, b| {
            b.plays
                .cmp(&a.plays)
                .then_with(|| b.listened_ms.cmp(&a.listened_ms))
        });
        top_artists.truncate(10);

        let mut top_tracks: Vec<StatTrack> = tracks.into_values().collect();
        top_tracks.sort_by(|a, b| {
            b.plays
                .cmp(&a.plays)
                .then_with(|| b.listened_ms.cmp(&a.listened_ms))
        });
        top_tracks.truncate(15);

        let mut top_genres: Vec<StatGenre> = genres.into_values().collect();
        top_genres.sort_by(|a, b| {
            b.plays
                .cmp(&a.plays)
                .then_with(|| b.listened_ms.cmp(&a.listened_ms))
        });
        top_genres.truncate(8);

        let mut by_device: Vec<StatDevice> = devices.into_values().collect();
        by_device.sort_by(|a, b| {
            b.plays
                .cmp(&a.plays)
                .then_with(|| b.listened_ms.cmp(&a.listened_ms))
        });

        let peak_hour = hours
            .iter()
            .enumerate()
            .filter(|(_, &count)| count > 0)
            .max_by_key(|(_, &count)| count)
            .map(|(h, _)| h as u8);

        let by_hour = hours
            .iter()
            .enumerate()
            .map(|(h, &plays)| HourBucket {
                hour: h as u8,
                plays,
            })
            .collect();

        Ok(ListeningStats {
            range: range_label.to_owned(),
            total_plays,
            total_listened_ms,
            unique_tracks: unique_tracks.len() as u64,
            unique_albums: unique_albums.len() as u64,
            unique_artists: unique_artists.len() as u64,
            peak_hour,
            top_albums,
            top_artists,
            top_tracks,
            top_genres,
            by_hour,
            by_device,
            recent,
        })
    }
}

/// Folds accents/diacritics and case for accent-insensitive search matching.
pub fn fold_search_text(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.chars().flat_map(char::to_lowercase) {
        let mapped = match ch {
            'á' | 'à' | 'â' | 'ã' | 'ä' | 'å' => 'a',
            'é' | 'è' | 'ê' | 'ë' => 'e',
            'í' | 'ì' | 'î' | 'ï' => 'i',
            'ó' | 'ò' | 'ô' | 'õ' | 'ö' => 'o',
            'ú' | 'ù' | 'û' | 'ü' => 'u',
            'ç' => 'c',
            'ñ' => 'n',
            'ý' | 'ÿ' => 'y',
            c if c.is_alphanumeric() => c,
            c if c.is_whitespace() => ' ',
            _ => ' ',
        };
        if mapped == ' ' && (out.is_empty() || out.ends_with(' ')) {
            continue;
        }
        out.push(mapped);
    }
    out.trim().to_owned()
}

fn escape_like(s: &str) -> String {
    s.replace('\\', "\\\\")
        .replace('%', "\\%")
        .replace('_', "\\_")
}

fn find_matching_line(
    lines: &[&str],
    folded_query: &str,
) -> Option<(String, Option<String>, Option<String>)> {
    if folded_query.is_empty() {
        return None;
    }
    for (idx, line) in lines.iter().enumerate() {
        if fold_search_text(line).contains(folded_query) {
            let prev = idx
                .checked_sub(1)
                .and_then(|i| lines.get(i))
                .map(|s| (*s).to_owned());
            let next = lines.get(idx + 1).map(|s| (*s).to_owned());
            return Some(((*line).to_owned(), prev, next));
        }
    }
    // Fallback for multi-line phrase matches (query spanning consecutive lines).
    for idx in 0..lines.len().saturating_sub(1) {
        let combined = format!("{} {}", lines[idx], lines[idx + 1]);
        if fold_search_text(&combined).contains(folded_query) {
            let prev = idx
                .checked_sub(1)
                .and_then(|i| lines.get(i))
                .map(|s| (*s).to_owned());
            let next = lines.get(idx + 2).map(|s| (*s).to_owned());
            return Some((format!("{} / {}", lines[idx], lines[idx + 1]), prev, next));
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use sarau_core::{DeviceCapabilities, DeviceKind};

    fn sample_track(id: &str, album_id: &str, artist: &str, genre: &str) -> Track {
        Track {
            id: id.into(),
            title: format!("Song {id}"),
            artist: artist.into(),
            artist_id: Some(format!("art-{artist}")),
            album: format!("Album {album_id}"),
            album_id: Some(album_id.into()),
            duration_ms: 180_000,
            track_number: Some(1),
            disc_number: Some(1),
            year: Some(2024),
            cover_art_id: Some(format!("cov-{album_id}")),
            content_type: Some("audio/flac".into()),
            suffix: Some("flac".into()),
            bit_rate: Some(950),
            bit_depth: Some(16),
            sampling_rate: Some(44100),
            genre: Some(genre.into()),
            genres: Vec::new(),
            starred: false,
        }
    }

    #[test]
    fn play_history_dedups_and_aggregates_stats() {
        let store = SessionStore::in_memory().unwrap();
        let dev = DeviceInfo {
            id: "pc-1".into(),
            name: "Fedora".into(),
            kind: DeviceKind::Desktop,
            capabilities: DeviceCapabilities::default(),
            connected_at_ms: 0,
            last_seen_ms: 0,
        };
        let t1 = sample_track("t1", "alb1", "Incubus", "Rock");
        let t2 = sample_track("t2", "alb1", "Incubus", "Rock");

        assert!(store
            .record_play(&t1, 180_000, Some(&dev), 1_000_000)
            .unwrap());
        // Within 60s window -> deduplicated.
        assert!(!store
            .record_play(&t1, 180_000, Some(&dev), 1_030_000)
            .unwrap());
        // After 60s window -> recorded again.
        assert!(store
            .record_play(&t1, 180_000, Some(&dev), 1_100_000)
            .unwrap());
        assert!(store
            .record_play(&t2, 120_000, Some(&dev), 1_200_000)
            .unwrap());

        let stats = store.query_stats("all", None, None, 0).unwrap();
        assert_eq!(stats.total_plays, 3);
        assert_eq!(stats.total_listened_ms, 480_000);
        assert_eq!(stats.unique_tracks, 2);
        assert_eq!(stats.unique_albums, 1);
        assert_eq!(stats.unique_artists, 1);
        assert_eq!(stats.top_albums[0].plays, 3);
        assert_eq!(stats.top_genres[0].genre, "Rock");
        assert_eq!(stats.by_device[0].device_name, "Fedora");
    }

    #[test]
    fn monthly_stats_filters_bounds_and_lists_months() {
        let store = SessionStore::in_memory().unwrap();
        let t1 = sample_track("t1", "alb1", "Los Hermanos", "MPB");
        let t2 = sample_track("t2", "alb2", "Incubus", "Rock");
        let (_, nov_start, nov_end) = crate::stats::parse_month("2026-11", 0).unwrap();
        let (_, dec_start, dec_end) = crate::stats::parse_month("2026-12", 0).unwrap();

        store
            .record_play(&t1, 180_000, None, nov_start + 3_600_000)
            .unwrap();
        store
            .record_play(&t2, 200_000, None, dec_start + 3_600_000)
            .unwrap();

        let nov = store
            .query_stats("2026-11", Some(nov_start), Some(nov_end), 0)
            .unwrap();
        assert_eq!(nov.total_plays, 1);
        assert_eq!(nov.top_artists[0].artist, "Los Hermanos");

        let dec = store
            .query_stats("2026-12", Some(dec_start), Some(dec_end), 0)
            .unwrap();
        assert_eq!(dec.total_plays, 1);
        assert_eq!(dec.top_artists[0].artist, "Incubus");

        let months = store.available_stat_months(0, dec_start + 10_000);
        assert_eq!(months, vec!["2026-12", "2026-11"]);
    }

    #[test]
    fn lyrics_cache_search_is_accent_insensitive_and_returns_context() {
        let store = SessionStore::in_memory().unwrap();
        let track = sample_track("t-lyr", "alb-v", "Los Hermanos", "MPB");
        let lyrics = Lyrics {
            synced: true,
            source: Some("embedded".into()),
            lines: vec![
                sarau_core::LyricsLine {
                    start_ms: Some(0),
                    text: "Quando o sol se esconder".into(),
                },
                sarau_core::LyricsLine {
                    start_ms: Some(4000),
                    text: "Meu coração vai te encontrar".into(),
                },
                sarau_core::LyricsLine {
                    start_ms: Some(8000),
                    text: "Na curva calma da manhã".into(),
                },
            ],
        };
        store.upsert_lyrics_cache(&track, &lyrics, 12345);
        assert!(store.has_lyrics_cache("t-lyr"));
        assert_eq!(store.count_lyrics_cache(), 1);

        let hits = store.search_lyrics_cache("coracao", 10);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].track_id, "t-lyr");
        assert_eq!(hits[0].matched_line, "Meu coração vai te encontrar");
        assert_eq!(
            hits[0].prev_line.as_deref(),
            Some("Quando o sol se esconder")
        );
        assert_eq!(
            hits[0].next_line.as_deref(),
            Some("Na curva calma da manhã")
        );

        // Multi-line phrase matching works too.
        let hits2 = store.search_lyrics_cache("CORAÇÃO VAI", 10);
        assert_eq!(hits2.len(), 1);
    }

    #[test]
    fn ipod_selection_defaults_empty_and_round_trips() {
        let store = SessionStore::in_memory().unwrap();
        let initial = store.load_ipod_selection().unwrap();
        assert!(initial.album_ids.is_empty());
        assert!(initial.artist_ids.is_empty());
        assert!(initial.genres.is_empty());
        assert!(initial.playlist_ids.is_empty());
        assert_eq!(initial.top_artists_count, 10);
        assert!(initial.excluded_artist_ids.is_empty());
        assert!(initial.excluded_album_ids.is_empty());
        assert!(!initial.auto_playlists);
        assert!(!initial.smart_fill_enabled);
        assert!(!initial.delete_unselected);
        assert_eq!(initial.artwork_max_px, 300);

        let updated = IpodSyncSelection {
            album_ids: vec!["alb-1".into()],
            genres: vec!["Grunge".into()],
            rockbox_tint: "emerald".into(),
            top_artists_count: 15,
            excluded_artist_ids: vec!["art-skip".into()],
            excluded_album_ids: vec!["alb-skip".into()],
            auto_playlists: true,
            ..initial
        };
        store.save_ipod_selection(&updated).unwrap();
        let loaded = store.load_ipod_selection().unwrap();
        assert_eq!(loaded, updated);
    }

    #[test]
    fn portable_profiles_seed_from_legacy_ipod_selection_and_round_trip() {
        let store = SessionStore::in_memory().unwrap();
        let legacy = IpodSyncSelection {
            artist_ids: vec!["beatles".into()],
            rockbox_tint: "vfd-brass".into(),
            ..IpodSyncSelection::default()
        };
        store.save_ipod_selection(&legacy).unwrap();

        let seeded = store.load_portable_profiles().unwrap();
        assert_eq!(seeded.profiles.len(), 3);
        assert_eq!(seeded.active_profile_id, "ipod-rockbox");
        assert_eq!(seeded.profiles[0].selection.artist_ids, vec!["beatles"]);
        assert_eq!(seeded.profiles[0].selection.rockbox_tint, "vfd-brass");
        assert_eq!(seeded.profiles[1].id, "echo-mini");
        assert_eq!(seeded.profiles[2].id, "sony-walkman");

        let mut changed = seeded;
        changed.active_profile_id = "sony-walkman".into();
        changed.profiles[2].selection.album_ids = vec!["alb-sony".into()];
        store.save_portable_profiles(&changed).unwrap();
        let reloaded = store.load_portable_profiles().unwrap();
        assert_eq!(reloaded, changed);
    }

    #[test]
    fn record_historical_play_deduplicates_out_of_order_timestamps() {
        let store = SessionStore::in_memory().unwrap();
        let t = sample_track("t-ipod", "alb-construcao", "Chico Buarque", "MPB");
        let ts_old = 1_700_000_000_000;
        let ts_new = 1_700_000_500_000;
        assert!(store
            .record_historical_play(&t, 180_000, "ipod-rockbox", "iPod 5.5G (Rockbox)", "ipod", ts_new)
            .unwrap());
        assert!(store
            .record_historical_play(&t, 180_000, "ipod-rockbox", "iPod 5.5G (Rockbox)", "ipod", ts_old)
            .unwrap());
        // Duplicate within 60s of the older play -> rejected even though newer play exists.
        assert!(!store
            .record_historical_play(
                &t,
                180_000,
                "ipod-rockbox",
                "iPod 5.5G (Rockbox)",
                "ipod",
                ts_old + 25_000
            )
            .unwrap());
        let stats = store.query_stats("all", None, None, 0).unwrap();
        assert_eq!(stats.total_plays, 2);
        assert!(stats
            .by_device
            .iter()
            .any(|d| d.device_name == "iPod 5.5G (Rockbox)" && d.plays == 2));
    }
}
