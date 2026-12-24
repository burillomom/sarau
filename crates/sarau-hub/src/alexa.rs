use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use anyhow::Result;
use hmac::{Hmac, Mac};
use sarau_core::{
    ClientCommand, DeviceCapabilities, DeviceDirective, DeviceId, DeviceInfo, DeviceKind,
    PlaybackStatus, RepeatMode, ServerMessage, SessionSnapshot, Track,
};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::Sha256;
use tokio::sync::{mpsc, Notify};
use tracing::{debug, info, warn};

use crate::alexa_remote::{AlexaEchoDevice, AlexaRemoteClient, AlexaRemoteConfig};
use crate::alexa_stream::LiveStreamHub;
use crate::coordinator::{now_ms, SessionCoordinator};
use crate::store::SessionStore;

pub const ALEXA_DEVICE_ID: &str = "alexa-primary";
pub const ALEXA_REMOTE_SETTINGS_KEY: &str = crate::alexa_remote::ALEXA_REMOTE_SETTINGS_KEY;
const SIGNED_URL_TTL_SECS: u64 = 6 * 3600;
const SILENT_WAKE_WINDOW_MS: u64 = 15_000;
const COALESCE_DELAY_MS: u64 = 250;
const VOLUME_RETRY_BACKOFF_MS: u64 = 3_000;
const WAKE_RETRY_BACKOFF_MS: u64 = 3_500;
const INTRO_SNAP_THRESHOLD_MS: u64 = 6_000;

#[derive(Default)]
struct PendingEchoOps {
    wake: bool,
    volume: Option<u8>,
}

struct EchoDispatchQueue {
    pending: Mutex<PendingEchoOps>,
    notify: Notify,
    closed: AtomicBool,
}

impl EchoDispatchQueue {
    fn new() -> Self {
        Self {
            pending: Mutex::new(PendingEchoOps::default()),
            notify: Notify::new(),
            closed: AtomicBool::new(false),
        }
    }

    fn enqueue_wake(&self) {
        if let Ok(mut pending) = self.pending.lock() {
            pending.wake = true;
        }
        self.notify.notify_one();
    }

    fn enqueue_volume(&self, volume: u8) {
        if let Ok(mut pending) = self.pending.lock() {
            pending.volume = Some(volume);
        }
        self.notify.notify_one();
    }

    fn take(&self) -> (Option<u8>, bool) {
        if let Ok(mut pending) = self.pending.lock() {
            (pending.volume.take(), std::mem::take(&mut pending.wake))
        } else {
            (None, false)
        }
    }

    fn has_pending(&self) -> bool {
        self.pending
            .lock()
            .map(|p| p.volume.is_some() || p.wake)
            .unwrap_or(false)
    }

    fn close(&self) {
        self.closed.store(true, Ordering::Relaxed);
        self.notify.notify_one();
    }

    fn is_closed(&self) -> bool {
        self.closed.load(Ordering::Relaxed)
    }
}

fn is_rate_limited(err: &anyhow::Error) -> bool {
    err.to_string().contains("429")
}

type HmacSha256 = Hmac<Sha256>;

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

pub fn echo_device_id(serial: &str) -> DeviceId {
    format!("alexa:{serial}")
}

pub fn sign_resource(secret: &str, kind: &str, id: &str, exp_secs: u64) -> String {
    let mut mac =
        HmacSha256::new_from_slice(secret.as_bytes()).expect("HMAC accepts keys of any length");
    let payload = format!("{kind}:{id}:{exp_secs}");
    mac.update(payload.as_bytes());
    hex::encode(mac.finalize().into_bytes())
}

pub fn verify_signature(
    secret: &str,
    kind: &str,
    id: &str,
    exp_secs: u64,
    sig_hex: &str,
    current_secs: u64,
) -> bool {
    if exp_secs < current_secs {
        return false;
    }
    let Ok(provided) = hex::decode(sig_hex) else {
        return false;
    };
    let mut mac =
        HmacSha256::new_from_slice(secret.as_bytes()).expect("HMAC accepts keys of any length");
    let payload = format!("{kind}:{id}:{exp_secs}");
    mac.update(payload.as_bytes());
    mac.verify_slice(&provided).is_ok()
}

pub fn sign_stream(secret: &str, track_id: &str, offset_secs: u64, exp_secs: u64) -> String {
    let mut mac =
        HmacSha256::new_from_slice(secret.as_bytes()).expect("HMAC accepts keys of any length");
    let payload = format!("stream:{track_id}:{offset_secs}:{exp_secs}");
    mac.update(payload.as_bytes());
    hex::encode(mac.finalize().into_bytes())
}

pub fn verify_stream_signature(
    secret: &str,
    track_id: &str,
    offset_secs: u64,
    exp_secs: u64,
    sig_hex: &str,
    current_secs: u64,
) -> bool {
    if exp_secs < current_secs {
        return false;
    }
    let Ok(provided) = hex::decode(sig_hex) else {
        return false;
    };
    let mut mac =
        HmacSha256::new_from_slice(secret.as_bytes()).expect("HMAC accepts keys of any length");
    let payload = format!("stream:{track_id}:{offset_secs}:{exp_secs}");
    mac.update(payload.as_bytes());
    mac.verify_slice(&provided).is_ok()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlexaRemoteStatus {
    pub alexa_enabled: bool,
    pub remote_connected: bool,
    pub has_refresh_token: bool,
    pub domain: Option<String>,
    pub locale: Option<String>,
    pub invocation: String,
    pub echoes: Vec<AlexaEchoDevice>,
}

pub struct AlexaAdapter {
    pub enabled: bool,
    pub device_name: String,
    pub public_url: Option<String>,
    pub secret: String,
    pub live_stream: Arc<LiveStreamHub>,
    remote: RwLock<Option<Arc<AlexaRemoteClient>>>,
    echoes: RwLock<HashMap<DeviceId, AlexaEchoDevice>>,
    invocation: RwLock<String>,
    last_directive: Arc<Mutex<Option<DeviceDirective>>>,
    echo_workers: RwLock<HashMap<DeviceId, Arc<EchoDispatchQueue>>>,
    stream_offsets: Arc<Mutex<HashMap<String, u64>>>,
    last_remote_wake_ms: AtomicU64,
}

impl AlexaAdapter {
    pub fn new(
        enabled: bool,
        device_name: String,
        public_url: Option<String>,
        secret: String,
        default_invocation: String,
    ) -> Self {
        Self {
            enabled,
            device_name,
            public_url: public_url.map(|u| u.trim_end_matches('/').to_owned()),
            secret,
            live_stream: Arc::new(LiveStreamHub::new()),
            remote: RwLock::new(None),
            echoes: RwLock::new(HashMap::new()),
            invocation: RwLock::new(if default_invocation.trim().is_empty() {
                "sarau".into()
            } else {
                default_invocation.trim().to_owned()
            }),
            last_directive: Arc::new(Mutex::new(None)),
            echo_workers: RwLock::new(HashMap::new()),
            stream_offsets: Arc::new(Mutex::new(HashMap::new())),
            last_remote_wake_ms: AtomicU64::new(0),
        }
    }

    pub fn bootstrap(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        store: &SessionStore,
        env_remote: Option<AlexaRemoteConfig>,
    ) {
        if !self.enabled {
            return;
        }

        // Always start with the fallback virtual device so voice skill works immediately.
        self.register_fallback_device(coordinator);

        let saved_config = store
            .get_setting(ALEXA_REMOTE_SETTINGS_KEY)
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str::<AlexaRemoteConfig>(&raw).ok())
            .or(env_remote);

        if let Some(cfg) = saved_config {
            let adapter = Arc::clone(self);
            let coord = Arc::clone(coordinator);
            let store_clone = store.clone();
            tokio::spawn(async move {
                match adapter
                    .apply_remote_config(&coord, Some(store_clone), cfg)
                    .await
                {
                    Ok(devices) => {
                        info!(
                            count = devices.len(),
                            "alexa remote discovered Echo devices on boot"
                        );
                    }
                    Err(err) => {
                        warn!(error = %err, "alexa remote boot discovery failed; keeping fallback device");
                    }
                }
            });
        }
    }

    fn register_fallback_device(self: &Arc<Self>, coordinator: &Arc<SessionCoordinator>) {
        let now = now_ms();
        let info = DeviceInfo {
            id: ALEXA_DEVICE_ID.into(),
            name: self.device_name.clone(),
            kind: DeviceKind::Alexa,
            capabilities: DeviceCapabilities {
                can_play_audio: true,
                can_control_volume: false,
            },
            connected_at_ms: now,
            last_seen_ms: now,
        };
        let (tx, mut rx) = mpsc::unbounded_channel::<ServerMessage>();
        coordinator.connect_device(info, tx);

        let adapter = Arc::clone(self);
        tokio::spawn(async move {
            while let Some(msg) = rx.recv().await {
                if let ServerMessage::Directive { directive } = msg {
                    if let Ok(mut guard) = adapter.last_directive.lock() {
                        *guard = Some(directive.clone());
                    }
                    adapter.apply_local_live_directive(ALEXA_DEVICE_ID, &directive);
                }
            }
        });
    }

    fn register_echo_device(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        echo: AlexaEchoDevice,
        remote: Arc<AlexaRemoteClient>,
    ) {
        let dev_id = echo_device_id(&echo.serial);
        let now = now_ms();
        let info = DeviceInfo {
            id: dev_id.clone(),
            name: echo.name.clone(),
            kind: DeviceKind::Alexa,
            capabilities: DeviceCapabilities {
                can_play_audio: true,
                can_control_volume: true,
            },
            connected_at_ms: now,
            last_seen_ms: now,
        };

        let (tx, mut rx) = mpsc::unbounded_channel::<ServerMessage>();
        coordinator.connect_device(info, tx);

        let queue = Arc::new(EchoDispatchQueue::new());
        if let Ok(mut workers) = self.echo_workers.write() {
            if let Some(prev) = workers.insert(dev_id.clone(), Arc::clone(&queue)) {
                prev.close();
            }
        }

        // Serialized worker ONLY handles volume and cold wake (opening the live flow stream once).
        let worker_adapter = Arc::clone(self);
        let worker_echo = echo.clone();
        let worker_remote = Arc::clone(&remote);
        let worker_queue = Arc::clone(&queue);
        tokio::spawn(async move {
            loop {
                if !worker_queue.has_pending() {
                    worker_queue.notify.notified().await;
                }
                if worker_queue.is_closed() {
                    break;
                }

                tokio::time::sleep(Duration::from_millis(COALESCE_DELAY_MS)).await;
                if worker_queue.is_closed() {
                    break;
                }

                let (volume, wake) = worker_queue.take();

                if let Some(vol) = volume {
                    info!(echo = %worker_echo.name, volume = vol, "setting Echo volume");
                    match worker_remote.set_volume_fast(&worker_echo, vol).await {
                        Ok(()) => {}
                        Err(err) if is_rate_limited(&err) => {
                            warn!(echo = %worker_echo.name, "Echo volume rate-limited; retrying once");
                            tokio::time::sleep(Duration::from_millis(VOLUME_RETRY_BACKOFF_MS))
                                .await;
                            if let Err(err2) =
                                worker_remote.set_volume_fast(&worker_echo, vol).await
                            {
                                warn!(echo = %worker_echo.name, error = %err2, "failed to set Echo volume after retry");
                            }
                        }
                        Err(err) => {
                            warn!(echo = %worker_echo.name, error = %err, "failed to set Echo volume");
                        }
                    }
                }

                if wake && !worker_adapter.live_stream.is_connected() {
                    worker_adapter
                        .last_remote_wake_ms
                        .store(now_ms(), Ordering::Relaxed);
                    let remote_cfg = worker_remote.current_config();
                    let invocation = worker_adapter
                        .invocation
                        .read()
                        .ok()
                        .map(|g| g.clone())
                        .unwrap_or_else(|| "sarau".into());
                    let phrase = wake_phrase_for_locale(&remote_cfg.locale, &invocation);

                    for attempt in 0..3 {
                        if worker_adapter.live_stream.is_connected() || worker_queue.is_closed() {
                            break;
                        }
                        info!(echo = %worker_echo.name, %phrase, attempt, "sending cold alexa wake to open live stream");
                        match worker_remote.send_text_command(&worker_echo, &phrase).await {
                            Ok(()) => break,
                            Err(err) if is_rate_limited(&err) && attempt < 2 => {
                                warn!(echo = %worker_echo.name, attempt, "cold wake rate-limited; backing off");
                                tokio::time::sleep(Duration::from_millis(WAKE_RETRY_BACKOFF_MS))
                                    .await;
                            }
                            Err(err) => {
                                warn!(echo = %worker_echo.name, error = %err, "failed to wake Echo to open live stream");
                                break;
                            }
                        }
                    }
                }
            }
        });

        let adapter = Arc::clone(self);
        tokio::spawn(async move {
            while let Some(msg) = rx.recv().await {
                if let ServerMessage::Directive { directive } = msg {
                    if let Ok(mut guard) = adapter.last_directive.lock() {
                        *guard = Some(directive.clone());
                    }
                    adapter.handle_echo_directive(&dev_id, directive);
                }
            }
        });
    }

    fn close_all_echo_workers(&self) {
        if let Ok(mut workers) = self.echo_workers.write() {
            for (_, q) in workers.drain() {
                q.close();
            }
        }
    }

    fn apply_local_live_directive(&self, device_id: &str, directive: &DeviceDirective) {
        match directive {
            DeviceDirective::Activate {
                track,
                position_ms,
                playing,
                ..
            } => {
                if *playing {
                    let pos = if *position_ms < INTRO_SNAP_THRESHOLD_MS {
                        0
                    } else {
                        *position_ms
                    };
                    self.live_stream
                        .set_playing(device_id.to_owned(), track.id.clone(), pos);
                } else {
                    self.live_stream.set_paused(*position_ms);
                }
            }
            DeviceDirective::Play { position_ms } => {
                self.live_stream.resume(*position_ms);
            }
            DeviceDirective::Pause { position_ms } => {
                self.live_stream.set_paused(*position_ms);
            }
            DeviceDirective::Seek { position_ms } => {
                self.live_stream.set_seek(*position_ms);
            }
            DeviceDirective::Deactivate => {
                self.live_stream.close_stream();
            }
            DeviceDirective::SetVolume { .. } => {}
        }
    }

    fn handle_echo_directive(&self, device_id: &str, directive: DeviceDirective) {
        // Always update the local live MP3 stream immediately (zero Amazon API calls!).
        self.apply_local_live_directive(device_id, &directive);

        let Some(queue) = self
            .echo_workers
            .read()
            .ok()
            .and_then(|w| w.get(device_id).cloned())
        else {
            return;
        };

        match directive {
            DeviceDirective::Activate { playing: true, .. } | DeviceDirective::Play { .. } => {
                // Only wake the Echo over Amazon cloud if no live HTTP stream is currently open.
                if !self.live_stream.is_connected() {
                    queue.enqueue_wake();
                } else {
                    debug!(
                        device_id,
                        "handled play/track switch locally on open live stream"
                    );
                }
            }
            DeviceDirective::SetVolume { volume } => {
                queue.enqueue_volume(volume);
            }
            DeviceDirective::Pause { .. }
            | DeviceDirective::Seek { .. }
            | DeviceDirective::Deactivate
            | DeviceDirective::Activate { playing: false, .. } => {}
        }
    }

    pub async fn connect_remote(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        store: &SessionStore,
        config: AlexaRemoteConfig,
    ) -> Result<Vec<AlexaEchoDevice>> {
        let devices = self
            .apply_remote_config(coordinator, Some(store.clone()), config)
            .await?;
        let current_cfg = self
            .remote
            .read()
            .ok()
            .and_then(|g| g.clone())
            .map(|r| r.current_config());
        if let Some(cfg) = current_cfg {
            let serialized = serde_json::to_string(&cfg)?;
            store.set_setting(ALEXA_REMOTE_SETTINGS_KEY, &serialized)?;
        }
        Ok(devices)
    }

    async fn apply_remote_config(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        store: Option<SessionStore>,
        config: AlexaRemoteConfig,
    ) -> Result<Vec<AlexaEchoDevice>> {
        let invocation = config.invocation.clone();
        let mut client_inner = AlexaRemoteClient::new(config)?;
        if let Some(s) = store {
            client_inner = client_inner.with_store(s);
        }
        let client = Arc::new(client_inner);
        let devices = client.discover_devices().await?;

        if let Ok(mut inv) = self.invocation.write() {
            *inv = invocation;
        }

        // Remove previous Echo virtual devices and fallback if real Echoes were found.
        self.close_all_echo_workers();
        let old_ids: Vec<DeviceId> = self
            .echoes
            .read()
            .ok()
            .map(|g| g.keys().cloned().collect())
            .unwrap_or_default();
        for old_id in old_ids {
            coordinator.disconnect_device(&old_id);
        }

        if let Ok(mut remote_guard) = self.remote.write() {
            *remote_guard = Some(Arc::clone(&client));
        }

        if devices.is_empty() {
            self.register_fallback_device(coordinator);
            if let Ok(mut map) = self.echoes.write() {
                map.clear();
            }
            return Ok(devices);
        }

        coordinator.disconnect_device(ALEXA_DEVICE_ID);
        let mut new_map = HashMap::new();
        for echo in &devices {
            new_map.insert(echo_device_id(&echo.serial), echo.clone());
            self.register_echo_device(coordinator, echo.clone(), Arc::clone(&client));
        }
        if let Ok(mut map) = self.echoes.write() {
            *map = new_map;
        }

        Ok(devices)
    }

    pub async fn sync_remote(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        store: &SessionStore,
    ) -> Result<Vec<AlexaEchoDevice>> {
        let client = self
            .remote
            .read()
            .ok()
            .and_then(|g| g.clone())
            .ok_or_else(|| anyhow::anyhow!("Alexa Remote is not connected"))?;
        self.apply_remote_config(coordinator, Some(store.clone()), client.current_config())
            .await
    }

    pub fn disconnect_remote(
        self: &Arc<Self>,
        coordinator: &Arc<SessionCoordinator>,
        store: &SessionStore,
    ) -> Result<()> {
        let _ = store.delete_setting(ALEXA_REMOTE_SETTINGS_KEY);
        if let Ok(mut remote_guard) = self.remote.write() {
            *remote_guard = None;
        }
        self.close_all_echo_workers();
        self.live_stream.close_stream();
        let old_ids: Vec<DeviceId> = self
            .echoes
            .read()
            .ok()
            .map(|g| g.keys().cloned().collect())
            .unwrap_or_default();
        for old_id in old_ids {
            coordinator.disconnect_device(&old_id);
        }
        if let Ok(mut map) = self.echoes.write() {
            map.clear();
        }
        if self.enabled {
            self.register_fallback_device(coordinator);
        }
        Ok(())
    }

    pub fn remote_status(&self) -> AlexaRemoteStatus {
        let remote = self.remote.read().ok().and_then(|g| g.clone());
        let echoes = self
            .echoes
            .read()
            .ok()
            .map(|g| g.values().cloned().collect())
            .unwrap_or_default();
        let invocation = self
            .invocation
            .read()
            .ok()
            .map(|g| g.clone())
            .unwrap_or_else(|| "sarau".into());

        AlexaRemoteStatus {
            alexa_enabled: self.enabled,
            remote_connected: remote.is_some(),
            has_refresh_token: remote
                .as_ref()
                .map(|r| r.has_refresh_token())
                .unwrap_or(false),
            domain: remote.as_ref().map(|r| r.config.domain.clone()),
            locale: remote.as_ref().map(|r| r.config.locale.clone()),
            invocation,
            echoes,
        }
    }

    pub fn last_directive(&self) -> Option<DeviceDirective> {
        self.last_directive.lock().ok().and_then(|g| g.clone())
    }

    pub fn verify_stream(
        &self,
        track_id: &str,
        offset_secs: u64,
        exp_secs: u64,
        sig: &str,
    ) -> bool {
        verify_stream_signature(
            &self.secret,
            track_id,
            offset_secs,
            exp_secs,
            sig,
            now_secs(),
        )
    }

    pub fn verify_cover(&self, cover_id: &str, exp_secs: u64, sig: &str) -> bool {
        verify_signature(&self.secret, "cover", cover_id, exp_secs, sig, now_secs())
    }

    pub fn verify_live(&self, gen: u64, exp_secs: u64, sig: &str) -> bool {
        verify_signature(
            &self.secret,
            "live",
            &gen.to_string(),
            exp_secs,
            sig,
            now_secs(),
        )
    }

    pub fn signed_stream_url(&self, track_id: &str, offset_secs: u64) -> Option<String> {
        let base = self.public_url.as_deref()?;
        let exp = now_secs() + SIGNED_URL_TTL_SECS;
        let sig = sign_stream(&self.secret, track_id, offset_secs, exp);
        Some(format!(
            "{base}/stream/{track_id}?offset={offset_secs}&exp={exp}&sig={sig}"
        ))
    }

    pub fn signed_live_url(&self, gen: u64) -> Option<String> {
        let base = self.public_url.as_deref()?;
        let exp = now_secs() + SIGNED_URL_TTL_SECS;
        let sig = sign_resource(&self.secret, "live", &gen.to_string(), exp);
        Some(format!("{base}/live/{gen}.mp3?exp={exp}&sig={sig}"))
    }

    pub fn signed_cover_url(&self, cover_id: &str) -> Option<String> {
        let base = self.public_url.as_deref()?;
        let exp = now_secs() + SIGNED_URL_TTL_SECS;
        let sig = sign_resource(&self.secret, "cover", cover_id, exp);
        Some(format!("{base}/cover/{cover_id}?exp={exp}&sig={sig}"))
    }

    fn target_alexa_device_id(&self, coordinator: &SessionCoordinator) -> DeviceId {
        let snap = coordinator.snapshot();
        if let Some(ref active) = snap.active_device_id {
            if active == ALEXA_DEVICE_ID || active.starts_with("alexa:") {
                return active.clone();
            }
        }
        if let Ok(map) = self.echoes.read() {
            if let Some(first_id) = map.keys().next() {
                return first_id.clone();
            }
        }
        ALEXA_DEVICE_ID.into()
    }

    pub fn handle_skill_request(&self, coordinator: &SessionCoordinator, body: &Value) -> Value {
        let req = &body["request"];
        let req_type = req["type"].as_str().unwrap_or("");
        let req_locale = req["locale"].as_str().unwrap_or("en-US");
        let intent = req["intent"]["name"].as_str().unwrap_or("");
        let token = req["token"].as_str().unwrap_or("");
        let offset_ms = req["offsetInMilliseconds"].as_u64();

        info!(
            req_type,
            req_locale,
            intent,
            token,
            ?offset_ms,
            "alexa skill webhook received"
        );

        match req_type {
            "LaunchRequest" | "PlaybackController.PlayCommandIssued" => {
                self.play_current_or_prompt(coordinator, req_type == "LaunchRequest", req_locale)
            }
            "IntentRequest" => match intent {
                "PlayIntent" | "AMAZON.ResumeIntent" => {
                    self.play_current_or_prompt(coordinator, false, req_locale)
                }
                "AMAZON.PauseIntent" | "AMAZON.StopIntent" | "AMAZON.CancelIntent" => {
                    self.live_stream.close_stream();
                    let _ = coordinator.apply_command(ClientCommand::Pause);
                    response_with_directives(vec![stop_directive()], None, true)
                }
                "AMAZON.NextIntent" => self.advance_and_play(coordinator, false),
                "AMAZON.PreviousIntent" => self.previous_and_play(coordinator),
                "AMAZON.HelpIntent" => response_with_directives(
                    vec![],
                    Some(localized_speech(req_locale, SpeechKey::Help)),
                    false,
                ),
                _ => empty_response(),
            },
            "PlaybackController.PauseCommandIssued" => {
                self.live_stream.close_stream();
                let _ = coordinator.apply_command(ClientCommand::Pause);
                response_with_directives(vec![stop_directive()], None, true)
            }
            "PlaybackController.NextCommandIssued" => self.advance_and_play(coordinator, false),
            "PlaybackController.PreviousCommandIssued" => self.previous_and_play(coordinator),
            "AudioPlayer.PlaybackNearlyFinished"
            | "AudioPlayer.PlaybackFinished"
            | "AudioPlayer.PlaybackStarted"
            | "AudioPlayer.PlaybackStopped" => {
                if token.starts_with("live:") {
                    return empty_response();
                }
                match req_type {
                    "AudioPlayer.PlaybackNearlyFinished" => self.enqueue_next_response(coordinator),
                    "AudioPlayer.PlaybackFinished" => {
                        let _ =
                            coordinator.apply_command(ClientCommand::Next { auto_advance: true });
                        empty_response()
                    }
                    "AudioPlayer.PlaybackStarted" | "AudioPlayer.PlaybackStopped" => {
                        if let (Some(track_id), Some(pos)) = (req["token"].as_str(), offset_ms) {
                            let base_offset = self
                                .stream_offsets
                                .lock()
                                .ok()
                                .and_then(|m| m.get(track_id).copied())
                                .unwrap_or(0);
                            let dev_id = self.target_alexa_device_id(coordinator);
                            coordinator.report_progress(
                                dev_id,
                                track_id.to_owned(),
                                base_offset + pos,
                            );
                        }
                        empty_response()
                    }
                    _ => empty_response(),
                }
            }
            "AudioPlayer.PlaybackFailed" => {
                warn!(error = %req["error"], token, "alexa AudioPlayer playback failed");
                self.live_stream.close_stream();
                empty_response()
            }
            "SessionEndedRequest" => empty_response(),
            _ => empty_response(),
        }
    }

    fn play_current_or_prompt(
        &self,
        coordinator: &SessionCoordinator,
        with_speech: bool,
        locale: &str,
    ) -> Value {
        let target_id = self.target_alexa_device_id(coordinator);
        let snap = match coordinator.apply_command(ClientCommand::Handoff {
            target_device_id: target_id.clone(),
            start_playing: Some(true),
        }) {
            Ok(s) => s,
            Err(_) => {
                return response_with_directives(
                    vec![],
                    Some(localized_speech(locale, SpeechKey::NotRegistered)),
                    true,
                );
            }
        };

        let Some(track) = current_track(&snap) else {
            return response_with_directives(
                vec![],
                Some(localized_speech(locale, SpeechKey::EmptyQueue)),
                true,
            );
        };

        let start_pos = if snap.position_ms < INTRO_SNAP_THRESHOLD_MS {
            0
        } else {
            snap.position_ms
        };
        self.live_stream
            .set_playing(target_id, track.id.clone(), start_pos);

        let Some(directive) = self.build_live_directive(track) else {
            return response_with_directives(
                vec![],
                Some(localized_speech(locale, SpeechKey::MissingPublicUrl)),
                true,
            );
        };

        let woke_from_app = now_ms()
            .saturating_sub(self.last_remote_wake_ms.load(Ordering::Relaxed))
            < SILENT_WAKE_WINDOW_MS;
        let speech = if with_speech && !woke_from_app {
            Some(now_playing_speech(locale, &track.title, &track.artist))
        } else {
            None
        };
        response_with_directives(vec![directive], speech.as_deref(), true)
    }

    fn advance_and_play(&self, coordinator: &SessionCoordinator, auto_advance: bool) -> Value {
        let snap = match coordinator.apply_command(ClientCommand::Next { auto_advance }) {
            Ok(s) => s,
            Err(_) => {
                self.live_stream.close_stream();
                return response_with_directives(vec![stop_directive()], None, true);
            }
        };
        if snap.status == PlaybackStatus::Stopped {
            self.live_stream.close_stream();
            return response_with_directives(vec![stop_directive()], None, true);
        }
        let Some(track) = current_track(&snap) else {
            self.live_stream.close_stream();
            return response_with_directives(vec![stop_directive()], None, true);
        };
        let target_id = self.target_alexa_device_id(coordinator);
        self.live_stream.set_playing(target_id, track.id.clone(), 0);
        match self.build_live_directive(track) {
            Some(dir) => response_with_directives(vec![dir], None, true),
            None => response_with_directives(vec![stop_directive()], None, true),
        }
    }

    fn previous_and_play(&self, coordinator: &SessionCoordinator) -> Value {
        let snap = match coordinator.apply_command(ClientCommand::Previous) {
            Ok(s) => s,
            Err(_) => {
                self.live_stream.close_stream();
                return response_with_directives(vec![stop_directive()], None, true);
            }
        };
        let Some(track) = current_track(&snap) else {
            self.live_stream.close_stream();
            return response_with_directives(vec![stop_directive()], None, true);
        };
        let target_id = self.target_alexa_device_id(coordinator);
        let pos = if snap.position_ms < INTRO_SNAP_THRESHOLD_MS {
            0
        } else {
            snap.position_ms
        };
        self.live_stream
            .set_playing(target_id, track.id.clone(), pos);
        match self.build_live_directive(track) {
            Some(dir) => response_with_directives(vec![dir], None, true),
            None => response_with_directives(vec![stop_directive()], None, true),
        }
    }

    fn enqueue_next_response(&self, coordinator: &SessionCoordinator) -> Value {
        let snap = coordinator.snapshot();
        let Some(current_idx) = snap.current_index else {
            return empty_response();
        };
        let Some(current) = snap.queue.get(current_idx) else {
            return empty_response();
        };
        let next_idx = if snap.repeat == RepeatMode::One {
            Some(current_idx)
        } else if current_idx + 1 < snap.queue.len() {
            Some(current_idx + 1)
        } else if snap.repeat == RepeatMode::All && !snap.queue.is_empty() {
            Some(0)
        } else {
            None
        };

        let Some(next_track) = next_idx.and_then(|i| snap.queue.get(i)) else {
            return empty_response();
        };
        match self.build_play_directive(next_track, "ENQUEUE", Some(&current.id), 0) {
            Some(dir) => response_with_directives(vec![dir], None, true),
            None => empty_response(),
        }
    }

    fn build_live_directive(&self, track: &Track) -> Option<Value> {
        let gen = self.live_stream.next_generation();
        let live_url = self.signed_live_url(gen)?;
        let token = format!("live:{gen}");

        let mut metadata = json!({
            "title": track.title,
            "subtitle": track.artist
        });
        if let Some(cover_id) = track.cover_art_id.as_deref() {
            if let Some(cover_url) = self.signed_cover_url(cover_id) {
                metadata["art"] = json!({
                    "sources": [{ "url": cover_url }]
                });
            }
        }

        Some(json!({
            "type": "AudioPlayer.Play",
            "playBehavior": "REPLACE_ALL",
            "audioItem": {
                "stream": {
                    "url": live_url,
                    "token": token,
                    "offsetInMilliseconds": 0
                },
                "metadata": metadata
            }
        }))
    }

    fn build_play_directive(
        &self,
        track: &Track,
        play_behavior: &str,
        expected_previous_token: Option<&str>,
        offset_ms: u64,
    ) -> Option<Value> {
        let offset_secs = if offset_ms < INTRO_SNAP_THRESHOLD_MS {
            0
        } else {
            offset_ms / 1000
        };
        if let Ok(mut offsets) = self.stream_offsets.lock() {
            offsets.insert(track.id.clone(), offset_secs * 1000);
        }
        let stream_url = self.signed_stream_url(&track.id, offset_secs)?;
        let mut stream = json!({
            "url": stream_url,
            "token": track.id,
            "offsetInMilliseconds": 0
        });
        if let Some(prev) = expected_previous_token {
            stream["expectedPreviousToken"] = json!(prev);
        }

        let mut metadata = json!({
            "title": track.title,
            "subtitle": track.artist
        });
        if let Some(cover_id) = track.cover_art_id.as_deref() {
            if let Some(cover_url) = self.signed_cover_url(cover_id) {
                metadata["art"] = json!({
                    "sources": [{ "url": cover_url }]
                });
            }
        }

        Some(json!({
            "type": "AudioPlayer.Play",
            "playBehavior": play_behavior,
            "audioItem": {
                "stream": stream,
                "metadata": metadata
            }
        }))
    }
}

fn current_track(snapshot: &SessionSnapshot) -> Option<&Track> {
    snapshot.current_index.and_then(|i| snapshot.queue.get(i))
}

fn stop_directive() -> Value {
    json!({ "type": "AudioPlayer.Stop" })
}

fn empty_response() -> Value {
    json!({
        "version": "1.0",
        "response": {}
    })
}

fn response_with_directives(directives: Vec<Value>, speech: Option<&str>, end: bool) -> Value {
    let mut response = json!({
        "shouldEndSession": end
    });
    if !directives.is_empty() {
        response["directives"] = json!(directives);
    }
    if let Some(text) = speech {
        response["outputSpeech"] = json!({
            "type": "PlainText",
            "text": text
        });
    }
    json!({
        "version": "1.0",
        "response": response
    })
}

#[derive(Clone, Copy)]
enum SpeechKey {
    Help,
    NotRegistered,
    EmptyQueue,
    MissingPublicUrl,
}

pub(crate) fn wake_phrase_for_locale(locale: &str, invocation: &str) -> String {
    let lc = locale.trim().to_ascii_lowercase();
    let verb = if lc.starts_with("pt") || lc.starts_with("es") {
        "abrir"
    } else if lc.starts_with("fr") {
        "ouvre"
    } else if lc.starts_with("de") {
        "öffne"
    } else if lc.starts_with("it") {
        "apri"
    } else {
        "open"
    };
    format!("{verb} {invocation}")
}

fn localized_speech(locale: &str, key: SpeechKey) -> &'static str {
    let lc = locale.trim().to_ascii_lowercase();
    if lc.starts_with("pt") {
        match key {
            SpeechKey::Help => "Diga: tocar, próxima, anterior ou pausar. Você também pode controlar tudo direto pelo aplicativo Sarau.",
            SpeechKey::NotRegistered => "A Alexa não está registrada no Sarau Hub neste momento.",
            SpeechKey::EmptyQueue => "A fila do Sarau está vazia. Escolha uma música no app e peça para tocar na Alexa.",
            SpeechKey::MissingPublicUrl => "Configure SARAU_ALEXA_PUBLIC_URL no Sarau Hub para streaming na Alexa.",
        }
    } else if lc.starts_with("es") {
        match key {
            SpeechKey::Help => "Di: reproducir, siguiente, anterior o pausar. También puedes controlar todo desde la aplicación Sarau.",
            SpeechKey::NotRegistered => "Alexa no está registrada en Sarau Hub en este momento.",
            SpeechKey::EmptyQueue => "La cola de Sarau está vacía. Elige una canción en la app y pídele que la reproduzca en Alexa.",
            SpeechKey::MissingPublicUrl => "Configura SARAU_ALEXA_PUBLIC_URL en Sarau Hub para reproducir en Alexa.",
        }
    } else {
        match key {
            SpeechKey::Help => "Say: play, next, previous, or pause. You can also control playback directly from the Sarau app.",
            SpeechKey::NotRegistered => "Alexa is not registered with Sarau Hub right now.",
            SpeechKey::EmptyQueue => "The Sarau queue is empty. Pick a track in the app and send it to Alexa.",
            SpeechKey::MissingPublicUrl => "Set SARAU_ALEXA_PUBLIC_URL in Sarau Hub to stream to Alexa.",
        }
    }
}

fn now_playing_speech(locale: &str, title: &str, artist: &str) -> String {
    let lc = locale.trim().to_ascii_lowercase();
    if lc.starts_with("pt") {
        format!("Tocando {title} de {artist}.")
    } else if lc.starts_with("es") {
        format!("Reproduciendo {title} de {artist}.")
    } else {
        format!("Playing {title} by {artist}.")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hmac_signing_validates_and_rejects_tampering_or_expiry() {
        let secret = "super-secret-key";
        let sig = sign_resource(secret, "cover", "cov-9", 2_000);
        assert!(verify_signature(
            secret, "cover", "cov-9", 2_000, &sig, 1_500
        ));
        assert!(!verify_signature(
            secret, "cover", "cov-8", 2_000, &sig, 1_500
        ));
        assert!(!verify_signature(
            secret, "cover", "cov-9", 2_000, &sig, 2_500
        ));

        let live_sig = sign_resource(secret, "live", "42", 2_000);
        assert!(verify_signature(
            secret, "live", "42", 2_000, &live_sig, 1_500
        ));
        assert!(!verify_signature(
            secret, "live", "43", 2_000, &live_sig, 1_500
        ));
    }

    fn make_test_adapter() -> Arc<AlexaAdapter> {
        Arc::new(AlexaAdapter::new(
            true,
            "Echo Sala".into(),
            Some("https://example.com/sarau-alexa".into()),
            "test-secret".into(),
            "sarau".into(),
        ))
    }

    fn make_track(id: &str, title: &str) -> Track {
        Track {
            id: id.into(),
            title: title.into(),
            artist: "Artist".into(),
            artist_id: None,
            album: "Album".into(),
            album_id: None,
            duration_ms: 180_000,
            track_number: Some(1),
            disc_number: Some(1),
            year: Some(2024),
            cover_art_id: None,
            content_type: Some("audio/flac".into()),
            suffix: Some("flac".into()),
            bit_rate: Some(1000),
            bit_depth: None,
            sampling_rate: None,
            genre: None,
            genres: Vec::new(),
            starred: false,
        }
    }

    #[test]
    fn build_play_directive_snaps_small_offsets_to_zero() {
        let adapter = make_test_adapter();
        let track = make_track("t-intro", "Intro Track");
        let dir_small = adapter
            .build_play_directive(&track, "REPLACE_ALL", None, 4_200)
            .unwrap();
        let url_small = dir_small["audioItem"]["stream"]["url"].as_str().unwrap();
        assert!(url_small.contains("offset=0&"));

        let dir_mid = adapter
            .build_play_directive(&track, "REPLACE_ALL", None, 42_500)
            .unwrap();
        let url_mid = dir_mid["audioItem"]["stream"]["url"].as_str().unwrap();
        assert!(url_mid.contains("offset=42&"));
    }

    #[test]
    fn local_live_directives_update_state_without_closing_for_pause_or_seek() {
        let adapter = make_test_adapter();
        let t1 = make_track("t1", "Song 1");
        adapter.apply_local_live_directive(
            ALEXA_DEVICE_ID,
            &DeviceDirective::Activate {
                track: Box::new(t1),
                position_ms: 3_000,
                playing: true,
                volume: 80,
            },
        );
        let s1 = adapter.live_stream.current_state();
        assert!(s1.playing);
        assert!(!s1.closed);
        assert_eq!(s1.track_id.as_deref(), Some("t1"));
        assert_eq!(s1.position_ms, 0);

        adapter.apply_local_live_directive(
            ALEXA_DEVICE_ID,
            &DeviceDirective::Pause {
                position_ms: 15_000,
            },
        );
        let s2 = adapter.live_stream.current_state();
        assert!(!s2.playing);
        assert!(!s2.closed);
        assert_eq!(s2.position_ms, 15_000);

        adapter.apply_local_live_directive(
            ALEXA_DEVICE_ID,
            &DeviceDirective::Seek {
                position_ms: 60_000,
            },
        );
        let s3 = adapter.live_stream.current_state();
        assert_eq!(s3.position_ms, 60_000);
        assert!(!s3.closed);

        adapter.apply_local_live_directive(ALEXA_DEVICE_ID, &DeviceDirective::Deactivate);
        assert!(adapter.live_stream.current_state().closed);
    }

    #[test]
    fn wake_phrase_matches_locale() {
        assert_eq!(wake_phrase_for_locale("pt-BR", "sarau"), "abrir sarau");
        assert_eq!(wake_phrase_for_locale("es-ES", "sarau"), "abrir sarau");
        assert_eq!(wake_phrase_for_locale("en-US", "sarau"), "open sarau");
        assert_eq!(wake_phrase_for_locale("fr-FR", "sarau"), "ouvre sarau");
        assert_eq!(wake_phrase_for_locale("de-DE", "sarau"), "öffne sarau");
        assert_eq!(wake_phrase_for_locale("it-IT", "sarau"), "apri sarau");
    }
}
