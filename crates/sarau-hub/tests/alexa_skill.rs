use futures_util::StreamExt;
use sarau_core::{ClientCommand, OpenSubsonicClient, Track};
use sarau_hub::alexa::ALEXA_DEVICE_ID;
use sarau_hub::config::HubConfig;
use sarau_hub::store::SessionStore;
use sarau_hub::{build_app_state, routes};
use serde_json::{json, Value};
use tokio::net::TcpListener;

fn track(id: &str, title: &str) -> Track {
    Track {
        id: id.into(),
        title: title.into(),
        artist: "Milton Nascimento".into(),
        artist_id: Some("ar-1".into()),
        album: "Clube da Esquina".into(),
        album_id: Some("al-1".into()),
        duration_ms: 210_000,
        track_number: Some(1),
        disc_number: Some(1),
        year: Some(1972),
        cover_art_id: Some("cov-1".into()),
        content_type: Some("audio/flac".into()),
        suffix: Some("flac".into()),
        bit_rate: Some(900),
        bit_depth: None,
        sampling_rate: None,
        genre: None,
        genres: Vec::new(),
        starred: false,
    }
}

#[tokio::test]
async fn alexa_skill_lifecycle_returns_signed_live_stream_and_controls() {
    let config = HubConfig {
        bind_addr: "127.0.0.1:0".into(),
        data_dir: std::path::PathBuf::from("./target/test-data-alexa"),
        auth_token: None,
        navidrome_url: "http://127.0.0.1:4533".into(),
        navidrome_user: "test".into(),
        navidrome_password: "test".into(),
        web_dir: None,
        alexa_enabled: true,
        alexa_device_name: "Echo Sala".into(),
        alexa_public_url: Some("https://sarau.example.ts.net/sarau-alexa".into()),
        alexa_secret: "unit-test-secret".into(),
        alexa_domain: "amazon.com.br".into(),
        alexa_locale: "pt-BR".into(),
        alexa_invocation: "sarau".into(),
        alexa_cookie: None,
        slskd_url: None,
        slskd_api_key: None,
        music_dir: None,
    };
    let store = SessionStore::in_memory().unwrap();
    let subsonic = OpenSubsonicClient::new(&config.navidrome_url, "test", "test").unwrap();
    let state = build_app_state(&config, store, subsonic).unwrap();
    let coordinator = state.coordinator.clone();
    let live_stream = state.alexa.live_stream.clone();

    coordinator
        .apply_command(ClientCommand::SetQueueAndPlay {
            tracks: vec![track("t1", "Tudo Que Você Podia Ser"), track("t2", "Cais")],
            start_index: 0,
            target_device_id: Some(ALEXA_DEVICE_ID.into()),
        })
        .unwrap();

    let app = routes::build_router(state);
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let server = tokio::spawn(async move {
        axum::serve(listener, app).await.unwrap();
    });

    let client = reqwest::Client::new();
    let skill_url = format!("http://{addr}/api/alexa/skill");

    // 1. LaunchRequest returns AudioPlayer.Play with signed live MP3 URL.
    let launch: Value = client
        .post(&skill_url)
        .json(&json!({ "request": { "type": "LaunchRequest" } }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    let play_dir = &launch["response"]["directives"][0];
    assert_eq!(play_dir["type"], "AudioPlayer.Play");
    assert_eq!(play_dir["playBehavior"], "REPLACE_ALL");
    let live_url = play_dir["audioItem"]["stream"]["url"].as_str().unwrap();
    let token = play_dir["audioItem"]["stream"]["token"].as_str().unwrap();
    assert!(live_url.starts_with("https://sarau.example.ts.net/sarau-alexa/live/"));
    assert!(live_url.contains(".mp3?exp="));
    assert!(live_url.contains("&sig="));
    assert!(token.starts_with("live:"));
    assert_eq!(play_dir["audioItem"]["stream"]["offsetInMilliseconds"], 0);

    // 2. Live AudioPlayer callbacks are acknowledged as no-ops (live stream drives state).
    let started: Value = client
        .post(&skill_url)
        .json(&json!({
            "request": {
                "type": "AudioPlayer.PlaybackStarted",
                "token": token,
                "offsetInMilliseconds": 0
            }
        }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert!(started["response"]["directives"].is_null());

    // 3. NextIntent advances session to t2 and updates live stream state.
    let next: Value = client
        .post(&skill_url)
        .json(&json!({ "request": { "type": "IntentRequest", "intent": { "name": "AMAZON.NextIntent" } } }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    let next_token = next["response"]["directives"][0]["audioItem"]["stream"]["token"]
        .as_str()
        .unwrap();
    assert!(next_token.starts_with("live:"));
    assert_ne!(next_token, token);
    assert_eq!(coordinator.snapshot().current_index, Some(1));
    assert_eq!(live_stream.current_state().track_id.as_deref(), Some("t2"));

    // 4. PauseIntent closes live stream and returns AudioPlayer.Stop.
    let pause: Value = client
        .post(&skill_url)
        .json(&json!({ "request": { "type": "IntentRequest", "intent": { "name": "AMAZON.PauseIntent" } } }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(
        pause["response"]["directives"][0]["type"],
        "AudioPlayer.Stop"
    );
    assert!(live_stream.current_state().closed);

    // 5. Tampered live signature is rejected with 403.
    let forbidden = client
        .get(format!(
            "http://{addr}/api/alexa/live/1.mp3?exp=9999999999&sig=deadbeef"
        ))
        .send()
        .await
        .unwrap();
    assert_eq!(forbidden.status(), reqwest::StatusCode::FORBIDDEN);

    // 6. Valid signed live URL (paused silence) streams real MP3 bytes via ffmpeg.
    let relaunch: Value = client
        .post(&skill_url)
        .json(&json!({ "request": { "type": "LaunchRequest" } }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    let signed_live_url = relaunch["response"]["directives"][0]["audioItem"]["stream"]["url"]
        .as_str()
        .unwrap();
    let local_live_url = signed_live_url.replace(
        "https://sarau.example.ts.net/sarau-alexa",
        &format!("http://{addr}/api/alexa"),
    );

    // Pause so ffmpeg emits clean silence without contacting Navidrome.
    live_stream.set_paused(0);
    let resp = client.get(&local_live_url).send().await.unwrap();
    assert_eq!(resp.status(), reqwest::StatusCode::OK);
    assert_eq!(
        resp.headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok()),
        Some("audio/mpeg")
    );
    let mut byte_stream = resp.bytes_stream();
    let first_chunk = tokio::time::timeout(std::time::Duration::from_secs(5), byte_stream.next())
        .await
        .expect("timed out waiting for live MP3 chunk")
        .expect("live stream ended prematurely")
        .expect("error reading live MP3 chunk");
    assert!(!first_chunk.is_empty());

    drop(byte_stream);
    live_stream.close_stream();
    server.abort();
}
