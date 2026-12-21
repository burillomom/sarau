use std::collections::HashMap;
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

use sarau_core::{
    ClientCommand, DeviceId, DeviceInfo, PersistedSession, ServerMessage, SessionCommand,
    SessionEngine, SessionError, SessionOutcome, SessionSnapshot, TrackId,
};
use tokio::sync::mpsc;
use tracing::{debug, warn};

use crate::store::SessionStore;

pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

pub struct SessionCoordinator {
    inner: Mutex<Inner>,
    store: SessionStore,
}

struct Inner {
    engine: SessionEngine,
    peers: HashMap<DeviceId, mpsc::UnboundedSender<ServerMessage>>,
    recorded_track_id: Option<TrackId>,
}

impl SessionCoordinator {
    pub fn new(initial: Option<PersistedSession>, store: SessionStore) -> Self {
        let now = now_ms();
        Self {
            inner: Mutex::new(Inner {
                engine: SessionEngine::new(initial, now),
                peers: HashMap::new(),
                recorded_track_id: None,
            }),
            store,
        }
    }

    pub fn connect_device(
        &self,
        info: DeviceInfo,
        tx: mpsc::UnboundedSender<ServerMessage>,
    ) -> SessionSnapshot {
        let now = now_ms();
        let id = info.id.clone();

        let (snapshot, outcome, persisted) = {
            let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
            inner.peers.insert(id, tx);
            let outcome = inner
                .engine
                .apply(SessionCommand::RegisterDevice(info), now)
                .unwrap_or_default();
            let snapshot = inner.engine.snapshot(now);
            let persisted = inner.engine.persisted(now);
            self.dispatch_locked(&mut inner, &outcome, &snapshot);
            (snapshot, outcome, persisted)
        };

        if outcome.broadcast_snapshot {
            self.persist(&persisted, now);
        }
        snapshot
    }

    pub fn disconnect_device(&self, device_id: &str) {
        let now = now_ms();
        let (outcome, persisted) = {
            let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
            inner.peers.remove(device_id);
            let outcome = inner
                .engine
                .apply(
                    SessionCommand::DisconnectDevice {
                        device_id: device_id.to_owned(),
                    },
                    now,
                )
                .unwrap_or_default();
            let snapshot = inner.engine.snapshot(now);
            let persisted = inner.engine.persisted(now);
            self.dispatch_locked(&mut inner, &outcome, &snapshot);
            (outcome, persisted)
        };

        if outcome.broadcast_snapshot {
            self.persist(&persisted, now);
        }
    }

    pub fn apply_command(&self, command: ClientCommand) -> Result<SessionSnapshot, SessionError> {
        let now = now_ms();
        let (snapshot, outcome, persisted) = {
            let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
            let outcome = inner.engine.apply(command.into(), now)?;
            let snapshot = inner.engine.snapshot(now);
            let persisted = inner.engine.persisted(now);
            self.dispatch_locked(&mut inner, &outcome, &snapshot);
            (snapshot, outcome, persisted)
        };

        if outcome.broadcast_snapshot {
            self.persist(&persisted, now);
        }
        Ok(snapshot)
    }

    pub fn report_progress(&self, device_id: DeviceId, track_id: TrackId, position_ms: u64) {
        let now = now_ms();
        let (outcome, persisted, auto_record) = {
            let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
            let outcome = inner
                .engine
                .apply(
                    SessionCommand::ReportProgress {
                        device_id: device_id.clone(),
                        track_id: track_id.clone(),
                        position_ms,
                    },
                    now,
                )
                .unwrap_or_default();
            let snapshot = inner.engine.snapshot(now);
            let persisted = inner.engine.persisted(now);
            self.dispatch_locked(&mut inner, &outcome, &snapshot);

            let mut auto_record = None;
            if let Some(track) = inner.engine.current_track().cloned() {
                if track.id == track_id
                    && snapshot.active_device_id.as_deref() == Some(device_id.as_str())
                {
                    if position_ms < 5_000
                        && inner.recorded_track_id.as_deref() == Some(track_id.as_str())
                    {
                        inner.recorded_track_id = None;
                    }
                    let threshold = if track.duration_ms > 0 {
                        (track.duration_ms / 2).min(240_000)
                    } else {
                        120_000
                    };
                    if track.duration_ms > 10_000
                        && position_ms >= threshold
                        && inner.recorded_track_id.as_deref() != Some(track_id.as_str())
                    {
                        inner.recorded_track_id = Some(track_id);
                        let dev = snapshot.devices.iter().find(|d| d.id == device_id).cloned();
                        auto_record = Some((track, position_ms, dev));
                    }
                }
            }
            (outcome, persisted, auto_record)
        };

        if let Some((track, listened_ms, dev)) = auto_record {
            if let Err(err) = self
                .store
                .record_play(&track, listened_ms, dev.as_ref(), now)
            {
                warn!(error = %err, "failed to record auto-tracked play");
            }
        }
        if outcome.broadcast_snapshot {
            self.persist(&persisted, now);
        }
    }

    pub fn tick_sleep_timer(&self) {
        let now = now_ms();
        let (outcome, persisted) = {
            let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
            let outcome = inner.engine.check_sleep_timer(now);
            if !outcome.broadcast_snapshot && outcome.directives.is_empty() {
                return;
            }
            let snapshot = inner.engine.snapshot(now);
            let persisted = inner.engine.persisted(now);
            self.dispatch_locked(&mut inner, &outcome, &snapshot);
            (outcome, persisted)
        };
        if outcome.broadcast_snapshot {
            self.persist(&persisted, now);
        }
    }

    pub fn radio_seed_if_low(&self) -> Option<(sarau_core::Track, Vec<TrackId>)> {
        let inner = self.inner.lock().expect("coordinator mutex poisoned");
        inner.engine.radio_seed_if_low()
    }

    pub fn touch_device(&self, device_id: &str) {
        let now = now_ms();
        let mut inner = self.inner.lock().expect("coordinator mutex poisoned");
        let _ = inner.engine.apply(
            SessionCommand::TouchDevice {
                device_id: device_id.to_owned(),
            },
            now,
        );
    }

    pub fn snapshot(&self) -> SessionSnapshot {
        let now = now_ms();
        let inner = self.inner.lock().expect("coordinator mutex poisoned");
        inner.engine.snapshot(now)
    }

    pub fn online_device_count(&self) -> usize {
        let inner = self.inner.lock().expect("coordinator mutex poisoned");
        inner.engine.online_device_count()
    }

    fn dispatch_locked(
        &self,
        inner: &mut Inner,
        outcome: &SessionOutcome,
        snapshot: &SessionSnapshot,
    ) {
        for targeted in &outcome.directives {
            if let Some(tx) = inner.peers.get(&targeted.device_id) {
                let msg = ServerMessage::Directive {
                    directive: targeted.directive.clone(),
                };
                if tx.send(msg).is_err() {
                    debug!(device_id = %targeted.device_id, "failed to send directive to closed peer");
                }
            }
        }

        if outcome.broadcast_snapshot {
            let state_msg = ServerMessage::State {
                snapshot: snapshot.clone(),
            };
            inner
                .peers
                .retain(|_, tx| tx.send(state_msg.clone()).is_ok());
        }
    }

    fn persist(&self, session: &PersistedSession, now: u64) {
        if let Err(err) = self.store.save_session(session, now) {
            warn!(error = %err, "failed to persist session snapshot");
        }
    }
}
