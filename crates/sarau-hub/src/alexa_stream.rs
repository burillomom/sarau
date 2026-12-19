use std::io;
use std::pin::Pin;
use std::process::Stdio;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::task::{Context, Poll};
use std::time::Duration;

use anyhow::{Context as AnyhowContext, Result};
use axum::body::Body;
use axum::body::Bytes;
use futures_util::Stream;
use sarau_core::{ClientCommand, DeviceId, OpenSubsonicClient, PlaybackStatus};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWriteExt};
use tokio::process::{Child, ChildStdout, Command};
use tokio::sync::watch;
use tokio::time::Instant;
use tracing::{debug, info, warn};

use crate::coordinator::SessionCoordinator;

const SAMPLE_RATE: u32 = 44_100;
const CHANNELS: u32 = 2;
const BYTES_PER_SAMPLE: usize = 2;
const FRAME_MS: u64 = 20;
const FRAME_BYTES: usize = (SAMPLE_RATE as usize * CHANNELS as usize * BYTES_PER_SAMPLE) / 50;
const PRIME_FRAMES: usize = 30;
const IDLE_SILENCE_CLOSE_MS: u64 = 90_000;
const ENDED_SILENCE_CLOSE_MS: u64 = 1_000;
const INTRO_SNAP_THRESHOLD_MS: u64 = 2_500;
const PROGRESS_INTERVAL_FRAMES: u64 = 50;
const MAX_LAG_MS: u64 = 200;

#[derive(Debug, Clone, Default)]
pub struct LivePlaybackState {
    pub revision: u64,
    pub device_id: DeviceId,
    pub track_id: Option<String>,
    pub position_ms: u64,
    pub playing: bool,
    pub closed: bool,
}

pub struct LiveStreamHub {
    state_tx: watch::Sender<LivePlaybackState>,
    issued_gen: AtomicU64,
    active_gen: AtomicU64,
    connected: AtomicBool,
}

impl Default for LiveStreamHub {
    fn default() -> Self {
        Self::new()
    }
}

impl LiveStreamHub {
    pub fn new() -> Self {
        let (state_tx, _) = watch::channel(LivePlaybackState::default());
        Self {
            state_tx,
            issued_gen: AtomicU64::new(0),
            active_gen: AtomicU64::new(0),
            connected: AtomicBool::new(false),
        }
    }

    pub fn is_connected(&self) -> bool {
        self.connected.load(Ordering::Relaxed)
    }

    pub fn next_generation(&self) -> u64 {
        self.issued_gen.fetch_add(1, Ordering::Relaxed) + 1
    }

    pub fn current_state(&self) -> LivePlaybackState {
        self.state_tx.borrow().clone()
    }

    pub fn set_playing(&self, device_id: DeviceId, track_id: String, position_ms: u64) {
        self.state_tx.send_modify(|s| {
            s.revision = s.revision.wrapping_add(1);
            s.device_id = device_id;
            s.track_id = Some(track_id);
            s.position_ms = position_ms;
            s.playing = true;
            s.closed = false;
        });
    }

    pub fn resume(&self, position_ms: u64) {
        self.state_tx.send_modify(|s| {
            if s.track_id.is_some() {
                s.revision = s.revision.wrapping_add(1);
                s.position_ms = position_ms;
                s.playing = true;
                s.closed = false;
            }
        });
    }

    pub fn set_paused(&self, position_ms: u64) {
        self.state_tx.send_modify(|s| {
            s.revision = s.revision.wrapping_add(1);
            s.position_ms = position_ms;
            s.playing = false;
        });
    }

    pub fn set_seek(&self, position_ms: u64) {
        self.state_tx.send_modify(|s| {
            s.revision = s.revision.wrapping_add(1);
            s.position_ms = position_ms;
        });
    }

    pub fn close_stream(&self) {
        self.active_gen.fetch_add(1, Ordering::Relaxed);
        self.connected.store(false, Ordering::Relaxed);
        self.state_tx.send_modify(|s| {
            s.revision = s.revision.wrapping_add(1);
            s.playing = false;
            s.closed = true;
        });
    }

    pub fn open_stream(
        self: &Arc<Self>,
        gen: u64,
        subsonic: OpenSubsonicClient,
        coordinator: Arc<SessionCoordinator>,
    ) -> Result<Body> {
        self.active_gen.store(gen, Ordering::Relaxed);
        self.connected.store(true, Ordering::Relaxed);

        let mut encoder = Command::new("ffmpeg")
            .args([
                "-hide_banner",
                "-loglevel",
                "error",
                "-f",
                "s16le",
                "-ar",
                "44100",
                "-ac",
                "2",
                "-i",
                "pipe:0",
                "-c:a",
                "libmp3lame",
                "-b:a",
                "192k",
                "-write_xing",
                "0",
                "-flush_packets",
                "1",
                "-f",
                "mp3",
                "pipe:1",
            ])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .kill_on_drop(true)
            .spawn()
            .context("failed to spawn ffmpeg MP3 live encoder")?;

        let encoder_stdin = encoder
            .stdin
            .take()
            .context("ffmpeg encoder stdin unavailable")?;
        let encoder_stdout = encoder
            .stdout
            .take()
            .context("ffmpeg encoder stdout unavailable")?;

        let stream_dropped = Arc::new(AtomicBool::new(false));
        let watch_rx = self.state_tx.subscribe();

        info!(gen, "opened Alexa live MP3 stream");

        let hub = Arc::clone(self);
        let dropped_flag = Arc::clone(&stream_dropped);
        tokio::spawn(async move {
            run_pcm_feeder(
                hub,
                gen,
                subsonic,
                coordinator,
                encoder_stdin,
                watch_rx,
                dropped_flag,
            )
            .await;
            info!(gen, "closed Alexa live MP3 feeder");
        });

        let stream = LiveMp3Stream {
            stdout: encoder_stdout,
            _encoder: encoder,
            buf: vec![0u8; 4096],
            _guard: LiveStreamGuard {
                hub: Arc::clone(self),
                gen,
                dropped: stream_dropped,
            },
        };

        Ok(Body::from_stream(stream))
    }
}

struct LiveStreamGuard {
    hub: Arc<LiveStreamHub>,
    gen: u64,
    dropped: Arc<AtomicBool>,
}

impl Drop for LiveStreamGuard {
    fn drop(&mut self) {
        self.dropped.store(true, Ordering::Relaxed);
        if self.hub.active_gen.load(Ordering::Relaxed) == self.gen {
            self.hub.connected.store(false, Ordering::Relaxed);
        }
        debug!(gen = self.gen, "Alexa live HTTP response dropped");
    }
}

struct LiveMp3Stream {
    stdout: ChildStdout,
    _encoder: Child,
    buf: Vec<u8>,
    _guard: LiveStreamGuard,
}

impl Stream for LiveMp3Stream {
    type Item = Result<Bytes, io::Error>;

    fn poll_next(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<Option<Self::Item>> {
        let this = &mut *self;
        let mut read_buf = tokio::io::ReadBuf::new(&mut this.buf);
        match Pin::new(&mut this.stdout).poll_read(cx, &mut read_buf) {
            Poll::Ready(Ok(())) => {
                let filled = read_buf.filled();
                if filled.is_empty() {
                    Poll::Ready(None)
                } else {
                    Poll::Ready(Some(Ok(Bytes::copy_from_slice(filled))))
                }
            }
            Poll::Ready(Err(err)) => Poll::Ready(Some(Err(err))),
            Poll::Pending => Poll::Pending,
        }
    }
}

fn spawn_track_decoder(url: &str, position_ms: u64) -> Result<(Child, ChildStdout)> {
    let mut cmd = Command::new("ffmpeg");
    cmd.args([
        "-hide_banner",
        "-loglevel",
        "error",
        "-reconnect",
        "1",
        "-reconnect_streamed",
        "1",
        "-reconnect_delay_max",
        "2",
    ]);
    if position_ms >= INTRO_SNAP_THRESHOLD_MS {
        let pos_secs = format!("{:.2}", position_ms as f64 / 1000.0);
        cmd.args(["-ss", &pos_secs]);
    }
    cmd.args([
        "-i", url, "-vn", "-f", "s16le", "-ar", "44100", "-ac", "2", "pipe:1",
    ]);
    cmd.stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .kill_on_drop(true);

    let mut child = cmd
        .spawn()
        .context("failed to spawn ffmpeg track decoder")?;
    let stdout = child
        .stdout
        .take()
        .context("ffmpeg decoder stdout unavailable")?;
    Ok((child, stdout))
}

async fn run_pcm_feeder(
    hub: Arc<LiveStreamHub>,
    gen: u64,
    subsonic: OpenSubsonicClient,
    coordinator: Arc<SessionCoordinator>,
    mut encoder_stdin: tokio::process::ChildStdin,
    mut watch_rx: watch::Receiver<LivePlaybackState>,
    stream_dropped: Arc<AtomicBool>,
) {
    let silence = vec![0u8; FRAME_BYTES];
    let mut frame_buf = vec![0u8; FRAME_BYTES];

    let mut decoder: Option<(Child, ChildStdout)> = None;
    let mut loaded_revision: u64 = u64::MAX;
    let mut loaded_track_id: Option<String> = None;
    let mut loaded_device_id: String = String::new();
    let mut loaded_base_pos_ms: u64 = 0;
    let mut fed_frames: u64 = 0;

    let mut prime_remaining = PRIME_FRAMES;
    let mut idle_silence_ms: u64 = 0;
    let mut ended_countdown_ms: Option<u64> = None;
    let mut next_tick = Instant::now();

    loop {
        if stream_dropped.load(Ordering::Relaxed) || hub.active_gen.load(Ordering::Relaxed) != gen {
            break;
        }

        let state = watch_rx.borrow_and_update().clone();
        if state.closed {
            break;
        }

        if let Some(remaining) = ended_countdown_ms {
            if state.playing && state.revision != loaded_revision {
                ended_countdown_ms = None;
            } else {
                if encoder_stdin.write_all(&silence).await.is_err() {
                    break;
                }
                if remaining <= FRAME_MS {
                    break;
                }
                ended_countdown_ms = Some(remaining - FRAME_MS);
                pace_frame(&mut prime_remaining, &mut next_tick).await;
                continue;
            }
        }

        if !state.playing || state.track_id.is_none() {
            if decoder.is_some() {
                decoder = None;
            }
            if encoder_stdin.write_all(&silence).await.is_err() {
                break;
            }
            idle_silence_ms += FRAME_MS;
            if idle_silence_ms >= IDLE_SILENCE_CLOSE_MS {
                info!(gen, "closing idle paused Alexa live stream");
                break;
            }
            pace_frame(&mut prime_remaining, &mut next_tick).await;
            continue;
        }

        idle_silence_ms = 0;
        let track_id = state.track_id.clone().unwrap();

        if state.revision != loaded_revision {
            // Instant swap: drop old decoder immediately and spawn the new one.
            decoder = None;
            loaded_revision = state.revision;
            loaded_track_id = Some(track_id.clone());
            loaded_device_id = state.device_id.clone();
            loaded_base_pos_ms = state.position_ms;
            fed_frames = 0;

            match subsonic.stream_url(&track_id) {
                Ok(url) => match spawn_track_decoder(url.as_str(), state.position_ms) {
                    Ok(pair) => {
                        info!(gen, %track_id, pos_ms = state.position_ms, "live stream switched track");
                        decoder = Some(pair);
                    }
                    Err(err) => {
                        warn!(gen, %track_id, error = %err, "failed to spawn live decoder");
                    }
                },
                Err(err) => {
                    warn!(gen, %track_id, error = %err, "failed to build Navidrome stream URL");
                }
            }
        }

        let Some((_, stdout)) = decoder.as_mut() else {
            if encoder_stdin.write_all(&silence).await.is_err() {
                break;
            }
            pace_frame(&mut prime_remaining, &mut next_tick).await;
            continue;
        };

        let mut filled = 0usize;
        let mut interrupted = false;
        let mut eof = false;

        while filled < FRAME_BYTES {
            tokio::select! {
                changed = watch_rx.changed() => {
                    if changed.is_ok() {
                        interrupted = true;
                        break;
                    }
                }
                res = stdout.read(&mut frame_buf[filled..FRAME_BYTES]) => {
                    match res {
                        Ok(0) => {
                            eof = true;
                            break;
                        }
                        Ok(n) => {
                            filled += n;
                        }
                        Err(err) => {
                            warn!(gen, error = %err, "live decoder read error");
                            eof = true;
                            break;
                        }
                    }
                }
            }
        }

        if interrupted {
            continue;
        }

        if filled > 0 {
            if filled < FRAME_BYTES {
                frame_buf[filled..FRAME_BYTES].fill(0);
            }
            if encoder_stdin.write_all(&frame_buf).await.is_err() {
                break;
            }
            fed_frames += 1;
            if fed_frames % PROGRESS_INTERVAL_FRAMES == 0 {
                if let Some(ref tid) = loaded_track_id {
                    let pos = loaded_base_pos_ms + fed_frames * FRAME_MS;
                    coordinator.report_progress(loaded_device_id.clone(), tid.clone(), pos);
                }
            }
        }

        if eof {
            decoder = None;
            let next_result = coordinator.apply_command(ClientCommand::Next { auto_advance: true });
            match next_result {
                Ok(snap) if snap.status == PlaybackStatus::Playing => {
                    if let Some(next_track) = snap.current_index.and_then(|i| snap.queue.get(i)) {
                        let dev_id = snap
                            .active_device_id
                            .unwrap_or_else(|| loaded_device_id.clone());
                        hub.set_playing(dev_id, next_track.id.clone(), 0);
                        continue;
                    }
                }
                _ => {}
            }
            ended_countdown_ms = Some(ENDED_SILENCE_CLOSE_MS);
        }

        pace_frame(&mut prime_remaining, &mut next_tick).await;
    }

    drop(decoder);
    let _ = encoder_stdin.shutdown().await;
    if hub.active_gen.load(Ordering::Relaxed) == gen {
        hub.connected.store(false, Ordering::Relaxed);
    }
}

async fn pace_frame(prime_remaining: &mut usize, next_tick: &mut Instant) {
    if *prime_remaining > 0 {
        *prime_remaining -= 1;
        *next_tick = Instant::now();
        return;
    }
    *next_tick += Duration::from_millis(FRAME_MS);
    let now = Instant::now();
    if *next_tick > now {
        tokio::time::sleep_until(*next_tick).await;
    } else if now.duration_since(*next_tick) > Duration::from_millis(MAX_LAG_MS) {
        *next_tick = now;
    }
}
