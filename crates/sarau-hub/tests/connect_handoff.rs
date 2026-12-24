use futures_util::{SinkExt, StreamExt};
use sarau_core::{
    ClientCommand, ClientMessage, DeviceCapabilities, DeviceDirective, DeviceKind,
    OpenSubsonicClient, ServerMessage, Track, PROTOCOL_VERSION,
};
use sarau_hub::config::HubConfig;
use sarau_hub::store::SessionStore;
use sarau_hub::{build_app_state, routes};
use tokio::net::TcpListener;
use tokio_tungstenite::connect_async;
use tokio_tungstenite::tungstenite::Message;

fn sample_track(id: &str) -> Track {
    Track {
        id: id.into(),
        title: format!("Canção {id}"),
        artist: "Milton Nascimento".into(),
        artist_id: Some("ar-1".into()),
        album: "Clube da Esquina".into(),
        album_id: Some("al-1".into()),
        duration_ms: 210_000,
        track_number: Some(1),
        disc_number: Some(1),
        year: Some(1972),
        cover_art_id: Some("al-1".into()),
        content_type: Some("audio/flac".into()),
        suffix: Some("flac".into()),
        bit_rate: Some(920),
        bit_depth: None,
        sampling_rate: None,
        genre: None,
        genres: Vec::new(),
        starred: false,
    }
}

async fn send_json<S>(sink: &mut S, msg: &ClientMessage)
where
    S: futures_util::Sink<Message> + Unpin,
    S::Error: std::fmt::Debug,
{
    let raw = serde_json::to_string(msg).unwrap();
    sink.send(Message::Text(raw.into())).await.unwrap();
}

async fn recv_server<S>(stream: &mut S) -> ServerMessage
where
    S: futures_util::Stream<Item = Result<Message, tokio_tungstenite::tungstenite::Error>> + Unpin,
{
    while let Some(item) = stream.next().await {
        if let Ok(Message::Text(text)) = item {
            return serde_json::from_str(&text).unwrap();
        }
    }
    panic!("websocket closed unexpectedly");
}

#[tokio::test]
async fn two_device_websocket_handoff_end_to_end() {
    let config = HubConfig {
        bind_addr: "127.0.0.1:0".into(),
        data_dir: std::path::PathBuf::from("./target/test-data"),
        auth_token: None,
        navidrome_url: "http://127.0.0.1:4533".into(),
        navidrome_user: "test".into(),
        navidrome_password: "test".into(),
        web_dir: None,
        alexa_enabled: false,
        alexa_device_name: "Alexa".into(),
        alexa_public_url: None,
        alexa_secret: "test-secret".into(),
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
    let app = routes::build_router(state);

    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let server = tokio::spawn(async move {
        axum::serve(listener, app).await.unwrap();
    });

    let ws_url = format!("ws://{addr}/api/ws");

    // Connect desktop-1
    let (ws1, _) = connect_async(&ws_url).await.unwrap();
    let (mut tx1, mut rx1) = ws1.split();
    send_json(
        &mut tx1,
        &ClientMessage::Hello {
            protocol_version: PROTOCOL_VERSION,
            device_id: "desktop-1".into(),
            name: "Fedora Desktop".into(),
            kind: DeviceKind::Desktop,
            capabilities: DeviceCapabilities::default(),
        },
    )
    .await;
    match recv_server(&mut rx1).await {
        ServerMessage::Welcome { device_id, .. } => assert_eq!(device_id, "desktop-1"),
        other => panic!("expected welcome, got {other:?}"),
    }

    // Connect phone-1
    let (ws2, _) = connect_async(&ws_url).await.unwrap();
    let (mut tx2, mut rx2) = ws2.split();
    send_json(
        &mut tx2,
        &ClientMessage::Hello {
            protocol_version: PROTOCOL_VERSION,
            device_id: "phone-1".into(),
            name: "Android Phone".into(),
            kind: DeviceKind::Android,
            capabilities: DeviceCapabilities::default(),
        },
    )
    .await;
    match recv_server(&mut rx2).await {
        ServerMessage::Welcome {
            device_id,
            snapshot,
            ..
        } => {
            assert_eq!(device_id, "phone-1");
            assert_eq!(snapshot.devices.len(), 2);
        }
        other => panic!("expected welcome, got {other:?}"),
    }

    // Phone starts playback on desktop-1
    send_json(
        &mut tx2,
        &ClientMessage::Command {
            command: ClientCommand::SetQueueAndPlay {
                tracks: vec![sample_track("t1"), sample_track("t2")],
                start_index: 0,
                target_device_id: Some("desktop-1".into()),
            },
        },
    )
    .await;

    let mut desktop_activated = false;
    for _ in 0..4 {
        if let ServerMessage::Directive {
            directive:
                DeviceDirective::Activate {
                    track,
                    playing,
                    position_ms,
                    ..
                },
        } = recv_server(&mut rx1).await
        {
            assert_eq!(track.id, "t1");
            assert!(playing);
            assert_eq!(position_ms, 0);
            desktop_activated = true;
            break;
        }
    }
    assert!(
        desktop_activated,
        "desktop-1 never received Activate directive"
    );

    // Phone hands off playback to itself
    send_json(
        &mut tx2,
        &ClientMessage::Command {
            command: ClientCommand::Handoff {
                target_device_id: "phone-1".into(),
                start_playing: None,
            },
        },
    )
    .await;

    let mut desktop_deactivated = false;
    for _ in 0..4 {
        if let ServerMessage::Directive {
            directive: DeviceDirective::Deactivate,
        } = recv_server(&mut rx1).await
        {
            desktop_deactivated = true;
            break;
        }
    }
    assert!(
        desktop_deactivated,
        "desktop-1 never received Deactivate directive"
    );

    let mut phone_activated = false;
    for _ in 0..5 {
        if let ServerMessage::Directive {
            directive: DeviceDirective::Activate { track, playing, .. },
        } = recv_server(&mut rx2).await
        {
            assert_eq!(track.id, "t1");
            assert!(playing);
            phone_activated = true;
            break;
        }
    }
    assert!(phone_activated, "phone-1 never received Activate directive");

    server.abort();
}
