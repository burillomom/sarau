use std::collections::{HashMap, HashSet};

use axum::body::{to_bytes, Body};
use axum::extract::ws::{Message, WebSocket, WebSocketUpgrade};
use axum::extract::{Path, Query, State};
use axum::http::header::{
    ACCEPT_RANGES, AUTHORIZATION, CACHE_CONTROL, CONTENT_LENGTH, CONTENT_RANGE, CONTENT_TYPE, RANGE,
};
use axum::http::{HeaderMap, HeaderValue, Method, StatusCode, Uri};
use axum::response::{IntoResponse, Response};
use axum::routing::{any, get, post, put};
use axum::{Json, Router};
use futures_util::future::join_all;
use futures_util::{SinkExt, StreamExt};
use rand::seq::SliceRandom;
use sarau_core::{
    Album, AlbumDetail, AlbumListKind, Artist, ClientCommand, ClientMessage, DeviceInfo, Genre,
    HomeShelf, ImportScrobblesRequest, ImportScrobblesResponse, IpodPlannedPlaylist,
    IpodPlannedTrack, IpodResolveResponse, IpodResolvedArtist, IpodSyncSelection, Lyrics,
    PortableAlbumBadge, PortableAlbumDevicesResponse, PortableAudioMode, PortableProfile,
    PortableProfilesState,
    LyricsSearchResponse, MixPlaylist, ServerMessage, SubsonicError, Track, PROTOCOL_VERSION,
};
use serde::{Deserialize, Serialize};
use tokio::sync::mpsc;
use tower_http::cors::{Any, CorsLayer};
use tower_http::services::{ServeDir, ServeFile};
use tower_http::trace::TraceLayer;
use tracing::{debug, info, warn};

use crate::album_meta::fetch_album_liner_notes;
use crate::artist_meta::{
    fetch_artist_discography, format_album_audio_label, search_external_albums,
};
use crate::coordinator::now_ms;
use crate::genres::{
    EditGenresRequest, RemoveGenreRequest, RenameGenreRequest, SetGenreParentRequest,
};
use crate::listenbrainz::ListenBrainzSaveRequest;
use crate::party::{qr_matrix, qr_svg, render_guest_html};
use crate::slskd::DownloadRequest;
use crate::stats::{parse_month, parse_range};
use crate::weather::{WeatherConfigResponse, WeatherCurrentResponse, WeatherLocation};
use crate::AppState;

pub fn build_router(state: AppState) -> Router {
    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers(Any);

    let web_dir = state.web_dir.clone();

    let router = Router::new()
        .route("/api/health", get(health))
        .route("/api/ws", get(ws_handler))
        .route("/api/session", get(get_session))
        .route("/api/library/home", get(library_home))
        .route("/api/library/mix", get(library_mix))
        .route("/api/library/albums", get(library_albums))
        .route("/api/library/albums/{id}", get(library_album_detail))
        .route("/api/library/albums/{id}/notes", get(library_album_notes))
        .route("/api/library/artists", get(library_artists))
        .route("/api/library/artists/{id}", get(library_artist_detail))
        .route(
            "/api/library/artists/{id}/discography",
            get(library_artist_discography),
        )
        .route("/api/library/genres", get(library_genres))
        .route("/api/library/genres/tree", get(library_genres_tree))
        .route(
            "/api/library/genres/hierarchy",
            put(library_genres_set_parent),
        )
        .route("/api/library/genres/rename", post(library_genres_rename))
        .route("/api/library/genres/remove", post(library_genres_remove))
        .route("/api/library/genres/sync", post(library_genres_sync))
        .route(
            "/api/library/albums/{id}/genres",
            put(library_album_set_genres),
        )
        .route(
            "/api/library/tracks/{id}/genres",
            put(library_track_set_genres),
        )
        .route(
            "/api/library/artists/{id}/genres",
            put(library_artist_set_genres),
        )
        .route("/api/library/playlists", get(library_playlists))
        .route("/api/library/playlists/{id}", get(library_playlist_detail))
        .route("/api/library/starred", get(library_starred))
        .route(
            "/api/library/star/{id}",
            post(library_star).delete(library_unstar),
        )
        .route("/api/library/search", get(library_search))
        .route("/api/library/discover", get(library_discover))
        .route("/api/downloads", get(downloads_list).post(downloads_create))
        .route(
            "/api/downloads/finished",
            axum::routing::delete(downloads_clear_finished),
        )
        .route(
            "/api/downloads/{id}/next-source",
            post(downloads_next_source),
        )
        .route("/api/downloads/{id}/cancel", post(downloads_cancel))
        .route("/api/downloads/{id}/retry", post(downloads_retry))
        .route("/api/library/lyrics/search", get(library_lyrics_search))
        .route("/api/library/lyrics/index", post(library_lyrics_index))
        .route(
            "/api/library/lyrics/index/status",
            get(library_lyrics_index_status),
        )
        .route("/api/library/lyrics/{id}", get(library_lyrics))
        .route("/api/library/scrobble/{id}", post(library_scrobble))
        .route("/api/weather/search", get(weather_search))
        .route(
            "/api/weather/config",
            get(weather_get_config)
                .put(weather_save_config)
                .delete(weather_clear_config),
        )
        .route("/api/weather/current", get(weather_current))
        .route("/api/stats", get(stats_get))
        .route("/api/stats/months", get(stats_months))
        .route("/api/stats/import-scrobbles", post(stats_import_scrobbles))
        .route(
            "/api/ipod/selection",
            get(ipod_get_selection).put(ipod_save_selection),
        )
        .route("/api/ipod/resolve", post(ipod_resolve))
        .route(
            "/api/portable/profiles",
            get(portable_get_profiles).put(portable_save_profiles),
        )
        .route("/api/portable/resolve", post(portable_resolve))
        .route("/api/portable/album-devices", get(portable_album_devices))
        .route(
            "/api/portable/profiles/{id}/synced",
            put(portable_update_synced),
        )
        .route(
            "/api/listenbrainz/config",
            get(listenbrainz_get_config)
                .put(listenbrainz_save_config)
                .delete(listenbrainz_clear_config),
        )
        .route("/api/party/status", get(party_status))
        .route("/api/party/start", post(party_start))
        .route("/api/party/stop", post(party_stop))
        .route("/api/party/qr", get(party_qr))
        .route("/party/{code}", get(party_guest_page))
        .route("/api/party/{code}/state", get(party_guest_state))
        .route("/api/party/{code}/search", get(party_guest_search))
        .route("/api/party/{code}/album/{album_id}", get(party_guest_album))
        .route("/api/party/{code}/queue", post(party_guest_queue))
        .route("/api/party/{code}/cover/{cover_id}", get(party_guest_cover))
        .route("/api/media/stream/{track_id}", get(media_stream))
        .route("/api/media/cover/{cover_id}", get(media_cover))
        .route("/api/alexa/health", get(alexa_health))
        .route("/api/alexa/skill", post(alexa_skill))
        .route("/api/alexa/stream/{track_id}", get(alexa_stream))
        .route("/api/alexa/live/{gen}", get(alexa_live_stream))
        .route("/api/alexa/cover/{cover_id}", get(alexa_cover))
        .route("/api/alexa/remote/status", get(alexa_remote_status))
        .route(
            "/api/alexa/remote/connect",
            post(alexa_remote_connect).delete(alexa_remote_disconnect),
        )
        .route("/api/alexa/remote/sync", post(alexa_remote_sync))
        .route("/api/alexa/auth/start", post(alexa_auth_start))
        .route("/api/alexa/auth/status/{sid}", get(alexa_auth_status))
        .route("/api/alexa/auth/proxy/{sid}", get(alexa_auth_begin_proxy))
        .route("/api/alexa/auth/done/{sid}", get(alexa_auth_done))
        .route("/api/alexa/auth/h/{host}", any(alexa_auth_proxy_host_root))
        .route(
            "/api/alexa/auth/h/{host}/{*rest}",
            any(alexa_auth_proxy_host),
        )
        .route("/ap/{*rest}", any(alexa_auth_proxy_relative))
        .route("/gp/{*rest}", any(alexa_auth_proxy_relative))
        .route("/ax/{*rest}", any(alexa_auth_proxy_relative))
        .route("/a/{*rest}", any(alexa_auth_proxy_relative))
        .layer(cors)
        .layer(TraceLayer::new_for_http())
        .with_state(state);

    if let Some(dir) = web_dir {
        let index = dir.join("index.html");
        info!(dir = %dir.display(), "serving web client static assets");
        router.fallback_service(ServeDir::new(dir).fallback(ServeFile::new(index)))
    } else {
        router
    }
}

#[derive(Debug, Deserialize, Default)]
struct AuthQuery {
    token: Option<String>,
}

fn check_auth(
    state: &AppState,
    headers: &HeaderMap,
    query_token: Option<&str>,
) -> Result<(), Response> {
    let Some(expected) = state.auth_token.as_deref() else {
        return Ok(());
    };

    if let Some(auth_val) = headers.get(AUTHORIZATION).and_then(|v| v.to_str().ok()) {
        if let Some(bearer) = auth_val.strip_prefix("Bearer ") {
            if bearer.trim() == expected {
                return Ok(());
            }
        }
    }

    if let Some(tok) = query_token {
        if tok == expected {
            return Ok(());
        }
    }

    Err((
        StatusCode::UNAUTHORIZED,
        Json(serde_json::json!({ "error": "unauthorized" })),
    )
        .into_response())
}

fn map_subsonic_error(err: SubsonicError) -> Response {
    warn!(error = %err, "music source request failed");
    let status = match err {
        SubsonicError::Api { code: 40, .. } => StatusCode::UNAUTHORIZED,
        SubsonicError::Api { code: 70, .. } => StatusCode::NOT_FOUND,
        _ => StatusCode::BAD_GATEWAY,
    };
    (
        status,
        Json(serde_json::json!({ "error": err.to_string() })),
    )
        .into_response()
}

#[derive(Serialize)]
struct HealthResponse {
    status: &'static str,
    version: &'static str,
    protocol_version: u32,
    navidrome_connected: bool,
    online_devices: usize,
    auth_required: bool,
    alexa_enabled: bool,
    slskd_enabled: bool,
    tag_editing_enabled: bool,
}

async fn health(State(state): State<AppState>) -> Json<HealthResponse> {
    let navidrome_connected = state.subsonic.ping().await.is_ok();
    Json(HealthResponse {
        status: "ok",
        version: env!("CARGO_PKG_VERSION"),
        protocol_version: PROTOCOL_VERSION,
        navidrome_connected,
        online_devices: state.coordinator.online_device_count(),
        auth_required: state.auth_token.is_some(),
        alexa_enabled: state.alexa.enabled,
        slskd_enabled: state.slskd.is_enabled(),
        tag_editing_enabled: state.genres.is_tag_editing_enabled(),
    })
}

async fn get_session(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.coordinator.snapshot()).into_response()
}

async fn ws_handler(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    ws: WebSocketUpgrade,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    ws.on_upgrade(move |socket| handle_socket(state, socket))
}

async fn handle_socket(state: AppState, socket: WebSocket) {
    let (mut sink, mut stream) = socket.split();

    // First message must be Hello.
    let (device_id, device_info) = match stream.next().await {
        Some(Ok(Message::Text(text))) => match serde_json::from_str::<ClientMessage>(&text) {
            Ok(ClientMessage::Hello {
                protocol_version,
                device_id,
                name,
                kind,
                capabilities,
            }) => {
                if protocol_version != PROTOCOL_VERSION {
                    let err = ServerMessage::Error {
                        code: "unsupported_protocol".into(),
                        message: format!(
                            "expected protocol version {PROTOCOL_VERSION}, got {protocol_version}"
                        ),
                    };
                    if let Ok(json) = serde_json::to_string(&err) {
                        let _ = sink.send(Message::Text(json.into())).await;
                    }
                    return;
                }
                let now = now_ms();
                let info = DeviceInfo {
                    id: device_id.clone(),
                    name: if name.trim().is_empty() {
                        device_id.clone()
                    } else {
                        name
                    },
                    kind,
                    capabilities,
                    connected_at_ms: now,
                    last_seen_ms: now,
                };
                (device_id, info)
            }
            _ => {
                let err = ServerMessage::Error {
                    code: "expected_hello".into(),
                    message: "first websocket message must be hello".into(),
                };
                if let Ok(json) = serde_json::to_string(&err) {
                    let _ = sink.send(Message::Text(json.into())).await;
                }
                return;
            }
        },
        _ => return,
    };

    let (tx, mut rx) = mpsc::unbounded_channel::<ServerMessage>();
    let initial_snapshot = state.coordinator.connect_device(device_info, tx.clone());
    info!(device_id = %device_id, "device connected");

    let welcome = ServerMessage::Welcome {
        protocol_version: PROTOCOL_VERSION,
        device_id: device_id.clone(),
        snapshot: initial_snapshot,
    };
    if let Ok(json) = serde_json::to_string(&welcome) {
        if sink.send(Message::Text(json.into())).await.is_err() {
            state.coordinator.disconnect_device(&device_id);
            return;
        }
    }

    let send_task = tokio::spawn(async move {
        while let Some(msg) = rx.recv().await {
            if let Ok(json) = serde_json::to_string(&msg) {
                if sink.send(Message::Text(json.into())).await.is_err() {
                    break;
                }
            }
        }
    });

    while let Some(frame) = stream.next().await {
        match frame {
            Ok(Message::Text(text)) => match serde_json::from_str::<ClientMessage>(&text) {
                Ok(ClientMessage::Command { command }) => {
                    if matches!(command, ClientCommand::Next { auto_advance: true }) {
                        let snap = state.coordinator.snapshot();
                        let on_last = snap
                            .current_index
                            .is_some_and(|idx| idx + 1 >= snap.queue.len());
                        if on_last && state.coordinator.radio_seed_if_low().is_some() {
                            maybe_refill_radio(&state).await;
                        }
                    }
                    let should_check_radio = matches!(
                        command,
                        ClientCommand::Next { .. }
                            | ClientCommand::SetRadio { enabled: true }
                            | ClientCommand::JumpToIndex { .. }
                    );
                    if let Err(err) = state.coordinator.apply_command(command) {
                        let _ = tx.send(ServerMessage::Error {
                            code: "command_rejected".into(),
                            message: err.to_string(),
                        });
                    } else if should_check_radio {
                        let state_clone = state.clone();
                        tokio::spawn(async move {
                            maybe_refill_radio(&state_clone).await;
                        });
                    }
                }
                Ok(ClientMessage::Progress {
                    track_id,
                    position_ms,
                }) => {
                    state
                        .coordinator
                        .report_progress(device_id.clone(), track_id, position_ms);
                }
                Ok(ClientMessage::Ping { ts_ms }) => {
                    state.coordinator.touch_device(&device_id);
                    let _ = tx.send(ServerMessage::Pong {
                        ts_ms,
                        server_ts_ms: now_ms(),
                    });
                }
                Ok(ClientMessage::Hello { .. }) => {
                    debug!(device_id = %device_id, "ignoring duplicate hello frame");
                }
                Err(err) => {
                    let _ = tx.send(ServerMessage::Error {
                        code: "invalid_message".into(),
                        message: err.to_string(),
                    });
                }
            },
            Ok(Message::Close(_)) => break,
            Ok(Message::Ping(_) | Message::Pong(_) | Message::Binary(_)) => {}
            Err(err) => {
                debug!(device_id = %device_id, error = %err, "websocket read error");
                break;
            }
        }
    }

    state.coordinator.disconnect_device(&device_id);
    send_task.abort();
    info!(device_id = %device_id, "device disconnected");
}

async fn library_home(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }

    let (recent, newest, frequent, random, genres) = tokio::join!(
        state.subsonic.get_album_list(AlbumListKind::Recent, 14, 0),
        state.subsonic.get_album_list(AlbumListKind::Newest, 14, 0),
        state
            .subsonic
            .get_album_list(AlbumListKind::Frequent, 30, 0),
        state.subsonic.get_album_list(AlbumListKind::Random, 14, 0),
        state.subsonic.get_genres(),
    );

    let (recent, newest, mut frequent, random, genres) =
        match (recent, newest, frequent, random, genres) {
            (Err(err), Err(_), Err(_), Err(_), _) => return map_subsonic_error(err),
            (r, n, f, rnd, g) => (
                r.unwrap_or_default(),
                n.unwrap_or_default(),
                f.unwrap_or_default(),
                rnd.unwrap_or_default(),
                g.unwrap_or_default(),
            ),
        };

    let top_artists = rank_top_artists(&frequent, &recent, 12);
    frequent.truncate(14);
    let top_genres = genres.into_iter().take(6).collect();

    let mut recent = recent;
    let mut newest = newest;
    let mut random = random;
    enrich_album_slices_audio_format(
        &state,
        &mut [&mut recent, &mut newest, &mut frequent, &mut random],
        24,
    )
    .await;

    Json(HomeShelf {
        recent,
        newest,
        frequent,
        random,
        top_artists,
        top_genres,
    })
    .into_response()
}

fn rank_top_artists(frequent: &[Album], recent: &[Album], limit: usize) -> Vec<Artist> {
    struct Entry {
        score: usize,
        name: String,
        cover_art_id: Option<String>,
        album_count: u32,
        starred: bool,
    }

    let mut scores: HashMap<String, Entry> = HashMap::new();
    let mut record = |album: &Album, weight: usize| {
        let Some(id) = album.artist_id.as_deref().filter(|s| !s.trim().is_empty()) else {
            return;
        };
        let name = album.artist.trim();
        if name.is_empty() || name.eq_ignore_ascii_case("unknown artist") {
            return;
        }
        let entry = scores.entry(id.to_owned()).or_insert_with(|| Entry {
            score: 0,
            name: name.to_owned(),
            cover_art_id: album.cover_art_id.clone(),
            album_count: 0,
            starred: false,
        });
        entry.score += weight;
        entry.album_count = entry.album_count.saturating_add(1);
        if entry.cover_art_id.is_none() {
            entry.cover_art_id = album.cover_art_id.clone();
        }
    };

    for (idx, album) in frequent.iter().enumerate() {
        record(album, 30usize.saturating_sub(idx));
    }
    for (idx, album) in recent.iter().enumerate() {
        record(album, 14usize.saturating_sub(idx));
    }

    let mut ranked: Vec<(String, Entry)> = scores.into_iter().collect();
    ranked.sort_by(|a, b| {
        b.1.score
            .cmp(&a.1.score)
            .then_with(|| a.1.name.to_lowercase().cmp(&b.1.name.to_lowercase()))
    });

    ranked
        .into_iter()
        .take(limit)
        .map(|(id, e)| Artist {
            id,
            name: e.name,
            album_count: e.album_count,
            cover_art_id: e.cover_art_id,
            starred: e.starred,
        })
        .collect()
}

fn sort_album_tracks(tracks: &mut [Track]) {
    tracks.sort_by_key(|t| {
        (
            t.disc_number.unwrap_or(1),
            t.track_number.unwrap_or(u32::MAX),
        )
    });
}

fn collect_ordered_albums(
    mut details: Vec<AlbumDetail>,
    max_albums: usize,
    soft_track_limit: usize,
) -> Vec<Track> {
    details.retain(|d| !d.tracks.is_empty());
    details.shuffle(&mut rand::thread_rng());
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    let mut albums_added = 0usize;
    for mut detail in details {
        if albums_added >= max_albums || (albums_added >= 2 && out.len() >= soft_track_limit) {
            break;
        }
        sort_album_tracks(&mut detail.tracks);
        let before = out.len();
        for track in detail.tracks {
            if seen.insert(track.id.clone()) {
                out.push(track);
            }
        }
        if out.len() > before {
            albums_added += 1;
        }
    }
    out
}

fn dedup_and_shuffle(tracks: Vec<Track>, limit: usize) -> Vec<Track> {
    let mut seen = HashSet::new();
    let mut unique: Vec<Track> = tracks
        .into_iter()
        .filter(|t| seen.insert(t.id.clone()))
        .collect();
    unique.shuffle(&mut rand::thread_rng());
    unique.truncate(limit);
    unique
}

fn classify_moment_vibe(
    hour: u8,
    weekday: u8,
    condition: Option<&str>,
    temp_c: Option<f32>,
) -> &'static str {
    let cond = condition.unwrap_or("").trim().to_lowercase();
    let rainy = matches!(cond.as_str(), "rain" | "drizzle" | "storm" | "fog");
    let bright = matches!(cond.as_str(), "clear" | "partly_cloudy");
    let weekend_night = matches!(weekday, 5 | 6) && (19..=23).contains(&hour);

    if (0..=5).contains(&hour) {
        "late_night"
    } else if rainy {
        "rainy_cozy"
    } else if (6..=11).contains(&hour) && (bright || temp_c.is_some_and(|t| t >= 20.0)) {
        "sunny_morning"
    } else if weekend_night {
        "energetic_night"
    } else if (12..=18).contains(&hour) {
        "focus_afternoon"
    } else {
        "late_night"
    }
}

fn match_genres_for_vibe(vibe: &str, library_genres: &[Genre]) -> Vec<String> {
    let keywords: &[&str] = match vibe {
        "late_night" => &[
            "acoustic",
            "ambient",
            "jazz",
            "indie",
            "alternative",
            "shoegaze",
            "post-rock",
            "lo-fi",
            "lofi",
            "trip hop",
            "trip-hop",
            "soul",
            "blues",
            "mpb",
            "folk",
            "downtempo",
        ],
        "rainy_cozy" => &[
            "acoustic",
            "indie",
            "folk",
            "jazz",
            "blues",
            "mpb",
            "bossa",
            "ambient",
            "soul",
            "alternative",
            "soft",
            "chamber",
            "grunge",
            "post-rock",
        ],
        "sunny_morning" => &[
            "pop",
            "indie",
            "bossa",
            "mpb",
            "samba",
            "funk",
            "soul",
            "disco",
            "surf",
            "reggae",
            "folk",
            "classic rock",
            "soft rock",
        ],
        "energetic_night" => &[
            "rock",
            "metal",
            "punk",
            "electronic",
            "dance",
            "house",
            "hip hop",
            "hip-hop",
            "rap",
            "funk",
            "garage",
            "hard",
            "nu metal",
        ],
        _ => &[
            "rock",
            "alternative",
            "indie",
            "electronic",
            "jazz",
            "instrumental",
            "synth",
            "pop rock",
            "post-punk",
            "new wave",
            "ambient",
        ],
    };

    let mut scored: Vec<(usize, String)> = library_genres
        .iter()
        .filter_map(|g| {
            let name = g.name.trim();
            if name.is_empty() {
                return None;
            }
            let lower = name.to_lowercase();
            let hits = keywords.iter().filter(|kw| lower.contains(**kw)).count();
            if hits > 0 {
                let score = hits * 100 + g.song_count.min(99) as usize;
                Some((score, name.to_owned()))
            } else {
                None
            }
        })
        .collect();

    scored.sort_by(|a, b| b.0.cmp(&a.0).then_with(|| a.1.cmp(&b.1)));
    let mut top: Vec<String> = scored.into_iter().take(6).map(|(_, name)| name).collect();
    top.shuffle(&mut rand::thread_rng());
    top.truncate(3);
    top
}

#[derive(Debug, Deserialize)]
struct MixQuery {
    kind: Option<String>,
    mode: Option<String>,
    id: Option<String>,
    genre: Option<String>,
    from_year: Option<u32>,
    to_year: Option<u32>,
    hour: Option<u8>,
    weekday: Option<u8>,
    condition: Option<String>,
    temp_c: Option<f32>,
    size: Option<u32>,
    token: Option<String>,
}

async fn library_mix(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<MixQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }

    let size = query.size.unwrap_or(40).clamp(5, 100);
    let kind = query.kind.as_deref().unwrap_or("random").trim();

    let (title, subtitle, tracks) = match kind {
        "genre" => {
            let Some(genre) = query
                .genre
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
            else {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(serde_json::json!({ "error": "genre is required" })),
                )
                    .into_response();
            };
            let mode = query.mode.as_deref().map(str::trim).unwrap_or("tracks");
            let mut target_genres = vec![genre.to_owned()];
            for desc in state.genres.descendants_of(genre) {
                if !target_genres.iter().any(|g| g.eq_ignore_ascii_case(&desc)) {
                    target_genres.push(desc);
                }
            }
            if mode == "albums" {
                let fetched = join_all(target_genres.iter().take(12).map(|g| {
                    state.subsonic.get_album_list_filtered(
                        AlbumListKind::ByGenre,
                        16,
                        0,
                        None,
                        None,
                        Some(g),
                    )
                }))
                .await;
                let mut seen_albums = HashSet::new();
                let mut albums = Vec::new();
                for list in fetched.into_iter().flatten() {
                    for alb in list {
                        if seen_albums.insert(alb.id.clone()) {
                            albums.push(alb);
                        }
                    }
                }
                albums.shuffle(&mut rand::thread_rng());
                let details: Vec<AlbumDetail> = join_all(
                    albums
                        .iter()
                        .take(8)
                        .map(|a| state.subsonic.get_album(&a.id)),
                )
                .await
                .into_iter()
                .flatten()
                .collect();
                let mut tracks = collect_ordered_albums(details, 5, 70);
                if tracks.is_empty() {
                    tracks = dedup_and_shuffle(
                        state
                            .subsonic
                            .get_random_songs_filtered(size, Some(genre), None, None)
                            .await
                            .unwrap_or_default(),
                        size as usize,
                    );
                }
                (
                    format!("{genre} Mix"),
                    Some("Genre albums in track order".to_owned()),
                    tracks,
                )
            } else {
                let per_genre = (size / target_genres.len().clamp(1, 6) as u32).max(12);
                let fetched = join_all(target_genres.iter().take(12).map(|g| {
                    state
                        .subsonic
                        .get_random_songs_filtered(per_genre, Some(g), None, None)
                }))
                .await;
                let mut pool = Vec::new();
                for list in fetched.into_iter().flatten() {
                    pool.extend(list);
                }
                if pool.len() < 5 {
                    if let Ok(albums) = state
                        .subsonic
                        .get_album_list_filtered(
                            AlbumListKind::ByGenre,
                            8,
                            0,
                            None,
                            None,
                            Some(genre),
                        )
                        .await
                    {
                        let details = join_all(
                            albums
                                .iter()
                                .take(6)
                                .map(|a| state.subsonic.get_album(&a.id)),
                        )
                        .await;
                        for detail in details.into_iter().flatten() {
                            pool.extend(detail.tracks);
                        }
                    }
                }
                (
                    format!("{genre} Mix"),
                    Some("Genre mix".to_owned()),
                    dedup_and_shuffle(pool, size as usize),
                )
            }
        }
        "artist" => {
            let Some(id) = query.id.as_deref().map(str::trim).filter(|s| !s.is_empty()) else {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(serde_json::json!({ "error": "id is required" })),
                )
                    .into_response();
            };
            let detail = match state.subsonic.get_artist(id).await {
                Ok(d) => d,
                Err(err) => return map_subsonic_error(err),
            };
            let mut albums = detail.albums.clone();
            albums.shuffle(&mut rand::thread_rng());
            let details: Vec<AlbumDetail> = join_all(
                albums
                    .iter()
                    .take(8)
                    .map(|a| state.subsonic.get_album(&a.id)),
            )
            .await
            .into_iter()
            .flatten()
            .collect();
            let mut tracks = collect_ordered_albums(details, 8, 90);
            if tracks.is_empty() {
                tracks = state
                    .subsonic
                    .get_top_songs(&detail.artist.name, size)
                    .await
                    .unwrap_or_default();
            }
            (
                format!("{} Mix", detail.artist.name),
                Some("Artist albums in track order".to_owned()),
                tracks,
            )
        }
        "albums" => {
            let albums = match state
                .subsonic
                .get_album_list(AlbumListKind::Random, 8, 0)
                .await
            {
                Ok(list) => list,
                Err(err) => return map_subsonic_error(err),
            };
            let details: Vec<AlbumDetail> =
                join_all(albums.iter().map(|a| state.subsonic.get_album(&a.id)))
                    .await
                    .into_iter()
                    .flatten()
                    .collect();
            (
                "Album Mix".to_owned(),
                Some("Full albums in track order".to_owned()),
                collect_ordered_albums(details, 5, 70),
            )
        }
        "decade" => {
            let Some(from_year) = query
                .from_year
                .or_else(|| query.to_year.map(|y| y.saturating_sub(9)))
            else {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(serde_json::json!({ "error": "from_year or to_year is required" })),
                )
                    .into_response();
            };
            let to_year = query.to_year.unwrap_or(from_year.saturating_add(9));
            let mut pool = state
                .subsonic
                .get_random_songs_filtered(size, None, Some(from_year), Some(to_year))
                .await
                .unwrap_or_default();
            if pool.len() < 5 {
                if let Ok(albums) = state
                    .subsonic
                    .get_album_list_filtered(
                        AlbumListKind::ByYear,
                        8,
                        0,
                        Some(from_year),
                        Some(to_year),
                        None,
                    )
                    .await
                {
                    let details = join_all(
                        albums
                            .iter()
                            .take(6)
                            .map(|a| state.subsonic.get_album(&a.id)),
                    )
                    .await;
                    for detail in details.into_iter().flatten() {
                        pool.extend(detail.tracks);
                    }
                }
            }
            (
                format!("{from_year}–{to_year} Mix"),
                Some("Era mix".to_owned()),
                dedup_and_shuffle(pool, size as usize),
            )
        }
        "moment" => {
            let hour = query.hour.unwrap_or(12).min(23);
            let weekday = query.weekday.unwrap_or(1).min(6);
            let vibe =
                classify_moment_vibe(hour, weekday, query.condition.as_deref(), query.temp_c);
            let all_genres = state.subsonic.get_genres().await.unwrap_or_default();
            let matched = match_genres_for_vibe(vibe, &all_genres);
            let mut pool = Vec::new();
            if !matched.is_empty() {
                let per_genre = (size / matched.len() as u32).max(10);
                let batches = join_all(matched.iter().map(|g| {
                    state
                        .subsonic
                        .get_random_songs_filtered(per_genre, Some(g), None, None)
                }))
                .await;
                for batch in batches.into_iter().flatten() {
                    pool.extend(batch);
                }
            }
            if pool.len() < 12 {
                if let Ok(extra) = state.subsonic.get_random_songs(size).await {
                    pool.extend(extra);
                }
            }
            let subtitle = if matched.is_empty() {
                Some("Curated for the moment".to_owned())
            } else {
                Some(matched.join(" · "))
            };
            (
                "Moment Mix".to_owned(),
                subtitle,
                dedup_and_shuffle(pool, size as usize),
            )
        }
        _ => {
            let tracks = match state.subsonic.get_random_songs(size).await {
                Ok(list) => list,
                Err(err) => return map_subsonic_error(err),
            };
            (
                "Discovery Mix".to_owned(),
                Some("Random tracks from your library".to_owned()),
                dedup_and_shuffle(tracks, size as usize),
            )
        }
    };

    Json(MixPlaylist {
        title,
        subtitle,
        tracks,
    })
    .into_response()
}

#[derive(Debug, Deserialize)]
struct AlbumsQuery {
    kind: Option<String>,
    size: Option<u32>,
    offset: Option<u32>,
    from_year: Option<u32>,
    to_year: Option<u32>,
    genre: Option<String>,
    include_subgenres: Option<bool>,
    token: Option<String>,
}

#[derive(Debug, Deserialize)]
struct WeatherSearchQuery {
    q: Option<String>,
    lang: Option<String>,
    token: Option<String>,
}

async fn weather_search(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<WeatherSearchQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let q = query.q.as_deref().unwrap_or("").trim();
    if q.len() < 2 {
        return Json(Vec::<WeatherLocation>::new()).into_response();
    }
    let lang = query.lang.as_deref().unwrap_or("en");
    match state.weather.search_cities(q, lang).await {
        Ok(list) => Json(list).into_response(),
        Err(err) => {
            warn!(error = %err, "weather city search failed");
            (
                StatusCode::BAD_GATEWAY,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response()
        }
    }
}

async fn weather_get_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(WeatherConfigResponse {
        location: state.weather.get_saved_location(&state.store),
    })
    .into_response()
}

async fn weather_save_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(loc): Json<WeatherLocation>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.weather.save_location(&state.store, &loc) {
        Ok(()) => Json(WeatherConfigResponse {
            location: state.weather.get_saved_location(&state.store),
        })
        .into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn weather_clear_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.weather.clear_location(&state.store) {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

#[derive(Debug, Deserialize)]
struct WeatherCurrentQuery {
    lat: Option<f64>,
    lon: Option<f64>,
    token: Option<String>,
}

async fn weather_current(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<WeatherCurrentQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }

    let (location, coords) = match (query.lat, query.lon) {
        (Some(lat), Some(lon)) => (None, Some((lat, lon))),
        _ => match state.weather.get_saved_location(&state.store) {
            Some(loc) => {
                let c = (loc.latitude, loc.longitude);
                (Some(loc), Some(c))
            }
            None => (None, None),
        },
    };

    let Some((lat, lon)) = coords else {
        return Json(WeatherCurrentResponse {
            configured: false,
            location: None,
            current: None,
        })
        .into_response();
    };

    match state.weather.current_for(lat, lon).await {
        Ok(current) => Json(WeatherCurrentResponse {
            configured: true,
            location,
            current: Some(current),
        })
        .into_response(),
        Err(err) => {
            warn!(error = %err, "weather forecast fetch failed");
            (
                StatusCode::BAD_GATEWAY,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response()
        }
    }
}

async fn library_albums(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<AlbumsQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }

    let (kind, from_year, to_year, genre) = match query.kind.as_deref() {
        Some("recent") => (AlbumListKind::Recent, None, None, None),
        Some("frequent") => (AlbumListKind::Frequent, None, None, None),
        Some("random") => (AlbumListKind::Random, None, None, None),
        Some("starred") => (AlbumListKind::Starred, None, None, None),
        Some("alphabetical_name") | Some("alphabeticalByName") => {
            (AlbumListKind::AlphabeticalByName, None, None, None)
        }
        Some("alphabetical_artist") | Some("alphabeticalByArtist") => {
            (AlbumListKind::AlphabeticalByArtist, None, None, None)
        }
        Some("by_year_desc") => (AlbumListKind::ByYear, Some(2099), Some(1900), None),
        Some("by_year_asc") => (AlbumListKind::ByYear, Some(1900), Some(2099), None),
        Some("by_year") => (
            AlbumListKind::ByYear,
            query.from_year.or(Some(2099)),
            query.to_year.or(Some(1900)),
            None,
        ),
        Some("by_genre") => (AlbumListKind::ByGenre, None, None, query.genre.as_deref()),
        _ => (AlbumListKind::Newest, None, None, None),
    };
    let size = query.size.unwrap_or(60).clamp(1, 500);
    let offset = query.offset.unwrap_or(0);

    if kind == AlbumListKind::ByGenre {
        if let Some(root_genre) = genre.map(str::trim).filter(|s| !s.is_empty()) {
            let include_sub = query.include_subgenres.unwrap_or(true);
            let mut target_genres = vec![root_genre.to_owned()];
            if include_sub {
                for desc in state.genres.descendants_of(root_genre) {
                    if !target_genres.iter().any(|g| g.eq_ignore_ascii_case(&desc)) {
                        target_genres.push(desc);
                    }
                }
            }
            if target_genres.len() > 1 {
                let fetched = join_all(target_genres.iter().map(|g| {
                    state.subsonic.get_album_list_filtered(
                        AlbumListKind::ByGenre,
                        size,
                        0,
                        None,
                        None,
                        Some(g),
                    )
                }))
                .await;
                let mut seen = HashSet::new();
                let mut albums = Vec::new();
                let mut first_err = None;
                for res in fetched {
                    match res {
                        Ok(list) => {
                            for alb in list {
                                if seen.insert(alb.id.clone()) {
                                    albums.push(alb);
                                }
                            }
                        }
                        Err(err) if first_err.is_none() => first_err = Some(err),
                        Err(_) => {}
                    }
                }
                if albums.is_empty() {
                    if let Some(err) = first_err {
                        return map_subsonic_error(err);
                    }
                }
                albums.sort_by(|a, b| {
                    b.year
                        .unwrap_or(0)
                        .cmp(&a.year.unwrap_or(0))
                        .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
                });
                let start = (offset as usize).min(albums.len());
                let mut sliced: Vec<Album> =
                    albums.into_iter().skip(start).take(size as usize).collect();
                enrich_album_slices_audio_format(&state, &mut [&mut sliced], 24).await;
                return Json(sliced).into_response();
            }
        }
    }

    match state
        .subsonic
        .get_album_list_filtered(kind, size, offset, from_year, to_year, genre)
        .await
    {
        Ok(mut albums) => {
            enrich_album_slices_audio_format(&state, &mut [&mut albums], 24).await;
            Json(albums).into_response()
        }
        Err(err) => map_subsonic_error(err),
    }
}

async fn enrich_album_slices_audio_format(
    state: &AppState,
    slices: &mut [&mut [Album]],
    max_fetch: usize,
) {
    let mut ids = Vec::new();
    let mut seen = HashSet::new();
    for slice in slices.iter() {
        for alb in slice.iter() {
            if seen.insert(alb.id.clone()) {
                ids.push(alb.id.clone());
            }
        }
    }
    if ids.is_empty() {
        return;
    }

    let mut formats = state.store.get_album_formats(&ids);
    let missing: Vec<String> = ids
        .into_iter()
        .filter(|id| !formats.contains_key(id))
        .take(max_fetch)
        .collect();

    if !missing.is_empty() {
        let fetched = join_all(missing.into_iter().map(|id| {
            let sub = state.subsonic.clone();
            async move { (id.clone(), sub.get_album(&id).await.ok()) }
        }))
        .await;
        let now = now_ms();
        for (id, detail_opt) in fetched {
            if let Some(detail) = detail_opt {
                if let Some(label) = format_album_audio_label(&detail.tracks) {
                    state.store.save_album_format(&id, &label, now);
                    formats.insert(id, label);
                }
            }
        }
    }

    for slice in slices.iter_mut() {
        for alb in slice.iter_mut() {
            if let Some(fmt) = formats.get(&alb.id) {
                alb.audio_format = Some(fmt.clone());
            }
        }
    }
}

async fn library_genres(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_genres().await {
        Ok(genres) => Json(genres).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_genres_tree(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.genres.get_tree(&state.subsonic).await {
        Ok(tree) => Json(tree).into_response(),
        Err(err) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_genres_set_parent(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<SetGenreParentRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.genres.set_genre_parent(&state.subsonic, req).await {
        Ok((tree, result)) => Json(serde_json::json!({
            "tree": tree,
            "result": result,
        }))
        .into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_genres_rename(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<RenameGenreRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .genres
        .rename_or_merge_genre(&state.subsonic, req)
        .await
    {
        Ok((tree, result)) => Json(serde_json::json!({
            "tree": tree,
            "result": result,
        }))
        .into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_genres_remove(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<RemoveGenreRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.genres.remove_genre(&state.subsonic, req).await {
        Ok((tree, result)) => Json(serde_json::json!({
            "tree": tree,
            "result": result,
        }))
        .into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_genres_sync(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.genres.sync_hierarchy_to_files(&state.subsonic).await {
        Ok((tree, result)) => Json(serde_json::json!({
            "tree": tree,
            "result": result,
        }))
        .into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_album_set_genres(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<EditGenresRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .genres
        .edit_album_genres(&state.subsonic, &id, req)
        .await
    {
        Ok(result) => Json(result).into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_track_set_genres(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<EditGenresRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .genres
        .edit_track_genres(&state.subsonic, &id, req)
        .await
    {
        Ok(result) => Json(result).into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_artist_set_genres(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<EditGenresRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .genres
        .edit_artist_genres(&state.subsonic, &id, req)
        .await
    {
        Ok(result) => Json(result).into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err })),
        )
            .into_response(),
    }
}

async fn library_album_detail(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_album(&id).await {
        Ok(mut detail) => {
            if let Some(label) = format_album_audio_label(&detail.tracks) {
                state.store.save_album_format(&id, &label, now_ms());
                detail.album.audio_format = Some(label);
            }
            Json(detail).into_response()
        }
        Err(err) => map_subsonic_error(err),
    }
}

#[derive(Debug, Deserialize, Default)]
struct AlbumNotesQuery {
    lang: Option<String>,
    token: Option<String>,
}

async fn library_album_notes(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(query): Query<AlbumNotesQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let detail = match state.subsonic.get_album(&id).await {
        Ok(d) => d,
        Err(err) => return map_subsonic_error(err),
    };
    let lang = query.lang.as_deref().unwrap_or("pt");
    let notes = fetch_album_liner_notes(&state.store, &state.subsonic, &detail, lang).await;
    Json(notes).into_response()
}

async fn library_artists(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_artists().await {
        Ok(artists) => Json(artists).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_artist_detail(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let (detail_res, info_res) = tokio::join!(
        state.subsonic.get_artist(&id),
        state.subsonic.get_artist_info2(&id),
    );
    let mut detail = match detail_res {
        Ok(d) => d,
        Err(err) => return map_subsonic_error(err),
    };

    if let Ok(info) = info_res {
        detail.biography = info.biography;
        detail.musicbrainz_id = info.musicbrainz_id;
        detail.similar_artists = info.similar_artists;
    }

    let mut top_tracks = state
        .subsonic
        .get_top_songs(&detail.artist.name, 10)
        .await
        .unwrap_or_default();

    // Sort discography newest-first by default.
    detail.albums.sort_by(|a, b| {
        b.year
            .unwrap_or(0)
            .cmp(&a.year.unwrap_or(0))
            .then_with(|| a.name.cmp(&b.name))
    });

    // Enrich album audio formats (FLAC, FLAC 24-bit, MP3...) and synthesize top tracks if Navidrome has none.
    let ids: Vec<String> = detail.albums.iter().map(|a| a.id.clone()).collect();
    let mut formats = state.store.get_album_formats(&ids);
    let need_tracks = top_tracks.is_empty() && !detail.albums.is_empty();
    let uncached: Vec<String> = if need_tracks {
        ids.iter().take(12).cloned().collect()
    } else {
        ids.iter()
            .filter(|aid| !formats.contains_key(*aid))
            .take(16)
            .cloned()
            .collect()
    };

    let mut pool = Vec::new();
    if !uncached.is_empty() {
        let fetched = join_all(uncached.into_iter().map(|aid| {
            let sub = state.subsonic.clone();
            async move { (aid.clone(), sub.get_album(&aid).await.ok()) }
        }))
        .await;
        let now = now_ms();
        for (aid, alb_detail_opt) in fetched {
            if let Some(alb_detail) = alb_detail_opt {
                if let Some(label) = format_album_audio_label(&alb_detail.tracks) {
                    state.store.save_album_format(&aid, &label, now);
                    formats.insert(aid, label);
                }
                if need_tracks {
                    pool.extend(alb_detail.tracks);
                }
            }
        }
    }

    for alb in &mut detail.albums {
        if let Some(fmt) = formats.get(&alb.id) {
            alb.audio_format = Some(fmt.clone());
        }
    }

    if need_tracks && !pool.is_empty() {
        let local_counts = state.store.top_track_counts_for_artist(&detail.artist.name);
        pool.sort_by(|a, b| {
            let pa = local_counts.get(&a.id).copied().unwrap_or(0);
            let pb = local_counts.get(&b.id).copied().unwrap_or(0);
            pb.cmp(&pa)
                .then_with(|| b.starred.cmp(&a.starred))
                .then_with(|| {
                    a.track_number
                        .unwrap_or(99)
                        .cmp(&b.track_number.unwrap_or(99))
                })
        });
        pool.truncate(10);
        top_tracks = pool;
    }

    detail.top_tracks = top_tracks;
    Json(detail).into_response()
}

#[derive(Debug, Deserialize, Default)]
struct DiscographyQuery {
    lang: Option<String>,
    token: Option<String>,
}

async fn library_artist_discography(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(query): Query<DiscographyQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let (detail_res, info_res) = tokio::join!(
        state.subsonic.get_artist(&id),
        state.subsonic.get_artist_info2(&id),
    );
    let detail = match detail_res {
        Ok(d) => d,
        Err(err) => return map_subsonic_error(err),
    };
    let info = info_res.unwrap_or_default();
    let needs_bio = info
        .biography
        .as_deref()
        .is_none_or(|b| b.trim().len() < 40);
    let lang = query.lang.as_deref().unwrap_or("pt");

    let check = fetch_artist_discography(
        &state.store,
        &detail.artist.id,
        &detail.artist.name,
        info.musicbrainz_id.as_deref(),
        &detail.albums,
        needs_bio,
        lang,
    )
    .await;
    Json(check).into_response()
}

async fn library_playlists(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_playlists().await {
        Ok(playlists) => Json(playlists).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_playlist_detail(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_playlist(&id).await {
        Ok(detail) => Json(detail).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_starred(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.get_starred().await {
        Ok(starred) => Json(starred).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_star(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.star(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_unstar(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.subsonic.unstar(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

#[derive(Debug, Deserialize)]
struct SearchQuery {
    q: Option<String>,
    token: Option<String>,
}

async fn library_search(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<SearchQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let q = query.q.unwrap_or_default();
    if q.trim().is_empty() {
        return Json(sarau_core::SearchResults::default()).into_response();
    }
    match state.subsonic.search(q.trim()).await {
        Ok(results) => Json(results).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn library_discover(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<SearchQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let q = query.q.unwrap_or_default();
    let trimmed = q.trim();
    if trimmed.chars().count() < 2 {
        return Json(Vec::<sarau_core::ExternalAlbum>::new()).into_response();
    }
    let list = search_external_albums(trimmed, 16).await;
    Json(list).into_response()
}

async fn downloads_list(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.slskd.state()).into_response()
}

async fn downloads_create(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<DownloadRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.slskd.enqueue(req) {
        Ok(job) => (StatusCode::ACCEPTED, Json(job)).into_response(),
        Err(msg) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": msg })),
        )
            .into_response(),
    }
}

async fn downloads_next_source(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.slskd.skip_source(&id) {
        Ok(job) => Json(job).into_response(),
        Err(msg) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": msg })),
        )
            .into_response(),
    }
}

async fn downloads_cancel(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.slskd.cancel(&id) {
        Ok(job) => Json(job).into_response(),
        Err(msg) => (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": msg })),
        )
            .into_response(),
    }
}

async fn downloads_retry(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.slskd.retry(&id) {
        Ok(job) => (StatusCode::ACCEPTED, Json(job)).into_response(),
        Err(msg) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": msg })),
        )
            .into_response(),
    }
}

async fn downloads_clear_finished(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let removed = state.slskd.clear_finished();
    Json(serde_json::json!({ "removed": removed })).into_response()
}

#[derive(Debug, Deserialize)]
struct LyricsQuery {
    artist: Option<String>,
    title: Option<String>,
    token: Option<String>,
}

#[derive(Debug, Deserialize)]
struct LyricsSearchQuery {
    q: Option<String>,
    limit: Option<usize>,
    token: Option<String>,
}

async fn library_lyrics_search(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<LyricsSearchQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let q = query.q.unwrap_or_default();
    let trimmed = q.trim();
    let limit = query.limit.unwrap_or(15).clamp(1, 50);
    let indexed_count = state.store.count_lyrics_cache();
    let hits = if trimmed.chars().count() < 2 {
        Vec::new()
    } else {
        state.store.search_lyrics_cache(trimmed, limit)
    };
    Json(LyricsSearchResponse {
        query: trimmed.to_owned(),
        indexed_count,
        hits,
    })
    .into_response()
}

async fn library_lyrics_index(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let _started = state
        .lyrics_indexer
        .start_indexing(state.subsonic.clone(), state.store.clone());
    Json(state.lyrics_indexer.status(&state.store)).into_response()
}

async fn library_lyrics_index_status(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.lyrics_indexer.status(&state.store)).into_response()
}

async fn library_lyrics(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(query): Query<LyricsQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    match state
        .subsonic
        .get_lyrics(&id, query.artist.as_deref(), query.title.as_deref())
        .await
    {
        Ok(Some(lyrics)) => {
            let state_clone = state.clone();
            let track_id = id.clone();
            let lyrics_clone = lyrics.clone();
            tokio::spawn(async move {
                let snap = state_clone.coordinator.snapshot();
                let track = match snap.queue.into_iter().find(|t| t.id == track_id) {
                    Some(t) => Some(t),
                    None => state_clone.subsonic.get_song(&track_id).await.ok(),
                };
                if let Some(t) = track {
                    state_clone
                        .store
                        .upsert_lyrics_cache(&t, &lyrics_clone, now_ms());
                }
            });
            Json(lyrics).into_response()
        }
        Ok(None) => Json(Lyrics::default()).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

#[derive(Debug, Deserialize)]
struct StreamQuery {
    token: Option<String>,
    format: Option<String>,
    max_bit_rate: Option<u32>,
}

#[derive(Debug, Deserialize)]
struct ScrobbleBody {
    #[serde(default = "default_true")]
    submission: bool,
}

fn default_true() -> bool {
    true
}

async fn library_scrobble(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
    body: Option<Json<ScrobbleBody>>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let submission = body.map(|b| b.submission).unwrap_or(true);
    let snap = state.coordinator.snapshot();
    let track_opt = snap.queue.iter().find(|t| t.id == id).cloned();
    let resolved_track = match track_opt {
        Some(t) => Some(t),
        None => state.subsonic.get_song(&id).await.ok(),
    };

    if let Some(track) = resolved_track {
        if submission {
            let active_dev = snap
                .active_device_id
                .as_deref()
                .and_then(|aid| snap.devices.iter().find(|d| d.id == aid));
            let now = now_ms();
            let listened_ms = if track.duration_ms > 0 {
                track.duration_ms
            } else {
                snap.position_ms
            };
            if let Err(err) = state
                .store
                .record_play(&track, listened_ms, active_dev, now)
            {
                warn!(error = %err, "failed to record play history on scrobble");
            }
            state.listenbrainz.spawn_single(track, now / 1000);
        } else {
            state.listenbrainz.spawn_playing_now(track);
        }
    }

    match state.subsonic.scrobble(&id, submission).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn maybe_refill_radio(state: &AppState) {
    let Some((seed, existing_ids)) = state.coordinator.radio_seed_if_low() else {
        return;
    };
    let existing: HashSet<String> = existing_ids.into_iter().collect();

    let mut candidates = state
        .subsonic
        .get_similar_songs2(&seed.id, 20)
        .await
        .unwrap_or_default();
    if candidates.len() < 5 {
        if let Some(genre) = seed.genre.as_deref().filter(|g| !g.trim().is_empty()) {
            let extra = state
                .subsonic
                .get_random_songs_filtered(20, Some(genre), None, None)
                .await
                .unwrap_or_default();
            candidates.extend(extra);
        }
    }
    if candidates.len() < 5 {
        if let Ok(extra) = state.subsonic.get_random_songs(20).await {
            candidates.extend(extra);
        }
    }

    let mut seen = existing;
    let mut additions = Vec::new();
    for track in candidates {
        if seen.insert(track.id.clone()) {
            additions.push(track);
            if additions.len() >= 15 {
                break;
            }
        }
    }

    if !additions.is_empty() {
        let count = additions.len();
        if state
            .coordinator
            .apply_command(ClientCommand::AddToQueue { tracks: additions })
            .is_ok()
        {
            info!(seed = %seed.title, added = count, "infinite radio appended tracks");
        }
    }
}

#[derive(Debug, Deserialize, Default)]
struct StatsQuery {
    range: Option<String>,
    month: Option<String>,
    tz_offset_min: Option<i32>,
    token: Option<String>,
}

async fn stats_months(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<StatsQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let tz = query.tz_offset_min.unwrap_or(0).clamp(-840, 840);
    let months = state.store.available_stat_months(tz, now_ms());
    Json(serde_json::json!({ "months": months })).into_response()
}

async fn stats_get(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<StatsQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let tz = query.tz_offset_min.unwrap_or(0).clamp(-840, 840);
    let now = now_ms();
    let res = if let Some(month_str) = query.month.as_deref().filter(|m| !m.trim().is_empty()) {
        match parse_month(month_str, tz) {
            Some((label, since, until)) => {
                state
                    .store
                    .query_stats(&label, Some(since), Some(until), tz)
            }
            None => {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(serde_json::json!({ "error": "invalid month format, expected YYYY-MM" })),
                )
                    .into_response();
            }
        }
    } else {
        let (label, since_ms) = parse_range(query.range.as_deref(), now, tz);
        state.store.query_stats(label, since_ms, None, tz)
    };
    match res {
        Ok(stats) => Json(stats).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn listenbrainz_get_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.listenbrainz.status()).into_response()
}

async fn listenbrainz_save_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<ListenBrainzSaveRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.listenbrainz.save_config(req).await {
        Ok(status) => Json(status).into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn listenbrainz_clear_config(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.listenbrainz.clear_config() {
        Ok(()) => Json(state.listenbrainz.status()).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn party_status(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.party.status()).into_response()
}

async fn party_start(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.party.start()).into_response()
}

async fn party_stop(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.party.stop()).into_response()
}

#[derive(Debug, Deserialize)]
struct QrQuery {
    url: String,
    format: Option<String>,
    token: Option<String>,
}

async fn party_qr(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<QrQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    if query.format.as_deref() == Some("svg") {
        match qr_svg(&query.url) {
            Ok(svg) => ([(CONTENT_TYPE, "image/svg+xml; charset=utf-8")], svg).into_response(),
            Err(err) => (
                StatusCode::BAD_REQUEST,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response(),
        }
    } else {
        match qr_matrix(&query.url) {
            Ok(matrix) => Json(matrix).into_response(),
            Err(err) => (
                StatusCode::BAD_REQUEST,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response(),
        }
    }
}

fn verify_party_code(state: &AppState, code: &str) -> Result<(), Response> {
    if state.party.is_valid_code(code) {
        Ok(())
    } else {
        Err((
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": "party session not active" })),
        )
            .into_response())
    }
}

async fn party_guest_page(State(state): State<AppState>, Path(code): Path<String>) -> Response {
    if !state.party.is_valid_code(&code) {
        return (
            StatusCode::NOT_FOUND,
            [(CONTENT_TYPE, "text/html; charset=utf-8")],
            "<!doctype html><html><body style='background:#0b0b0e;color:#f4f4f6;font-family:sans-serif;text-align:center;padding:60px 20px'><h2>Festa encerrada</h2><p style='color:#9898a6'>Peça ao anfitrião para iniciar um novo Modo Festa no Sarau.</p></body></html>",
        )
            .into_response();
    }
    (
        [(CONTENT_TYPE, "text/html; charset=utf-8")],
        render_guest_html(&code.to_ascii_uppercase()),
    )
        .into_response()
}

async fn party_guest_state(State(state): State<AppState>, Path(code): Path<String>) -> Response {
    if let Err(resp) = verify_party_code(&state, &code) {
        return resp;
    }
    let snap = state.coordinator.snapshot();
    let current_track = snap.current_index.and_then(|i| snap.queue.get(i)).cloned();
    let upcoming: Vec<Track> = match snap.current_index {
        Some(idx) if idx + 1 < snap.queue.len() => {
            snap.queue.iter().skip(idx + 1).take(12).cloned().collect()
        }
        _ => Vec::new(),
    };
    let status = serde_json::to_value(snap.status)
        .ok()
        .and_then(|v| v.as_str().map(str::to_owned))
        .unwrap_or_else(|| "stopped".into());
    Json(serde_json::json!({
        "status": status,
        "current_track": current_track,
        "upcoming": upcoming,
    }))
    .into_response()
}

#[derive(Debug, Deserialize)]
struct PartySearchQuery {
    q: String,
}

async fn party_guest_search(
    State(state): State<AppState>,
    Path(code): Path<String>,
    Query(query): Query<PartySearchQuery>,
) -> Response {
    if let Err(resp) = verify_party_code(&state, &code) {
        return resp;
    }
    let q = query.q.trim();
    if q.len() < 2 {
        return Json(serde_json::json!({ "tracks": [], "albums": [] })).into_response();
    }
    match state.subsonic.search(q).await {
        Ok(res) => Json(serde_json::json!({
            "tracks": res.tracks,
            "albums": res.albums,
        }))
        .into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

async fn party_guest_album(
    State(state): State<AppState>,
    Path((code, album_id)): Path<(String, String)>,
) -> Response {
    if let Err(resp) = verify_party_code(&state, &code) {
        return resp;
    }
    match state.subsonic.get_album(&album_id).await {
        Ok(detail) => Json(detail).into_response(),
        Err(err) => map_subsonic_error(err),
    }
}

#[derive(Debug, Deserialize)]
struct PartyQueueRequest {
    track_id: String,
    #[serde(default)]
    guest_name: String,
}

async fn party_guest_queue(
    State(state): State<AppState>,
    Path(code): Path<String>,
    headers: HeaderMap,
    Json(req): Json<PartyQueueRequest>,
) -> Response {
    if let Err(resp) = verify_party_code(&state, &code) {
        return resp;
    }
    let rate_key = headers
        .get("x-forwarded-for")
        .and_then(|v| v.to_str().ok())
        .map(|s| s.split(',').next().unwrap_or(s).trim().to_owned())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| {
            if req.guest_name.trim().is_empty() {
                "anon".into()
            } else {
                req.guest_name.trim().to_lowercase()
            }
        });

    if !state.party.check_rate_limit(&rate_key, now_ms()) {
        return (
            StatusCode::TOO_MANY_REQUESTS,
            Json(serde_json::json!({ "error": "rate limit exceeded" })),
        )
            .into_response();
    }

    let track = match state.subsonic.get_song(&req.track_id).await {
        Ok(t) => t,
        Err(err) => return map_subsonic_error(err),
    };

    if let Err(err) = state.coordinator.apply_command(ClientCommand::AddToQueue {
        tracks: vec![track.clone()],
    }) {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response();
    }

    state.party.record_addition(&req.guest_name, &track);
    Json(serde_json::json!({ "ok": true, "track": track })).into_response()
}

async fn party_guest_cover(
    State(state): State<AppState>,
    Path((code, cover_id)): Path<(String, String)>,
    Query(query): Query<CoverQuery>,
) -> Response {
    if let Err(resp) = verify_party_code(&state, &code) {
        return resp;
    }
    let size = query.size.map(|s| s.clamp(64, 600));
    let upstream = match state.subsonic.cover_art_request(&cover_id, size).await {
        Ok(resp) => resp,
        Err(err) => return map_subsonic_error(err),
    };
    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut resp_headers = HeaderMap::new();
    if let Some(ct) = upstream.headers().get(CONTENT_TYPE) {
        resp_headers.insert(CONTENT_TYPE, ct.clone());
    }
    if let Some(cl) = upstream.headers().get(CONTENT_LENGTH) {
        resp_headers.insert(CONTENT_LENGTH, cl.clone());
    }
    if status.is_success() {
        resp_headers.insert(
            CACHE_CONTROL,
            HeaderValue::from_static("public, max-age=86400"),
        );
    }
    let body = Body::from_stream(upstream.bytes_stream());
    (status, resp_headers, body).into_response()
}

async fn media_stream(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(track_id): Path<String>,
    Query(query): Query<StreamQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let range = headers.get(RANGE).and_then(|v| v.to_str().ok());
    let upstream = match state
        .subsonic
        .stream_request(
            &track_id,
            range,
            query.format.as_deref(),
            query.max_bit_rate,
            None,
        )
        .await
    {
        Ok(resp) => resp,
        Err(err) => return map_subsonic_error(err),
    };

    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut resp_headers = HeaderMap::new();
    for header_name in [CONTENT_TYPE, CONTENT_LENGTH, CONTENT_RANGE, ACCEPT_RANGES] {
        if let Some(val) = upstream.headers().get(&header_name) {
            resp_headers.insert(header_name, val.clone());
        }
    }
    resp_headers
        .entry(ACCEPT_RANGES)
        .or_insert_with(|| HeaderValue::from_static("bytes"));

    let byte_stream = upstream.bytes_stream();
    let body = Body::from_stream(byte_stream);

    (status, resp_headers, body).into_response()
}

#[derive(Debug, Deserialize)]
struct CoverQuery {
    size: Option<u32>,
    token: Option<String>,
}

async fn media_cover(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(cover_id): Path<String>,
    Query(query): Query<CoverQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, query.token.as_deref()) {
        return resp;
    }
    let size = query.size.map(|s| s.clamp(64, 1200));
    let upstream = match state.subsonic.cover_art_request(&cover_id, size).await {
        Ok(resp) => resp,
        Err(err) => return map_subsonic_error(err),
    };

    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut resp_headers = HeaderMap::new();
    if let Some(ct) = upstream.headers().get(CONTENT_TYPE) {
        resp_headers.insert(CONTENT_TYPE, ct.clone());
    }
    if let Some(cl) = upstream.headers().get(CONTENT_LENGTH) {
        resp_headers.insert(CONTENT_LENGTH, cl.clone());
    }
    if status.is_success() {
        resp_headers.insert(
            CACHE_CONTROL,
            HeaderValue::from_static("public, max-age=86400"),
        );
    }

    let body = Body::from_stream(upstream.bytes_stream());
    (status, resp_headers, body).into_response()
}

#[derive(Serialize)]
struct AlexaHealthResponse {
    alexa_enabled: bool,
    device_name: String,
    public_url: Option<String>,
}

async fn alexa_health(State(state): State<AppState>) -> Json<AlexaHealthResponse> {
    Json(AlexaHealthResponse {
        alexa_enabled: state.alexa.enabled,
        device_name: state.alexa.device_name.clone(),
        public_url: state.alexa.public_url.clone(),
    })
}

async fn alexa_skill(
    State(state): State<AppState>,
    Json(payload): Json<serde_json::Value>,
) -> Response {
    if !state.alexa.enabled {
        return (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(serde_json::json!({ "error": "alexa adapter disabled" })),
        )
            .into_response();
    }
    let reply = state
        .alexa
        .handle_skill_request(&state.coordinator, &payload);
    Json(reply).into_response()
}

#[derive(Debug, Deserialize)]
struct SignedStreamQuery {
    #[serde(default)]
    offset: u64,
    exp: u64,
    sig: String,
}

#[derive(Debug, Deserialize)]
struct SignedQuery {
    exp: u64,
    sig: String,
}

async fn alexa_stream(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(track_id): Path<String>,
    Query(query): Query<SignedStreamQuery>,
) -> Response {
    if !state.alexa.enabled {
        return StatusCode::NOT_FOUND.into_response();
    }
    if !state
        .alexa
        .verify_stream(&track_id, query.offset, query.exp, &query.sig)
    {
        warn!(%track_id, offset = query.offset, "alexa stream rejected: invalid or expired signature");
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "error": "invalid or expired signature" })),
        )
            .into_response();
    }

    info!(%track_id, offset_secs = query.offset, "serving alexa transcoded MP3 stream");
    let range = headers.get(RANGE).and_then(|v| v.to_str().ok());
    let upstream = match state
        .subsonic
        .stream_request(
            &track_id,
            range,
            Some("mp3"),
            Some(192),
            (query.offset > 0).then_some(query.offset),
        )
        .await
    {
        Ok(resp) => resp,
        Err(err) => return map_subsonic_error(err),
    };

    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut resp_headers = HeaderMap::new();
    for header_name in [CONTENT_LENGTH, CONTENT_RANGE, ACCEPT_RANGES] {
        if let Some(val) = upstream.headers().get(&header_name) {
            resp_headers.insert(header_name, val.clone());
        }
    }
    resp_headers.insert(CONTENT_TYPE, HeaderValue::from_static("audio/mpeg"));
    resp_headers
        .entry(ACCEPT_RANGES)
        .or_insert_with(|| HeaderValue::from_static("bytes"));

    (
        status,
        resp_headers,
        Body::from_stream(upstream.bytes_stream()),
    )
        .into_response()
}

async fn alexa_live_stream(
    State(state): State<AppState>,
    Path(gen_raw): Path<String>,
    Query(query): Query<SignedQuery>,
) -> Response {
    if !state.alexa.enabled {
        return StatusCode::NOT_FOUND.into_response();
    }
    let clean_gen = gen_raw.strip_suffix(".mp3").unwrap_or(&gen_raw);
    let Ok(gen) = clean_gen.parse::<u64>() else {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": "invalid live stream generation" })),
        )
            .into_response();
    };
    if !state.alexa.verify_live(gen, query.exp, &query.sig) {
        warn!(
            gen,
            "alexa live stream rejected: invalid or expired signature"
        );
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "error": "invalid or expired signature" })),
        )
            .into_response();
    }

    match state.alexa.live_stream.open_stream(
        gen,
        state.subsonic.clone(),
        state.coordinator.clone(),
    ) {
        Ok(body) => {
            let mut resp_headers = HeaderMap::new();
            resp_headers.insert(CONTENT_TYPE, HeaderValue::from_static("audio/mpeg"));
            resp_headers.insert(
                CACHE_CONTROL,
                HeaderValue::from_static("no-cache, no-store"),
            );
            resp_headers.insert("x-accel-buffering", HeaderValue::from_static("no"));
            (StatusCode::OK, resp_headers, body).into_response()
        }
        Err(err) => {
            warn!(gen, error = %err, "failed to open Alexa live MP3 stream");
            (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response()
        }
    }
}

async fn alexa_cover(
    State(state): State<AppState>,
    Path(cover_id): Path<String>,
    Query(query): Query<SignedQuery>,
) -> Response {
    if !state.alexa.enabled {
        return StatusCode::NOT_FOUND.into_response();
    }
    if !state.alexa.verify_cover(&cover_id, query.exp, &query.sig) {
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "error": "invalid or expired signature" })),
        )
            .into_response();
    }

    let upstream = match state.subsonic.cover_art_request(&cover_id, Some(512)).await {
        Ok(resp) => resp,
        Err(err) => return map_subsonic_error(err),
    };

    let status =
        StatusCode::from_u16(upstream.status().as_u16()).unwrap_or(StatusCode::BAD_GATEWAY);
    let mut resp_headers = HeaderMap::new();
    if let Some(ct) = upstream.headers().get(CONTENT_TYPE) {
        resp_headers.insert(CONTENT_TYPE, ct.clone());
    }
    if status.is_success() {
        resp_headers.insert(
            CACHE_CONTROL,
            HeaderValue::from_static("public, max-age=86400"),
        );
    }
    (
        status,
        resp_headers,
        Body::from_stream(upstream.bytes_stream()),
    )
        .into_response()
}

async fn alexa_remote_status(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    Json(state.alexa.remote_status()).into_response()
}

async fn alexa_remote_connect(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(config): Json<crate::alexa_remote::AlexaRemoteConfig>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .alexa
        .connect_remote(&state.coordinator, &state.store, config)
        .await
    {
        Ok(echoes) => Json(serde_json::json!({
            "connected": true,
            "echoes": echoes,
        }))
        .into_response(),
        Err(err) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn alexa_remote_sync(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .alexa
        .sync_remote(&state.coordinator, &state.store)
        .await
    {
        Ok(echoes) => Json(serde_json::json!({ "echoes": echoes })).into_response(),
        Err(err) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn alexa_auth_start(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    body: Option<Json<crate::alexa_auth::StartAuthRequest>>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let req = body.map(|b| b.0).unwrap_or_default();
    let status = state.alexa.remote_status();
    let default_domain = status.domain.as_deref().unwrap_or("amazon.com");
    let default_locale = status.locale.as_deref().unwrap_or("en-US");
    match state
        .alexa_auth
        .start_session(req, default_domain, default_locale, &status.invocation)
    {
        Ok(resp) => Json(resp).into_response(),
        Err(err) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn alexa_auth_status(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(sid): Path<String>,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.alexa_auth.session_status(&sid) {
        Some(status) => Json(status).into_response(),
        None => (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": "session not found" })),
        )
            .into_response(),
    }
}

async fn alexa_auth_begin_proxy(
    State(state): State<AppState>,
    Path(sid): Path<String>,
) -> Response {
    state.alexa_auth.begin_proxy_redirect(&sid)
}

async fn alexa_auth_done(State(state): State<AppState>, Path(sid): Path<String>) -> Response {
    state.alexa_auth.render_done_page(&sid)
}

async fn alexa_auth_proxy_host_root(
    State(state): State<AppState>,
    Path(host): Path<String>,
    method: Method,
    uri: Uri,
    headers: HeaderMap,
    body: Body,
) -> Response {
    let pq = uri
        .query()
        .map(|q| format!("/?{q}"))
        .unwrap_or_else(|| "/".into());
    let bytes = to_bytes(body, 4 * 1024 * 1024).await.unwrap_or_default();
    state
        .alexa_auth
        .proxy_request(
            state.alexa.clone(),
            state.coordinator.clone(),
            state.store.clone(),
            method,
            Some(host),
            pq,
            headers,
            bytes.to_vec(),
        )
        .await
}

async fn alexa_auth_proxy_host(
    State(state): State<AppState>,
    Path((host, rest)): Path<(String, String)>,
    method: Method,
    uri: Uri,
    headers: HeaderMap,
    body: Body,
) -> Response {
    let pq = match uri.query() {
        Some(q) => format!("/{rest}?{q}"),
        None => format!("/{rest}"),
    };
    let bytes = to_bytes(body, 4 * 1024 * 1024).await.unwrap_or_default();
    state
        .alexa_auth
        .proxy_request(
            state.alexa.clone(),
            state.coordinator.clone(),
            state.store.clone(),
            method,
            Some(host),
            pq,
            headers,
            bytes.to_vec(),
        )
        .await
}

async fn alexa_auth_proxy_relative(
    State(state): State<AppState>,
    method: Method,
    uri: Uri,
    headers: HeaderMap,
    body: Body,
) -> Response {
    if !state.alexa_auth.has_valid_session_from_headers(&headers) {
        return StatusCode::NOT_FOUND.into_response();
    }
    let pq = uri
        .path_and_query()
        .map(|v| v.as_str().to_owned())
        .unwrap_or_else(|| uri.path().to_owned());
    let bytes = to_bytes(body, 4 * 1024 * 1024).await.unwrap_or_default();
    state
        .alexa_auth
        .proxy_request(
            state.alexa.clone(),
            state.coordinator.clone(),
            state.store.clone(),
            method,
            None,
            pq,
            headers,
            bytes.to_vec(),
        )
        .await
}

async fn alexa_remote_disconnect(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state
        .alexa
        .disconnect_remote(&state.coordinator, &state.store)
    {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_album(id: &str, artist_id: Option<&str>, artist: &str, cover: Option<&str>) -> Album {
        Album {
            id: id.to_owned(),
            name: format!("Album {id}"),
            artist: artist.to_owned(),
            artist_id: artist_id.map(str::to_owned),
            year: Some(2000),
            release_date: None,
            song_count: 10,
            duration_ms: 2_000_000,
            cover_art_id: cover.map(str::to_owned),
            genre: Some("Rock".to_owned()),
            genres: Vec::new(),
            audio_format: None,
            musicbrainz_id: None,
            starred: false,
        }
    }

    fn sample_track(id: &str) -> Track {
        Track {
            id: id.to_owned(),
            title: format!("Track {id}"),
            artist: "Artist".to_owned(),
            artist_id: None,
            album: "Album".to_owned(),
            album_id: None,
            duration_ms: 180_000,
            track_number: None,
            disc_number: None,
            year: None,
            cover_art_id: None,
            content_type: None,
            suffix: None,
            bit_rate: None,
            bit_depth: None,
            sampling_rate: None,
            genre: None,
            genres: Vec::new(),
            starred: false,
        }
    }

    fn sample_album_track(id: &str, album_id: &str, disc: u32, num: u32) -> Track {
        let mut t = sample_track(id);
        t.album_id = Some(album_id.to_owned());
        t.disc_number = Some(disc);
        t.track_number = Some(num);
        t
    }

    #[test]
    fn ranks_top_artists_across_frequent_and_recent_albums() {
        let frequent = vec![
            sample_album("a1", Some("ar-1"), "Alpha", Some("c1")),
            sample_album("a2", Some("ar-2"), "Beta", None),
            sample_album("a3", None, "NoId", Some("c3")),
            sample_album("a4", Some("ar-4"), "Unknown Artist", Some("c4")),
        ];
        let recent = vec![
            sample_album("a5", Some("ar-2"), "Beta", Some("c5")),
            sample_album("a6", Some("ar-3"), "Gamma", Some("c6")),
        ];
        let top = rank_top_artists(&frequent, &recent, 5);
        assert_eq!(top.len(), 3);
        // Beta: 29 (freq idx 1) + 14 (recent idx 0) = 43 > Alpha: 30 > Gamma: 13
        assert_eq!(top[0].id, "ar-2");
        assert_eq!(top[0].cover_art_id.as_deref(), Some("c5"));
        assert_eq!(top[0].album_count, 2);
        assert_eq!(top[1].id, "ar-1");
        assert_eq!(top[2].id, "ar-3");
    }

    #[test]
    fn builds_portable_album_badges_deduping_synced_over_queued() {
        let mut p1 = PortableProfilesState::default_seeded(IpodSyncSelection::default())
            .profiles
            .remove(0);
        p1.synced_album_ids = vec!["alb-1".into()];
        let q1: HashSet<String> = ["alb-1".to_owned(), "alb-2".to_owned()].into_iter().collect();
        let resp = build_album_device_badges(&[p1], &[q1]);
        let b1 = resp.albums.get("alb-1").unwrap();
        assert_eq!(b1.len(), 1);
        assert!(b1[0].synced);
        assert_eq!(b1[0].short_label, "iPod");
        let b2 = resp.albums.get("alb-2").unwrap();
        assert_eq!(b2.len(), 1);
        assert!(!b2[0].synced);
    }

    #[test]
    fn track_to_portable_planned_transcodes_suffix_and_subdir_for_sony() {
        let mut t = sample_track("t1");
        t.artist = "Los Hermanos".into();
        t.album = "Ventura".into();
        t.title = "Ultimo Romance".into();
        t.year = Some(2003);
        t.track_number = Some(1);
        t.suffix = Some("flac".into());
        t.duration_ms = 240_000;
        t.genre = Some("Rock / MPB".into());

        let ipod = track_to_portable_planned(&t, Some("Los Hermanos"), "Music", PortableAudioMode::Raw);
        assert_eq!(ipod.suffix, "flac");
        assert!(ipod.rel_path.starts_with("Music/Los Hermanos/2003 - Ventura/01 - "));
        assert!(ipod.rel_path.ends_with(".flac"));
        assert_eq!(ipod.genre.as_deref(), Some("Rock / MPB"));

        let sony = track_to_portable_planned(&t, Some("Los Hermanos"), "MUSIC", PortableAudioMode::Mp3320);
        assert_eq!(sony.suffix, "mp3");
        assert!(sony.rel_path.starts_with("MUSIC/Los Hermanos/2003 - Ventura/01 - "));
        assert!(sony.rel_path.ends_with(".mp3"));
        assert_eq!(sony.estimated_bytes, 320 * 1000 / 8 * 240);

        // Featured track must stay inside the album artist's folder, never creating a separate feat. folder.
        let mut feat = t.clone();
        feat.artist = "Knocked Loose feat. Poppy".into();
        feat.album = "You Won't Go Before You're Supposed To".into();
        let planned_feat = track_to_portable_planned(
            &feat,
            Some("Knocked Loose"),
            "Music",
            PortableAudioMode::Raw,
        );
        assert!(planned_feat
            .album_dir
            .starts_with("Music/Knocked Loose/2003 - "));
    }

    #[test]
    fn dedups_and_truncates_mix_tracks() {
        let pool = vec![
            sample_track("t1"),
            sample_track("t2"),
            sample_track("t1"),
            sample_track("t3"),
            sample_track("t4"),
        ];
        let mixed = dedup_and_shuffle(pool, 3);
        assert_eq!(mixed.len(), 3);
        let ids: HashSet<&str> = mixed.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids.len(), 3);
    }

    #[test]
    fn collect_ordered_albums_preserves_disc_and_track_order_per_album() {
        let details = vec![
            AlbumDetail {
                album: sample_album("a1", Some("ar-1"), "Alpha", None),
                tracks: vec![
                    sample_album_track("a1-d2t1", "a1", 2, 1),
                    sample_album_track("a1-d1t2", "a1", 1, 2),
                    sample_album_track("a1-d1t1", "a1", 1, 1),
                ],
            },
            AlbumDetail {
                album: sample_album("a2", Some("ar-1"), "Alpha", None),
                tracks: vec![
                    sample_album_track("a2-d1t2", "a2", 1, 2),
                    sample_album_track("a2-d1t1", "a2", 1, 1),
                ],
            },
        ];

        let queue = collect_ordered_albums(details, 5, 70);
        assert_eq!(queue.len(), 5);

        let a1_seq: Vec<&str> = queue
            .iter()
            .filter(|t| t.album_id.as_deref() == Some("a1"))
            .map(|t| t.id.as_str())
            .collect();
        assert_eq!(a1_seq, vec!["a1-d1t1", "a1-d1t2", "a1-d2t1"]);

        let a2_seq: Vec<&str> = queue
            .iter()
            .filter(|t| t.album_id.as_deref() == Some("a2"))
            .map(|t| t.id.as_str())
            .collect();
        assert_eq!(a2_seq, vec!["a2-d1t1", "a2-d1t2"]);

        // Ensure albums appear in contiguous blocks (not interleaved).
        let first_album = queue[0].album_id.as_deref();
        let transitions = queue
            .windows(2)
            .filter(|w| w[0].album_id != w[1].album_id)
            .count();
        assert_eq!(transitions, 1);
        assert!(first_album == Some("a1") || first_album == Some("a2"));
    }

    #[test]
    fn classifies_moment_vibes_and_matches_library_genres() {
        assert_eq!(
            classify_moment_vibe(3, 6, Some("clear"), Some(20.0)),
            "late_night"
        );
        assert_eq!(
            classify_moment_vibe(14, 2, Some("rain"), Some(18.0)),
            "rainy_cozy"
        );
        assert_eq!(
            classify_moment_vibe(9, 1, Some("clear"), Some(24.0)),
            "sunny_morning"
        );
        assert_eq!(
            classify_moment_vibe(21, 5, Some("cloudy"), Some(21.0)),
            "energetic_night"
        );
        assert_eq!(
            classify_moment_vibe(15, 3, Some("cloudy"), Some(22.0)),
            "focus_afternoon"
        );

        let lib = vec![
            Genre {
                name: "Alternative Rock".into(),
                album_count: 10,
                song_count: 80,
            },
            Genre {
                name: "Acoustic".into(),
                album_count: 4,
                song_count: 32,
            },
            Genre {
                name: "Death Metal".into(),
                album_count: 8,
                song_count: 60,
            },
            Genre {
                name: "Jazz".into(),
                album_count: 3,
                song_count: 25,
            },
        ];
        let late = match_genres_for_vibe("late_night", &lib);
        assert!(!late.is_empty());
        assert!(late.iter().all(|g| g != "Death Metal"));

        let energetic = match_genres_for_vibe("energetic_night", &lib);
        assert!(energetic
            .iter()
            .any(|g| g == "Death Metal" || g == "Alternative Rock"));
    }
}

// ---------------------------------------------------------------------------
// iPod 5.5G (Rockbox) Selective Sync & Scrobble Import Routes
// ---------------------------------------------------------------------------

fn sanitize_ipod_segment(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.chars() {
        let mapped = match ch {
            '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|' | '\0' => '-',
            c if c.is_control() => ' ',
            c => c,
        };
        out.push(mapped);
    }
    let collapsed = out.split_whitespace().collect::<Vec<_>>().join(" ");
    let trimmed = collapsed.trim_matches(['.', ' ']);
    let limited: String = trimmed.chars().take(72).collect();
    if limited.is_empty() {
        "Unknown".into()
    } else {
        limited
    }
}

fn estimate_track_bytes(track: &Track) -> u64 {
    let secs = (track.duration_ms / 1000).max(1);
    let ext = track
        .suffix
        .as_deref()
        .unwrap_or("flac")
        .trim()
        .to_ascii_lowercase();
    let kbps: u64 = if let Some(br) = track.bit_rate.filter(|&b| b >= 64) {
        br as u64
    } else if ext == "flac" || ext == "wav" || ext == "alac" {
        920
    } else {
        320
    };
    (kbps * 1000 / 8) * secs
}

fn sanitize_music_subdir(raw: &str) -> String {
    let parts: Vec<String> = raw
        .split(['/', '\\'])
        .map(str::trim)
        .filter(|s| !s.is_empty() && *s != "." && *s != "..")
        .map(sanitize_ipod_segment)
        .collect();
    if parts.is_empty() {
        "Music".into()
    } else {
        parts.join("/")
    }
}

fn clamp_selection(sel: &mut IpodSyncSelection) {
    sel.artwork_max_px = sel.artwork_max_px.clamp(200, 600);
    sel.reserve_free_mb = sel.reserve_free_mb.clamp(64, 32_768);
    sel.top_artists_count = sel.top_artists_count.min(30);
    if !matches!(
        sel.rockbox_tint.as_str(),
        "brass"
            | "emerald"
            | "terracotta"
            | "indigo"
            | "berry"
            | "vfd-brass"
            | "vfd-emerald"
            | "vfd-terracotta"
            | "vfd-indigo"
            | "vfd-berry"
    ) {
        sel.rockbox_tint = "brass".into();
    }
}

fn estimate_portable_track_bytes(track: &Track, audio_mode: PortableAudioMode) -> u64 {
    match audio_mode {
        PortableAudioMode::Mp3320 => {
            let secs = (track.duration_ms / 1000).max(1);
            (320 * 1000 / 8) * secs
        }
        PortableAudioMode::Mp3192 => {
            let secs = (track.duration_ms / 1000).max(1);
            (192 * 1000 / 8) * secs
        }
        PortableAudioMode::Raw => estimate_track_bytes(track),
    }
}

fn track_to_portable_planned(
    track: &Track,
    album_artist: Option<&str>,
    music_subdir: &str,
    audio_mode: PortableAudioMode,
) -> IpodPlannedTrack {
    let raw_ext = track
        .suffix
        .as_deref()
        .map(|s| s.trim().trim_start_matches('.').to_ascii_lowercase())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "flac".into());
    let ext = match audio_mode {
        PortableAudioMode::Mp3320 | PortableAudioMode::Mp3192 => "mp3".to_owned(),
        PortableAudioMode::Raw => raw_ext,
    };
    let subdir = sanitize_music_subdir(music_subdir);
    let artist_src = album_artist
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(&track.artist);
    let artist_dir = sanitize_ipod_segment(artist_src);
    let album_clean = sanitize_ipod_segment(&track.album);
    let album_folder = match track.year.filter(|&y| y > 0) {
        Some(y) => format!("{y} - {album_clean}"),
        None => album_clean,
    };
    let album_dir = format!("{subdir}/{artist_dir}/{album_folder}");
    let disc = track.disc_number.unwrap_or(1);
    let num = track.track_number.unwrap_or(0);
    let title_clean = sanitize_ipod_segment(&track.title);
    let filename = if disc > 1 {
        format!("{disc}-{num:02} - {title_clean}.{ext}")
    } else if num > 0 {
        format!("{num:02} - {title_clean}.{ext}")
    } else {
        format!("{title_clean}.{ext}")
    };
    let rel_path = format!("{album_dir}/{filename}");
    let genre = track
        .genre
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned)
        .or_else(|| track.genres.first().cloned());
    IpodPlannedTrack {
        track_id: track.id.clone(),
        title: track.title.clone(),
        artist: track.artist.clone(),
        album: track.album.clone(),
        album_id: track.album_id.clone(),
        year: track.year,
        disc_number: track.disc_number,
        track_number: track.track_number,
        cover_art_id: track.cover_art_id.clone(),
        genre,
        suffix: ext,
        duration_ms: track.duration_ms,
        bit_rate: track.bit_rate,
        estimated_bytes: estimate_portable_track_bytes(track, audio_mode),
        rel_path,
        album_dir,
    }
}

fn norm_match_key(raw: &str) -> String {
    raw.trim()
        .to_lowercase()
        .chars()
        .filter(|c| c.is_alphanumeric() || c.is_whitespace())
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

async fn ipod_get_selection(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.store.load_ipod_selection() {
        Ok(sel) => Json(sel).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn ipod_save_selection(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(mut sel): Json<IpodSyncSelection>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    clamp_selection(&mut sel);
    match state.store.save_ipod_selection(&sel) {
        Ok(()) => Json(sel).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn portable_get_profiles(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    match state.store.load_portable_profiles() {
        Ok(p) => Json(p).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

async fn portable_save_profiles(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(mut payload): Json<PortableProfilesState>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    if payload.profiles.is_empty() {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": "Pelo menos um perfil é obrigatório." })),
        )
            .into_response();
    }
    for p in &mut payload.profiles {
        p.id = p.id.trim().to_owned();
        if p.id.is_empty() {
            p.id = "custom-dap".into();
        }
        p.name = p.name.trim().to_owned();
        if p.name.is_empty() {
            p.name = p.id.clone();
        }
        p.music_subdir = sanitize_music_subdir(&p.music_subdir);
        clamp_selection(&mut p.selection);
    }
    if !payload
        .profiles
        .iter()
        .any(|p| p.id == payload.active_profile_id)
    {
        payload.active_profile_id = payload.profiles[0].id.clone();
    }
    match state.store.save_portable_profiles(&payload) {
        Ok(()) => Json(payload).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

#[derive(Debug, Deserialize, Default)]
struct PortableSyncedUpdateRequest {
    #[serde(default)]
    album_ids: Vec<String>,
    #[serde(default)]
    synced_at_ms: Option<u64>,
}

async fn resolve_profile_album_ids(
    state: &AppState,
    sel: &IpodSyncSelection,
) -> HashSet<String> {
    let mut selected: HashSet<String> = sel.album_ids.iter().cloned().collect();
    let excluded_artists: HashSet<String> = sel.excluded_artist_ids.iter().cloned().collect();
    let excluded_albums: HashSet<String> = sel
        .excluded_album_ids
        .iter()
        .filter(|id| !sel.album_ids.contains(id))
        .cloned()
        .collect();
    let stats_opt = state.store.query_stats("all", None, None, 0).ok();

    let top_n = sel.top_artists_count.min(30) as usize;
    if top_n > 0 {
        let mut seen_top: HashSet<String> = HashSet::new();
        let mut candidate_top: Vec<String> = Vec::new();
        if let Some(ref st) = stats_opt {
            for a in &st.top_artists {
                let Some(ref aid) = a.artist_id else {
                    continue;
                };
                if aid.trim().is_empty() || excluded_artists.contains(aid) {
                    continue;
                }
                if seen_top.insert(aid.clone()) {
                    candidate_top.push(aid.clone());
                    if candidate_top.len() >= top_n {
                        break;
                    }
                }
            }
        }
        if candidate_top.len() < top_n {
            let freq = state
                .subsonic
                .get_album_list(AlbumListKind::Frequent, 80, 0)
                .await
                .unwrap_or_default();
            let rec = state
                .subsonic
                .get_album_list(AlbumListKind::Recent, 80, 0)
                .await
                .unwrap_or_default();
            for art in rank_top_artists(&freq, &rec, top_n * 2) {
                if excluded_artists.contains(&art.id) || !seen_top.insert(art.id.clone()) {
                    continue;
                }
                candidate_top.push(art.id);
                if candidate_top.len() >= top_n {
                    break;
                }
            }
        }
        let fetched = join_all(candidate_top.into_iter().map(|aid| {
            let sub = state.subsonic.clone();
            async move { sub.get_artist(&aid).await.ok() }
        }))
        .await;
        for detail in fetched.into_iter().flatten() {
            for alb in detail.albums {
                if !excluded_albums.contains(&alb.id) {
                    selected.insert(alb.id);
                }
            }
        }
    }

    if !sel.artist_ids.is_empty() {
        let fetched = join_all(sel.artist_ids.iter().map(|aid| {
            let sub = state.subsonic.clone();
            let id = aid.clone();
            async move { sub.get_artist(&id).await.ok() }
        }))
        .await;
        for detail in fetched.into_iter().flatten() {
            for alb in detail.albums {
                if !excluded_albums.contains(&alb.id) {
                    selected.insert(alb.id);
                }
            }
        }
    }

    let mut expanded_genres: HashSet<String> = HashSet::new();
    for g in &sel.genres {
        let trimmed = g.trim();
        if trimmed.is_empty() {
            continue;
        }
        expanded_genres.insert(trimmed.to_owned());
        for child in state.genres.descendants_of(trimmed) {
            expanded_genres.insert(child);
        }
    }
    for genre in expanded_genres {
        let mut offset = 0u32;
        loop {
            let batch = state
                .subsonic
                .get_album_list_filtered(
                    AlbumListKind::ByGenre,
                    200,
                    offset,
                    None,
                    None,
                    Some(&genre),
                )
                .await
                .unwrap_or_default();
            let count = batch.len();
            for alb in batch {
                if !excluded_albums.contains(&alb.id) {
                    selected.insert(alb.id);
                }
            }
            if count < 200 || offset >= 800 {
                break;
            }
            offset += 200;
        }
    }

    if !sel.playlist_ids.is_empty() {
        let fetched = join_all(sel.playlist_ids.iter().map(|pid| {
            let sub = state.subsonic.clone();
            let id = pid.clone();
            async move { sub.get_playlist(&id).await.ok() }
        }))
        .await;
        for detail in fetched.into_iter().flatten() {
            for tr in detail.tracks {
                if let Some(aid) = tr.album_id {
                    if !aid.trim().is_empty() && !excluded_albums.contains(&aid) {
                        selected.insert(aid);
                    }
                }
            }
        }
    }

    selected
}

fn build_album_device_badges(
    profiles: &[PortableProfile],
    queued_per_profile: &[HashSet<String>],
) -> PortableAlbumDevicesResponse {
    let mut albums: HashMap<String, Vec<PortableAlbumBadge>> = HashMap::new();
    for (profile, queued) in profiles.iter().zip(queued_per_profile.iter()) {
        let short_label = profile.short_label();
        let synced_set: HashSet<&str> =
            profile.synced_album_ids.iter().map(String::as_str).collect();
        for aid in &profile.synced_album_ids {
            let list = albums.entry(aid.clone()).or_default();
            if !list.iter().any(|b| b.profile_id == profile.id) {
                list.push(PortableAlbumBadge {
                    profile_id: profile.id.clone(),
                    name: profile.name.clone(),
                    short_label: short_label.clone(),
                    preset: profile.preset,
                    synced: true,
                });
            }
        }
        for aid in queued {
            if synced_set.contains(aid.as_str()) {
                continue;
            }
            let list = albums.entry(aid.clone()).or_default();
            if !list.iter().any(|b| b.profile_id == profile.id) {
                list.push(PortableAlbumBadge {
                    profile_id: profile.id.clone(),
                    name: profile.name.clone(),
                    short_label: short_label.clone(),
                    preset: profile.preset,
                    synced: false,
                });
            }
        }
    }
    PortableAlbumDevicesResponse { albums }
}

async fn portable_album_devices(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let all = match state.store.load_portable_profiles() {
        Ok(s) => s,
        Err(err) => {
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response()
        }
    };
    let queued_per_profile = join_all(
        all.profiles
            .iter()
            .map(|p| resolve_profile_album_ids(&state, &p.selection)),
    )
    .await;
    Json(build_album_device_badges(&all.profiles, &queued_per_profile)).into_response()
}

async fn portable_update_synced(
    State(state): State<AppState>,
    headers: HeaderMap,
    Path(id): Path<String>,
    Query(auth): Query<AuthQuery>,
    Json(payload): Json<PortableSyncedUpdateRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let mut all = match state.store.load_portable_profiles() {
        Ok(s) => s,
        Err(err) => {
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({ "error": err.to_string() })),
            )
                .into_response()
        }
    };
    let Some(profile) = all.profiles.iter_mut().find(|p| p.id == id) else {
        return (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": "Perfil portátil não encontrado." })),
        )
            .into_response();
    };
    let mut unique: Vec<String> = payload
        .album_ids
        .into_iter()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .collect();
    unique.sort();
    unique.dedup();
    profile.synced_album_ids = unique;
    profile.last_synced_ms = Some(payload.synced_at_ms.unwrap_or_else(now_ms));
    match state.store.save_portable_profiles(&all) {
        Ok(()) => Json(all).into_response(),
        Err(err) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": err.to_string() })),
        )
            .into_response(),
    }
}

#[derive(Debug, Deserialize, Default)]
struct PortableResolveRequest {
    #[serde(default)]
    profile_id: Option<String>,
    #[serde(default)]
    profile: Option<PortableProfile>,
    #[serde(default)]
    budget_bytes: Option<u64>,
}

async fn portable_resolve(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    body: Option<Json<PortableResolveRequest>>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let req = body.map(|b| b.0).unwrap_or_default();
    let profile = match req.profile {
        Some(p) => p,
        None => {
            let all = match state.store.load_portable_profiles() {
                Ok(s) => s,
                Err(err) => {
                    return (
                        StatusCode::INTERNAL_SERVER_ERROR,
                        Json(serde_json::json!({ "error": err.to_string() })),
                    )
                        .into_response()
                }
            };
            let target_id = req.profile_id.as_deref().unwrap_or(&all.active_profile_id);
            all.profiles
                .iter()
                .find(|p| p.id == target_id)
                .cloned()
                .unwrap_or_else(|| all.profiles[0].clone())
        }
    };
    let resp = resolve_for_profile(
        &state,
        &profile.selection,
        &profile.music_subdir,
        profile.audio_mode,
        req.budget_bytes,
    )
    .await;
    Json(resp).into_response()
}

#[derive(Debug, Deserialize, Default)]
struct IpodResolveRequest {
    #[serde(default)]
    selection: Option<IpodSyncSelection>,
    #[serde(default)]
    budget_bytes: Option<u64>,
}

async fn ipod_resolve(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    body: Option<Json<IpodResolveRequest>>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let req = body.map(|b| b.0).unwrap_or_default();
    let sel = match req.selection {
        Some(s) => s,
        None => match state.store.load_ipod_selection() {
            Ok(s) => s,
            Err(err) => {
                return (
                    StatusCode::INTERNAL_SERVER_ERROR,
                    Json(serde_json::json!({ "error": err.to_string() })),
                )
                    .into_response()
            }
        },
    };
    let resp = resolve_for_profile(&state, &sel, "Music", PortableAudioMode::Raw, req.budget_bytes).await;
    Json(resp).into_response()
}

async fn resolve_for_profile(
    state: &AppState,
    sel: &IpodSyncSelection,
    music_subdir: &str,
    audio_mode: PortableAudioMode,
    budget_bytes: Option<u64>,
) -> IpodResolveResponse {

    // Collect explicit album IDs strictly from user selection (never whole library).
    let mut selected_album_ids: HashSet<String> = sel.album_ids.iter().cloned().collect();
    let mut album_order: Vec<String> = sel.album_ids.clone();
    let excluded_artists: HashSet<String> = sel.excluded_artist_ids.iter().cloned().collect();
    let excluded_albums: HashSet<String> = sel
        .excluded_album_ids
        .iter()
        .filter(|id| !sel.album_ids.contains(id))
        .cloned()
        .collect();
    let mut resolved_top_artists: Vec<IpodResolvedArtist> = Vec::new();
    let stats_opt = state.store.query_stats("all", None, None, 0).ok();

    // Auto-include full discography of the user's Top N artists (default: 10).
    let top_n = sel.top_artists_count.min(30) as usize;
    if top_n > 0 {
        let mut seen_top: HashSet<String> = HashSet::new();
        let mut candidate_top: Vec<(String, String, u64)> = Vec::new();

        if let Some(ref st) = stats_opt {
            for a in &st.top_artists {
                let Some(ref aid) = a.artist_id else {
                    continue;
                };
                if aid.trim().is_empty() || excluded_artists.contains(aid) {
                    continue;
                }
                if seen_top.insert(aid.clone()) {
                    candidate_top.push((aid.clone(), a.artist.clone(), a.plays));
                    if candidate_top.len() >= top_n {
                        break;
                    }
                }
            }
        }

        if candidate_top.len() < top_n {
            let freq = state
                .subsonic
                .get_album_list(AlbumListKind::Frequent, 80, 0)
                .await
                .unwrap_or_default();
            let rec = state
                .subsonic
                .get_album_list(AlbumListKind::Recent, 80, 0)
                .await
                .unwrap_or_default();
            for art in rank_top_artists(&freq, &rec, top_n * 2) {
                if excluded_artists.contains(&art.id) || !seen_top.insert(art.id.clone()) {
                    continue;
                }
                candidate_top.push((art.id, art.name, 0));
                if candidate_top.len() >= top_n {
                    break;
                }
            }
        }

        for (aid, name, plays) in candidate_top {
            if let Ok(detail) = state.subsonic.get_artist(&aid).await {
                let alb_count = detail.albums.len();
                for alb in detail.albums {
                    if excluded_albums.contains(&alb.id) {
                        continue;
                    }
                    if selected_album_ids.insert(alb.id.clone()) {
                        album_order.push(alb.id);
                    }
                }
                resolved_top_artists.push(IpodResolvedArtist {
                    id: aid,
                    name,
                    plays,
                    album_count: alb_count,
                });
            }
        }
    }

    // Expand selected artists -> their albums.
    for artist_id in &sel.artist_ids {
        if let Ok(detail) = state.subsonic.get_artist(artist_id).await {
            for alb in detail.albums {
                if excluded_albums.contains(&alb.id) {
                    continue;
                }
                if selected_album_ids.insert(alb.id.clone()) {
                    album_order.push(alb.id);
                }
            }
        }
    }

    // Expand selected genres + their child subgenres in the hierarchy tree.
    let mut expanded_genres: HashSet<String> = HashSet::new();
    for g in &sel.genres {
        let trimmed = g.trim();
        if trimmed.is_empty() {
            continue;
        }
        expanded_genres.insert(trimmed.to_owned());
        for child in state.genres.descendants_of(trimmed) {
            expanded_genres.insert(child);
        }
    }
    for genre in expanded_genres {
        let mut offset = 0u32;
        loop {
            let batch = state
                .subsonic
                .get_album_list_filtered(AlbumListKind::ByGenre, 200, offset, None, None, Some(&genre))
                .await
                .unwrap_or_default();
            let count = batch.len();
            for alb in batch {
                if excluded_albums.contains(&alb.id) {
                    continue;
                }
                if selected_album_ids.insert(alb.id.clone()) {
                    album_order.push(alb.id);
                }
            }
            if count < 200 || offset >= 800 {
                break;
            }
            offset += 200;
        }
    }

    let mut seen_track_ids: HashSet<String> = HashSet::new();
    let mut planned_tracks: Vec<IpodPlannedTrack> = Vec::new();
    let mut planned_playlists: Vec<IpodPlannedPlaylist> = Vec::new();
    let mut total_bytes: u64 = 0;

    // Fetch albums concurrently in small batches.
    let album_details = join_all(
        album_order
            .iter()
            .map(|id| state.subsonic.get_album(id)),
    )
    .await;
    for detail in album_details.into_iter().flatten() {
        let album_artist = detail.album.artist.trim().to_owned();
        let aa_opt = (!album_artist.is_empty()).then_some(album_artist.as_str());
        for track in detail.tracks {
            if seen_track_ids.insert(track.id.clone()) {
                let planned = track_to_portable_planned(&track, aa_opt, music_subdir, audio_mode);
                total_bytes = total_bytes.saturating_add(planned.estimated_bytes);
                planned_tracks.push(planned);
            }
        }
    }

    // Expand selected playlists and emit .m3u8 mappings.
    for pl_id in &sel.playlist_ids {
        if let Ok(detail) = state.subsonic.get_playlist(pl_id).await {
            let mut rel_paths = Vec::new();
            for track in detail.tracks {
                let planned = track_to_portable_planned(&track, None, music_subdir, audio_mode);
                if seen_track_ids.insert(track.id.clone()) {
                    total_bytes = total_bytes.saturating_add(planned.estimated_bytes);
                    planned_tracks.push(planned.clone());
                }
                rel_paths.push(format!("../{}", planned.rel_path));
            }
            let safe_name = sanitize_ipod_segment(&detail.playlist.name);
            planned_playlists.push(IpodPlannedPlaylist {
                id: detail.playlist.id,
                name: detail.playlist.name,
                filename: format!("{safe_name}.m3u8"),
                track_rel_paths: rel_paths,
            });
        }
    }

    // Optional Smart Fill (OFF by default): fills remaining budget with frequent -> newest -> random albums.
    let mut smart_fill_added_albums = 0usize;
    let mut truncated_by_budget = false;
    if sel.smart_fill_enabled {
        if let Some(budget) = budget_bytes {
            let mut candidate_albums: Vec<Album> = Vec::new();
            let mut seen_cand: HashSet<String> = selected_album_ids.clone();
            for kind in [
                AlbumListKind::Frequent,
                AlbumListKind::Newest,
                AlbumListKind::Random,
            ] {
                if let Ok(list) = state.subsonic.get_album_list(kind, 80, 0).await {
                    for alb in list {
                        if excluded_albums.contains(&alb.id) {
                            continue;
                        }
                        if seen_cand.insert(alb.id.clone()) {
                            candidate_albums.push(alb);
                        }
                    }
                }
            }
            for alb in candidate_albums {
                if total_bytes >= budget {
                    truncated_by_budget = true;
                    break;
                }
                let Ok(detail) = state.subsonic.get_album(&alb.id).await else {
                    continue;
                };
                let aa_opt = {
                    let trimmed = detail.album.artist.trim();
                    (!trimmed.is_empty()).then_some(trimmed)
                };
                let new_tracks: Vec<IpodPlannedTrack> = detail
                    .tracks
                    .into_iter()
                    .filter(|t| !seen_track_ids.contains(&t.id))
                    .map(|t| track_to_portable_planned(&t, aa_opt, music_subdir, audio_mode))
                    .collect();
                if new_tracks.is_empty() {
                    continue;
                }
                let alb_bytes: u64 = new_tracks.iter().map(|t| t.estimated_bytes).sum();
                if total_bytes.saturating_add(alb_bytes) > budget {
                    truncated_by_budget = true;
                    continue;
                }
                for t in new_tracks {
                    seen_track_ids.insert(t.track_id.clone());
                    total_bytes = total_bytes.saturating_add(t.estimated_bytes);
                    planned_tracks.push(t);
                }
                smart_fill_added_albums += 1;
            }
        }
    }

    // Smart auto-playlists (zero extra disk space — only reference tracks already on the iPod).
    if sel.auto_playlists && !planned_tracks.is_empty() {
        let track_rel_by_id: HashMap<&str, String> = planned_tracks
            .iter()
            .map(|t| (t.track_id.as_str(), format!("../{}", t.rel_path)))
            .collect();
        let existing_filenames: HashSet<String> =
            planned_playlists.iter().map(|p| p.filename.clone()).collect();

        // 1) Mais Ouvidas (Sarau)
        if let Some(ref st) = stats_opt {
            let top_paths: Vec<String> = st
                .top_tracks
                .iter()
                .filter_map(|t| track_rel_by_id.get(t.track_id.as_str()).cloned())
                .take(50)
                .collect();
            let fname = "01 - Mais Ouvidas (Sarau).m3u8".to_owned();
            if !top_paths.is_empty() && !existing_filenames.contains(&fname) {
                planned_playlists.push(IpodPlannedPlaylist {
                    id: "auto:top".into(),
                    name: "Mais Ouvidas (Sarau)".into(),
                    filename: fname,
                    track_rel_paths: top_paths,
                });
            }
        }

        // 2) Favoritas (Sarau)
        if let Ok(starred) = state.subsonic.get_starred().await {
            let fav_paths: Vec<String> = starred
                .tracks
                .iter()
                .filter_map(|t| track_rel_by_id.get(t.id.as_str()).cloned())
                .collect();
            let fname = "02 - Favoritas (Sarau).m3u8".to_owned();
            if !fav_paths.is_empty() && !existing_filenames.contains(&fname) {
                planned_playlists.push(IpodPlannedPlaylist {
                    id: "auto:starred".into(),
                    name: "Favoritas (Sarau)".into(),
                    filename: fname,
                    track_rel_paths: fav_paths,
                });
            }
        }

        // 3) Mix Top Artistas (round-robin across artists in the planned set, up to 60 tracks)
        let mut buckets: Vec<(String, Vec<String>)> = Vec::new();
        let mut bucket_idx: HashMap<String, usize> = HashMap::new();
        for t in &planned_tracks {
            let key = t.artist.to_lowercase();
            let idx = *bucket_idx.entry(key.clone()).or_insert_with(|| {
                let pos = buckets.len();
                buckets.push((key, Vec::new()));
                pos
            });
            buckets[idx].1.push(format!("../{}", t.rel_path));
        }
        let mut mix_paths: Vec<String> = Vec::new();
        let mut round = 0usize;
        while mix_paths.len() < 60 {
            let mut added = false;
            for (_, list) in &buckets {
                if let Some(p) = list.get(round) {
                    mix_paths.push(p.clone());
                    added = true;
                    if mix_paths.len() >= 60 {
                        break;
                    }
                }
            }
            if !added {
                break;
            }
            round += 1;
        }
        let mix_fname = "03 - Mix Top Artistas (Sarau).m3u8".to_owned();
        if mix_paths.len() >= 5 && !existing_filenames.contains(&mix_fname) {
            planned_playlists.push(IpodPlannedPlaylist {
                id: "auto:mix".into(),
                name: "Mix Top Artistas (Sarau)".into(),
                filename: mix_fname,
                track_rel_paths: mix_paths,
            });
        }
    }

    let album_dirs: HashSet<&str> = planned_tracks.iter().map(|t| t.album_dir.as_str()).collect();
    let album_count = album_dirs.len();

    IpodResolveResponse {
        tracks: planned_tracks,
        playlists: planned_playlists,
        top_artists: resolved_top_artists,
        album_count,
        total_estimated_bytes: total_bytes,
        smart_fill_added_albums,
        truncated_by_budget,
    }
}

async fn stats_import_scrobbles(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(auth): Query<AuthQuery>,
    Json(req): Json<ImportScrobblesRequest>,
) -> Response {
    if let Err(resp) = check_auth(&state, &headers, auth.token.as_deref()) {
        return resp;
    }
    let total_received = req.entries.len();
    let mut imported = 0usize;
    let mut duplicates = 0usize;
    let mut skipped = 0usize;
    let mut unmatched = 0usize;
    let mut unmatched_samples: Vec<String> = Vec::new();
    let mut search_cache: HashMap<String, Vec<Track>> = HashMap::new();

    for entry in req.entries {
        if entry.rating.trim().eq_ignore_ascii_case("S") || entry.title.trim().is_empty() {
            skipped += 1;
            continue;
        }
        let cache_key = norm_match_key(&entry.title);
        let candidates = match search_cache.get(&cache_key) {
            Some(c) => c.clone(),
            None => {
                let query = if entry.artist.trim().is_empty() {
                    entry.title.trim().to_owned()
                } else {
                    format!("{} {}", entry.artist.trim(), entry.title.trim())
                };
                let mut found = state
                    .subsonic
                    .search(&query)
                    .await
                    .map(|r| r.tracks)
                    .unwrap_or_default();
                if found.is_empty() {
                    found = state
                        .subsonic
                        .search(entry.title.trim())
                        .await
                        .map(|r| r.tracks)
                        .unwrap_or_default();
                }
                search_cache.insert(cache_key, found.clone());
                found
            }
        };

        let want_title = norm_match_key(&entry.title);
        let want_artist = norm_match_key(&entry.artist);
        let want_album = norm_match_key(&entry.album);

        let matched = candidates
            .iter()
            .filter(|t| {
                let t_title = norm_match_key(&t.title);
                t_title == want_title || t_title.contains(&want_title) || want_title.contains(&t_title)
            })
            .max_by_key(|t| {
                let mut score = 0i32;
                let t_title = norm_match_key(&t.title);
                let t_artist = norm_match_key(&t.artist);
                let t_album = norm_match_key(&t.album);
                if t_title == want_title {
                    score += 10;
                }
                if !want_artist.is_empty() && t_artist == want_artist {
                    score += 8;
                } else if !want_artist.is_empty()
                    && (t_artist.contains(&want_artist) || want_artist.contains(&t_artist))
                {
                    score += 4;
                }
                if !want_album.is_empty() && t_album == want_album {
                    score += 5;
                } else if !want_album.is_empty()
                    && (t_album.contains(&want_album) || want_album.contains(&t_album))
                {
                    score += 2;
                }
                score
            })
            .cloned();

        let Some(track) = matched else {
            unmatched += 1;
            if unmatched_samples.len() < 8 {
                unmatched_samples.push(format!("{} — {}", entry.artist, entry.title));
            }
            continue;
        };

        let listened_ms = if entry.duration_sec > 0 {
            entry.duration_sec * 1000
        } else {
            track.duration_ms
        };
        let played_at_ms = if entry.played_at_sec > 0 {
            entry.played_at_sec * 1000
        } else {
            now_ms()
        };

        match state.store.record_historical_play(
            &track,
            listened_ms,
            "ipod-rockbox",
            &req.device_name,
            "ipod",
            played_at_ms,
        ) {
            Ok(true) => {
                imported += 1;
                if req.forward_to_navidrome {
                    let _ = state.subsonic.scrobble(&track.id, true).await;
                }
            }
            Ok(false) => {
                duplicates += 1;
            }
            Err(err) => {
                warn!(error = %err, track = %track.id, "failed to record rockbox scrobble");
                unmatched += 1;
            }
        }
    }

    Json(ImportScrobblesResponse {
        total_received,
        imported,
        duplicates,
        skipped,
        unmatched,
        unmatched_samples,
    })
    .into_response()
}
