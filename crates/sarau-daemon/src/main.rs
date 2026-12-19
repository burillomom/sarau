use std::env;
use std::process::Stdio;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use anyhow::Result;
use futures_util::{SinkExt, StreamExt};
use sarau_core::{
    ClientCommand, ClientMessage, DeviceCapabilities, DeviceDirective, DeviceKind, ServerMessage,
    Track, PROTOCOL_VERSION,
};
use tokio::process::{Child, Command};
use tokio::sync::mpsc;
use tokio::time::interval;
use tokio_tungstenite::connect_async;
use tokio_tungstenite::tungstenite::Message;
use tracing::{info, warn};
use uuid::Uuid;

#[derive(Debug, Clone, Copy)]
enum AudioBackend {
    Mpv,
    Ffplay,
    FfmpegPwPlay,
}

impl AudioBackend {
    fn detect() -> Option<Self> {
        if has_binary("mpv") {
            Some(Self::Mpv)
        } else if has_binary("ffplay") {
            Some(Self::Ffplay)
        } else if has_binary("ffmpeg") && has_binary("pw-play") {
            Some(Self::FfmpegPwPlay)
        } else {
            None
        }
    }

    fn name(self) -> &'static str {
        match self {
            Self::Mpv => "mpv",
            Self::Ffplay => "ffplay",
            Self::FfmpegPwPlay => "ffmpeg+pw-play",
        }
    }
}

fn has_binary(name: &str) -> bool {
    std::process::Command::new("which")
        .arg(name)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn build_ws_url(hub_url: &str, auth_token: Option<&str>) -> String {
    let trimmed = hub_url.trim().trim_end_matches('/');
    let ws_base = if let Some(rest) = trimmed.strip_prefix("https://") {
        format!("wss://{rest}")
    } else if let Some(rest) = trimmed.strip_prefix("http://") {
        format!("ws://{rest}")
    } else {
        format!("ws://{trimmed}")
    };
    match auth_token.filter(|t| !t.is_empty()) {
        Some(tok) => format!("{ws_base}/api/ws?token={tok}"),
        None => format!("{ws_base}/api/ws"),
    }
}

fn build_stream_url(hub_url: &str, auth_token: Option<&str>, track_id: &str) -> String {
    let base = hub_url.trim().trim_end_matches('/');
    match auth_token.filter(|t| !t.is_empty()) {
        Some(tok) => format!("{base}/api/media/stream/{track_id}?token={tok}"),
        None => format!("{base}/api/media/stream/{track_id}"),
    }
}

struct PlayerProcess {
    backend: AudioBackend,
    hub_url: String,
    auth_token: Option<String>,
    active_track: Option<Track>,
    playing: bool,
    volume: u8,
    anchor_pos_ms: u64,
    anchor_time_ms: u64,
    child: Option<Child>,
    helper_child: Option<Child>,
}

impl PlayerProcess {
    fn new(backend: AudioBackend, hub_url: String, auth_token: Option<String>) -> Self {
        Self {
            backend,
            hub_url,
            auth_token,
            active_track: None,
            playing: false,
            volume: 80,
            anchor_pos_ms: 0,
            anchor_time_ms: now_ms(),
            child: None,
            helper_child: None,
        }
    }

    fn current_position_ms(&self) -> u64 {
        let base = if self.playing {
            self.anchor_pos_ms
                .saturating_add(now_ms().saturating_sub(self.anchor_time_ms))
        } else {
            self.anchor_pos_ms
        };
        if let Some(ref track) = self.active_track {
            if track.duration_ms > 0 {
                return base.min(track.duration_ms);
            }
        }
        base
    }

    async fn stop_children(&mut self) {
        if let Some(mut c) = self.child.take() {
            let _ = c.kill().await;
            let _ = c.wait().await;
        }
        if let Some(mut h) = self.helper_child.take() {
            let _ = h.kill().await;
            let _ = h.wait().await;
        }
    }

    async fn spawn_playback(&mut self, track_id: &str, position_ms: u64) {
        self.stop_children().await;
        let url = build_stream_url(&self.hub_url, self.auth_token.as_deref(), track_id);
        let start_sec = format!("{:.3}", position_ms as f64 / 1000.0);

        match self.backend {
            AudioBackend::Mpv => {
                let mut cmd = Command::new("mpv");
                cmd.args([
                    "--no-video",
                    "--no-terminal",
                    &format!("--start={start_sec}"),
                    &format!("--volume={}", self.volume),
                    &url,
                ])
                .stdout(Stdio::null())
                .stderr(Stdio::null());
                match cmd.spawn() {
                    Ok(c) => self.child = Some(c),
                    Err(err) => warn!(error = %err, "failed to spawn mpv"),
                }
            }
            AudioBackend::Ffplay => {
                let mut cmd = Command::new("ffplay");
                cmd.args([
                    "-nodisp",
                    "-autoexit",
                    "-loglevel",
                    "quiet",
                    "-ss",
                    &start_sec,
                    "-volume",
                    &self.volume.to_string(),
                    &url,
                ])
                .stdout(Stdio::null())
                .stderr(Stdio::null());
                match cmd.spawn() {
                    Ok(c) => self.child = Some(c),
                    Err(err) => warn!(error = %err, "failed to spawn ffplay"),
                }
            }
            AudioBackend::FfmpegPwPlay => {
                let vol = format!("{:.2}", self.volume as f32 / 100.0);
                let mut ff = Command::new("ffmpeg");
                ff.args([
                    "-loglevel",
                    "quiet",
                    "-ss",
                    &start_sec,
                    "-i",
                    &url,
                    "-f",
                    "wav",
                    "-",
                ])
                .stdout(Stdio::piped())
                .stderr(Stdio::null());
                if let Ok(mut ff_child) = ff.spawn() {
                    if let Some(stdout) = ff_child.stdout.take() {
                        let std_stdout: Stdio = stdout.try_into().unwrap_or_else(|_| Stdio::null());
                        let mut pw = Command::new("pw-play");
                        pw.args(["--volume", &vol, "-"])
                            .stdin(std_stdout)
                            .stdout(Stdio::null())
                            .stderr(Stdio::null());
                        match pw.spawn() {
                            Ok(pw_child) => {
                                self.helper_child = Some(ff_child);
                                self.child = Some(pw_child);
                            }
                            Err(err) => {
                                warn!(error = %err, "failed to spawn pw-play");
                                let _ = ff_child.kill().await;
                            }
                        }
                    }
                } else {
                    warn!("failed to spawn ffmpeg");
                }
            }
        }
    }

    async fn apply(&mut self, directive: DeviceDirective) {
        match directive {
            DeviceDirective::Activate {
                track,
                position_ms,
                playing,
                volume,
            } => {
                self.volume = volume.min(100);
                self.anchor_pos_ms = position_ms;
                self.anchor_time_ms = now_ms();
                self.playing = playing;
                let id = track.id.clone();
                self.active_track = Some(*track);
                if playing {
                    self.spawn_playback(&id, position_ms).await;
                } else {
                    self.stop_children().await;
                }
            }
            DeviceDirective::Deactivate => {
                self.playing = false;
                self.stop_children().await;
            }
            DeviceDirective::Play { position_ms } => {
                self.anchor_pos_ms = position_ms;
                self.anchor_time_ms = now_ms();
                self.playing = true;
                if let Some(track) = self.active_track.clone() {
                    self.spawn_playback(&track.id, position_ms).await;
                }
            }
            DeviceDirective::Pause { position_ms } => {
                self.anchor_pos_ms = position_ms;
                self.anchor_time_ms = now_ms();
                self.playing = false;
                self.stop_children().await;
            }
            DeviceDirective::Seek { position_ms } => {
                self.anchor_pos_ms = position_ms;
                self.anchor_time_ms = now_ms();
                if self.playing {
                    if let Some(track) = self.active_track.clone() {
                        self.spawn_playback(&track.id, position_ms).await;
                    }
                }
            }
            DeviceDirective::SetVolume { volume } => {
                self.volume = volume.min(100);
                if self.playing {
                    let pos = self.current_position_ms();
                    self.anchor_pos_ms = pos;
                    self.anchor_time_ms = now_ms();
                    if let Some(track) = self.active_track.clone() {
                        self.spawn_playback(&track.id, pos).await;
                    }
                }
            }
        }
    }

    /// Returns true if the current track finished naturally.
    async fn poll_finished(&mut self) -> bool {
        if !self.playing {
            return false;
        }
        let Some(child) = self.child.as_mut() else {
            return false;
        };
        match child.try_wait() {
            Ok(Some(status)) => {
                self.child = None;
                if let Some(mut h) = self.helper_child.take() {
                    let _ = h.kill().await;
                    let _ = h.wait().await;
                }
                self.playing = false;
                status.success()
            }
            Ok(None) => false,
            Err(_) => false,
        }
    }
}

#[tokio::main]
async fn main() -> Result<()> {
    let _ = dotenvy::dotenv();
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| tracing_subscriber::EnvFilter::new("sarau_daemon=info")),
        )
        .init();

    let Some(backend) = AudioBackend::detect() else {
        anyhow::bail!(
            "No supported audio CLI backend found. Install one of: mpv, ffplay, or ffmpeg + pw-play."
        );
    };

    let hub_url = env::var("SARAU_HUB_URL").unwrap_or_else(|_| "http://127.0.0.1:4545".into());
    let auth_token = env::var("SARAU_AUTH_TOKEN")
        .ok()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty());
    let device_name = env::var("SARAU_DEVICE_NAME")
        .ok()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Sarau Daemon".into());
    let device_id = env::var("SARAU_DEVICE_ID")
        .ok()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| format!("daemon-{}", Uuid::new_v4().simple()));

    info!(
        hub = %hub_url,
        device_id = %device_id,
        device_name = %device_name,
        backend = backend.name(),
        "starting sarau-daemon"
    );

    let ws_url = build_ws_url(&hub_url, auth_token.as_deref());
    let mut player = PlayerProcess::new(backend, hub_url, auth_token);
    let mut backoff = Duration::from_secs(1);

    loop {
        match connect_async(&ws_url).await {
            Ok((socket, _)) => {
                backoff = Duration::from_secs(1);
                let (mut sink, mut stream) = socket.split();
                let (out_tx, mut out_rx) = mpsc::unbounded_channel::<ClientMessage>();

                let hello = ClientMessage::Hello {
                    protocol_version: PROTOCOL_VERSION,
                    device_id: device_id.clone(),
                    name: device_name.clone(),
                    kind: DeviceKind::Daemon,
                    capabilities: DeviceCapabilities {
                        can_play_audio: true,
                        can_control_volume: true,
                    },
                };
                let _ = out_tx.send(hello);

                let writer = tokio::spawn(async move {
                    while let Some(msg) = out_rx.recv().await {
                        if let Ok(json) = serde_json::to_string(&msg) {
                            if sink.send(Message::Text(json.into())).await.is_err() {
                                break;
                            }
                        }
                    }
                });

                let mut tick = interval(Duration::from_millis(500));
                let mut ticks_since_report: u32 = 0;

                loop {
                    tokio::select! {
                        frame = stream.next() => {
                            match frame {
                                Some(Ok(Message::Text(text))) => {
                                    if let Ok(ServerMessage::Directive { directive }) = serde_json::from_str::<ServerMessage>(&text) {
                                        player.apply(directive).await;
                                    }
                                }
                                Some(Ok(Message::Close(_))) | None => break,
                                Some(Err(err)) => {
                                    warn!(error = %err, "websocket read error");
                                    break;
                                }
                                _ => {}
                            }
                        }
                        _ = tick.tick() => {
                            if player.poll_finished().await {
                                let _ = out_tx.send(ClientMessage::Command {
                                    command: ClientCommand::Next { auto_advance: true },
                                });
                            }
                            ticks_since_report += 1;
                            if ticks_since_report >= 2 && player.playing {
                                ticks_since_report = 0;
                                if let Some(ref track) = player.active_track {
                                    let _ = out_tx.send(ClientMessage::Progress {
                                        track_id: track.id.clone(),
                                        position_ms: player.current_position_ms(),
                                    });
                                }
                            }
                        }
                    }
                }

                player.stop_children().await;
                writer.abort();
                info!("disconnected from hub, retrying...");
            }
            Err(err) => {
                warn!(error = %err, retry_secs = backoff.as_secs(), "failed to connect to hub");
            }
        }

        tokio::time::sleep(backoff).await;
        backoff = (backoff * 2).min(Duration::from_secs(10));
    }
}
