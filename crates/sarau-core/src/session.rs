use std::collections::BTreeMap;

use rand::seq::SliceRandom;
use rand::SeedableRng;
use thiserror::Error;

use crate::domain::{
    DeviceId, DeviceInfo, PersistedSession, PlaybackStatus, RepeatMode, SessionSnapshot,
    SleepTimer, SleepTimerMode, Track, TrackId,
};
use crate::protocol::{ClientCommand, DeviceDirective};

const PREVIOUS_RESTART_THRESHOLD_MS: u64 = 3_000;
const PROGRESS_DRIFT_BROADCAST_THRESHOLD_MS: u64 = 2_000;

#[derive(Debug, Clone, PartialEq, Eq, Error)]
pub enum SessionError {
    #[error("device not found: {0}")]
    DeviceNotFound(DeviceId),
    #[error("device cannot play audio: {0}")]
    DeviceNotPlayable(DeviceId),
    #[error("no playable device available")]
    NoPlayableDevice,
    #[error("queue index out of bounds: {0}")]
    InvalidQueueIndex(usize),
    #[error("queue is empty")]
    QueueEmpty,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TargetedDirective {
    pub device_id: DeviceId,
    pub directive: DeviceDirective,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct SessionOutcome {
    pub directives: Vec<TargetedDirective>,
    pub broadcast_snapshot: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SessionCommand {
    RegisterDevice(DeviceInfo),
    DisconnectDevice {
        device_id: DeviceId,
    },
    TouchDevice {
        device_id: DeviceId,
    },
    SetQueueAndPlay {
        tracks: Vec<Track>,
        start_index: usize,
        target_device_id: Option<DeviceId>,
    },
    Handoff {
        target_device_id: DeviceId,
        start_playing: Option<bool>,
    },
    Play,
    Pause,
    TogglePlayPause,
    Seek {
        position_ms: u64,
    },
    Next {
        auto_advance: bool,
    },
    Previous,
    SetVolume {
        volume: u8,
    },
    SetRepeat {
        repeat: RepeatMode,
    },
    SetShuffle {
        enabled: bool,
        seed: Option<u64>,
    },
    AddToQueue {
        tracks: Vec<Track>,
    },
    PlayNext {
        tracks: Vec<Track>,
    },
    RemoveFromQueue {
        index: usize,
    },
    MoveQueueItem {
        from: usize,
        to: usize,
    },
    JumpToIndex {
        index: usize,
    },
    ClearQueue,
    SetRadio {
        enabled: bool,
    },
    SetSleepTimer {
        timer: Option<SleepTimer>,
    },
    ReportProgress {
        device_id: DeviceId,
        track_id: TrackId,
        position_ms: u64,
    },
}

impl From<ClientCommand> for SessionCommand {
    fn from(cmd: ClientCommand) -> Self {
        match cmd {
            ClientCommand::Play => Self::Play,
            ClientCommand::Pause => Self::Pause,
            ClientCommand::TogglePlayPause => Self::TogglePlayPause,
            ClientCommand::Seek { position_ms } => Self::Seek { position_ms },
            ClientCommand::Next { auto_advance } => Self::Next { auto_advance },
            ClientCommand::Previous => Self::Previous,
            ClientCommand::SetVolume { volume } => Self::SetVolume { volume },
            ClientCommand::SetRepeat { repeat } => Self::SetRepeat { repeat },
            ClientCommand::SetShuffle { enabled } => Self::SetShuffle {
                enabled,
                seed: None,
            },
            ClientCommand::Handoff {
                target_device_id,
                start_playing,
            } => Self::Handoff {
                target_device_id,
                start_playing,
            },
            ClientCommand::SetQueueAndPlay {
                tracks,
                start_index,
                target_device_id,
            } => Self::SetQueueAndPlay {
                tracks,
                start_index,
                target_device_id,
            },
            ClientCommand::AddToQueue { tracks } => Self::AddToQueue { tracks },
            ClientCommand::PlayNext { tracks } => Self::PlayNext { tracks },
            ClientCommand::RemoveFromQueue { index } => Self::RemoveFromQueue { index },
            ClientCommand::MoveQueueItem { from, to } => Self::MoveQueueItem { from, to },
            ClientCommand::JumpToIndex { index } => Self::JumpToIndex { index },
            ClientCommand::ClearQueue => Self::ClearQueue,
            ClientCommand::SetRadio { enabled } => Self::SetRadio { enabled },
            ClientCommand::SetSleepTimer { timer } => Self::SetSleepTimer { timer },
        }
    }
}

/// Authoritative playback session state machine for Sarau Connect.
///
/// All time-sensitive transitions accept an explicit `now_ms` so the engine
/// remains deterministic and easy to test without sleeping.
#[derive(Debug, Clone)]
pub struct SessionEngine {
    devices: BTreeMap<DeviceId, DeviceInfo>,
    status: PlaybackStatus,
    active_device_id: Option<DeviceId>,
    queue: Vec<Track>,
    original_queue: Vec<Track>,
    current_index: Option<usize>,
    anchor_position_ms: u64,
    anchor_time_ms: u64,
    volume: u8,
    shuffle: bool,
    repeat: RepeatMode,
    radio_enabled: bool,
    sleep_timer: Option<SleepTimer>,
    revision: u64,
}

impl SessionEngine {
    pub fn new(initial: Option<PersistedSession>, now_ms: u64) -> Self {
        let persisted = initial.unwrap_or_default();
        let current_index = persisted
            .current_index
            .filter(|&idx| idx < persisted.queue.len());
        let original_queue = if persisted.original_queue.is_empty() && !persisted.queue.is_empty() {
            persisted.queue.clone()
        } else {
            persisted.original_queue
        };
        let status = if current_index.is_some() {
            PlaybackStatus::Paused
        } else {
            PlaybackStatus::Stopped
        };

        Self {
            devices: BTreeMap::new(),
            status,
            active_device_id: None,
            queue: persisted.queue,
            original_queue,
            current_index,
            anchor_position_ms: persisted.position_ms,
            anchor_time_ms: now_ms,
            volume: persisted.volume.min(100),
            shuffle: persisted.shuffle,
            repeat: persisted.repeat,
            radio_enabled: persisted.radio_enabled,
            sleep_timer: None,
            revision: 1,
        }
    }

    pub fn current_track(&self) -> Option<&Track> {
        self.current_index.and_then(|idx| self.queue.get(idx))
    }

    pub fn effective_position_ms(&self, now_ms: u64) -> u64 {
        let base = if self.status == PlaybackStatus::Playing {
            self.anchor_position_ms
                .saturating_add(now_ms.saturating_sub(self.anchor_time_ms))
        } else {
            self.anchor_position_ms
        };
        self.clamp_to_current_duration(base)
    }

    pub fn snapshot(&self, now_ms: u64) -> SessionSnapshot {
        SessionSnapshot {
            revision: self.revision,
            status: self.status,
            active_device_id: self.active_device_id.clone(),
            devices: self.devices.values().cloned().collect(),
            queue: self.queue.clone(),
            current_index: self.current_index,
            position_ms: self.effective_position_ms(now_ms),
            updated_at_ms: now_ms,
            volume: self.volume,
            shuffle: self.shuffle,
            repeat: self.repeat,
            radio_enabled: self.radio_enabled,
            sleep_timer: self.sleep_timer.clone(),
        }
    }

    pub fn persisted(&self, now_ms: u64) -> PersistedSession {
        PersistedSession {
            queue: self.queue.clone(),
            original_queue: self.original_queue.clone(),
            current_index: self.current_index,
            position_ms: self.effective_position_ms(now_ms),
            repeat: self.repeat,
            shuffle: self.shuffle,
            volume: self.volume,
            radio_enabled: self.radio_enabled,
        }
    }

    pub fn check_sleep_timer(&mut self, now_ms: u64) -> SessionOutcome {
        let expired = self.sleep_timer.as_ref().is_some_and(|t| {
            t.mode == SleepTimerMode::AfterMs && t.ends_at_ms.is_some_and(|end| now_ms >= end)
        });
        if !expired {
            return SessionOutcome::default();
        }
        self.sleep_timer = None;
        if self.status == PlaybackStatus::Playing {
            self.pause(now_ms)
        } else {
            self.bump_revision(now_ms);
            SessionOutcome {
                directives: Vec::new(),
                broadcast_snapshot: true,
            }
        }
    }

    pub fn radio_seed_if_low(&self) -> Option<(Track, Vec<TrackId>)> {
        if !self.radio_enabled || self.repeat != RepeatMode::Off || self.queue.is_empty() {
            return None;
        }
        let curr = self.current_index?;
        let remaining = self.queue.len().saturating_sub(curr + 1);
        if remaining > 1 {
            return None;
        }
        let seed = self.queue.last()?.clone();
        let existing_ids = self.queue.iter().map(|t| t.id.clone()).collect();
        Some((seed, existing_ids))
    }

    pub fn online_device_count(&self) -> usize {
        self.devices.len()
    }

    pub fn apply(
        &mut self,
        cmd: SessionCommand,
        now_ms: u64,
    ) -> Result<SessionOutcome, SessionError> {
        match cmd {
            SessionCommand::RegisterDevice(info) => Ok(self.register_device(info, now_ms)),
            SessionCommand::DisconnectDevice { device_id } => {
                Ok(self.disconnect_device(&device_id, now_ms))
            }
            SessionCommand::TouchDevice { device_id } => {
                if let Some(dev) = self.devices.get_mut(&device_id) {
                    dev.last_seen_ms = now_ms;
                }
                Ok(SessionOutcome::default())
            }
            SessionCommand::SetQueueAndPlay {
                tracks,
                start_index,
                target_device_id,
            } => self.set_queue_and_play(tracks, start_index, target_device_id, now_ms),
            SessionCommand::Handoff {
                target_device_id,
                start_playing,
            } => self.handoff(&target_device_id, start_playing, now_ms),
            SessionCommand::Play => self.play(now_ms),
            SessionCommand::Pause => Ok(self.pause(now_ms)),
            SessionCommand::TogglePlayPause => {
                if self.status == PlaybackStatus::Playing {
                    Ok(self.pause(now_ms))
                } else {
                    self.play(now_ms)
                }
            }
            SessionCommand::Seek { position_ms } => Ok(self.seek(position_ms, now_ms)),
            SessionCommand::Next { auto_advance } => Ok(self.next(auto_advance, now_ms)),
            SessionCommand::Previous => Ok(self.previous(now_ms)),
            SessionCommand::SetVolume { volume } => Ok(self.set_volume(volume, now_ms)),
            SessionCommand::SetRepeat { repeat } => {
                self.repeat = repeat;
                self.bump_revision(now_ms);
                Ok(SessionOutcome {
                    directives: Vec::new(),
                    broadcast_snapshot: true,
                })
            }
            SessionCommand::SetShuffle { enabled, seed } => {
                Ok(self.set_shuffle(enabled, seed, now_ms))
            }
            SessionCommand::AddToQueue { tracks } => Ok(self.add_to_queue(tracks, now_ms)),
            SessionCommand::PlayNext { tracks } => Ok(self.play_next(tracks, now_ms)),
            SessionCommand::RemoveFromQueue { index } => self.remove_from_queue(index, now_ms),
            SessionCommand::MoveQueueItem { from, to } => self.move_queue_item(from, to, now_ms),
            SessionCommand::JumpToIndex { index } => self.jump_to_index(index, now_ms),
            SessionCommand::ClearQueue => Ok(self.clear_queue(now_ms)),
            SessionCommand::SetRadio { enabled } => {
                self.radio_enabled = enabled;
                self.bump_revision(now_ms);
                Ok(SessionOutcome {
                    directives: Vec::new(),
                    broadcast_snapshot: true,
                })
            }
            SessionCommand::SetSleepTimer { timer } => {
                let normalized = timer.map(|mut t| {
                    if t.mode == SleepTimerMode::EndOfAlbum && t.target_album_id.is_none() {
                        t.target_album_id = self
                            .current_track()
                            .and_then(|track| track.album_id.clone());
                    }
                    t
                });
                self.sleep_timer = normalized;
                self.bump_revision(now_ms);
                Ok(SessionOutcome {
                    directives: Vec::new(),
                    broadcast_snapshot: true,
                })
            }
            SessionCommand::ReportProgress {
                device_id,
                track_id,
                position_ms,
            } => Ok(self.report_progress(&device_id, &track_id, position_ms, now_ms)),
        }
    }

    fn register_device(&mut self, mut info: DeviceInfo, now_ms: u64) -> SessionOutcome {
        info.last_seen_ms = now_ms;
        if info.connected_at_ms == 0 {
            info.connected_at_ms = now_ms;
        }
        let id = info.id.clone();
        let can_play = info.capabilities.can_play_audio;
        self.devices.insert(id.clone(), info);

        if self.active_device_id.is_none() && can_play {
            self.active_device_id = Some(id);
            if self.status == PlaybackStatus::Playing {
                self.freeze_position(now_ms);
                self.status = PlaybackStatus::Paused;
            }
        }

        self.bump_revision(now_ms);
        SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        }
    }

    fn disconnect_device(&mut self, device_id: &str, now_ms: u64) -> SessionOutcome {
        if self.devices.remove(device_id).is_none() {
            return SessionOutcome::default();
        }

        if self.active_device_id.as_deref() == Some(device_id) {
            self.freeze_position(now_ms);
            if self.status == PlaybackStatus::Playing {
                self.status = PlaybackStatus::Paused;
            }
            self.active_device_id = None;
        }

        self.bump_revision(now_ms);
        SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        }
    }

    fn set_queue_and_play(
        &mut self,
        tracks: Vec<Track>,
        start_index: usize,
        target_device_id: Option<DeviceId>,
        now_ms: u64,
    ) -> Result<SessionOutcome, SessionError> {
        if tracks.is_empty() {
            return Err(SessionError::QueueEmpty);
        }
        if start_index >= tracks.len() {
            return Err(SessionError::InvalidQueueIndex(start_index));
        }

        let target = self.resolve_target_device(target_device_id)?;
        let prev_active = self.active_device_id.clone();

        self.original_queue = tracks.clone();
        if self.shuffle {
            let mut rest: Vec<Track> = tracks
                .iter()
                .enumerate()
                .filter(|(idx, _)| *idx != start_index)
                .map(|(_, t)| t.clone())
                .collect();
            let mut rng = rand::rngs::StdRng::from_entropy();
            rest.shuffle(&mut rng);
            let mut shuffled = Vec::with_capacity(tracks.len());
            shuffled.push(tracks[start_index].clone());
            shuffled.extend(rest);
            self.queue = shuffled;
            self.current_index = Some(0);
        } else {
            self.queue = tracks;
            self.current_index = Some(start_index);
        }

        self.active_device_id = Some(target.clone());
        self.status = PlaybackStatus::Playing;
        self.anchor_position_ms = 0;
        self.anchor_time_ms = now_ms;
        self.bump_revision(now_ms);

        let mut directives = Vec::new();
        if let Some(old_id) = prev_active {
            if old_id != target {
                directives.push(TargetedDirective {
                    device_id: old_id,
                    directive: DeviceDirective::Deactivate,
                });
            }
        }
        if let Some(track) = self.current_track().cloned() {
            directives.push(TargetedDirective {
                device_id: target,
                directive: DeviceDirective::Activate {
                    track: Box::new(track),
                    position_ms: 0,
                    playing: true,
                    volume: self.volume,
                },
            });
        }

        Ok(SessionOutcome {
            directives,
            broadcast_snapshot: true,
        })
    }

    fn handoff(
        &mut self,
        target_device_id: &str,
        start_playing: Option<bool>,
        now_ms: u64,
    ) -> Result<SessionOutcome, SessionError> {
        let target = self
            .devices
            .get(target_device_id)
            .ok_or_else(|| SessionError::DeviceNotFound(target_device_id.to_owned()))?;
        if !target.capabilities.can_play_audio {
            return Err(SessionError::DeviceNotPlayable(target_device_id.to_owned()));
        }

        let frozen_pos = self.effective_position_ms(now_ms);
        let has_track = self.current_track().is_some();
        let should_play =
            has_track && start_playing.unwrap_or(self.status == PlaybackStatus::Playing);
        let prev_active = self.active_device_id.clone();

        self.active_device_id = Some(target_device_id.to_owned());
        self.anchor_position_ms = frozen_pos;
        self.anchor_time_ms = now_ms;
        self.status = if !has_track {
            PlaybackStatus::Stopped
        } else if should_play {
            PlaybackStatus::Playing
        } else {
            PlaybackStatus::Paused
        };
        self.bump_revision(now_ms);

        let mut directives = Vec::new();
        if let Some(old_id) = prev_active {
            if old_id != target_device_id {
                directives.push(TargetedDirective {
                    device_id: old_id,
                    directive: DeviceDirective::Deactivate,
                });
            }
        }
        if let Some(track) = self.current_track().cloned() {
            directives.push(TargetedDirective {
                device_id: target_device_id.to_owned(),
                directive: DeviceDirective::Activate {
                    track: Box::new(track),
                    position_ms: frozen_pos,
                    playing: should_play,
                    volume: self.volume,
                },
            });
        }

        Ok(SessionOutcome {
            directives,
            broadcast_snapshot: true,
        })
    }

    fn play(&mut self, now_ms: u64) -> Result<SessionOutcome, SessionError> {
        let Some(track) = self.current_track().cloned() else {
            if self.queue.is_empty() {
                return Err(SessionError::QueueEmpty);
            }
            self.current_index = Some(0);
            self.anchor_position_ms = 0;
            return self.play(now_ms);
        };

        let target = if let Some(id) = self.active_device_id.clone() {
            if self.is_playable(&id) {
                id
            } else {
                self.first_playable_device()
                    .ok_or(SessionError::NoPlayableDevice)?
            }
        } else {
            self.first_playable_device()
                .ok_or(SessionError::NoPlayableDevice)?
        };

        let was_different_device = self.active_device_id.as_deref() != Some(target.as_str());
        let pos = self.effective_position_ms(now_ms);

        self.active_device_id = Some(target.clone());
        self.status = PlaybackStatus::Playing;
        self.anchor_position_ms = pos;
        self.anchor_time_ms = now_ms;
        self.bump_revision(now_ms);

        let directive = if was_different_device {
            DeviceDirective::Activate {
                track: Box::new(track),
                position_ms: pos,
                playing: true,
                volume: self.volume,
            }
        } else {
            DeviceDirective::Play { position_ms: pos }
        };

        Ok(SessionOutcome {
            directives: vec![TargetedDirective {
                device_id: target,
                directive,
            }],
            broadcast_snapshot: true,
        })
    }

    fn pause(&mut self, now_ms: u64) -> SessionOutcome {
        let pos = self.effective_position_ms(now_ms);
        self.anchor_position_ms = pos;
        self.anchor_time_ms = now_ms;
        if self.status == PlaybackStatus::Playing {
            self.status = PlaybackStatus::Paused;
        }
        self.bump_revision(now_ms);

        let directives = self
            .active_device_id
            .clone()
            .map(|id| {
                vec![TargetedDirective {
                    device_id: id,
                    directive: DeviceDirective::Pause { position_ms: pos },
                }]
            })
            .unwrap_or_default();

        SessionOutcome {
            directives,
            broadcast_snapshot: true,
        }
    }

    fn seek(&mut self, position_ms: u64, now_ms: u64) -> SessionOutcome {
        let clamped = self.clamp_to_current_duration(position_ms);
        self.anchor_position_ms = clamped;
        self.anchor_time_ms = now_ms;
        self.bump_revision(now_ms);

        let directives = self
            .active_device_id
            .clone()
            .map(|id| {
                vec![TargetedDirective {
                    device_id: id,
                    directive: DeviceDirective::Seek {
                        position_ms: clamped,
                    },
                }]
            })
            .unwrap_or_default();

        SessionOutcome {
            directives,
            broadcast_snapshot: true,
        }
    }

    fn next(&mut self, auto_advance: bool, now_ms: u64) -> SessionOutcome {
        if self.queue.is_empty() {
            return SessionOutcome::default();
        }
        let current = self.current_index.unwrap_or(0);

        if auto_advance && self.repeat == RepeatMode::One {
            self.anchor_position_ms = 0;
            self.anchor_time_ms = now_ms;
            self.status = PlaybackStatus::Playing;
            self.bump_revision(now_ms);
            return self.activate_current_outcome(true);
        }

        let next_idx = if current + 1 < self.queue.len() {
            Some(current + 1)
        } else if self.repeat == RepeatMode::All {
            Some(0)
        } else {
            None
        };

        match next_idx {
            Some(idx) => {
                if auto_advance {
                    let end_of_album_hit = self.sleep_timer.as_ref().is_some_and(|t| {
                        t.mode == SleepTimerMode::EndOfAlbum
                            && t.target_album_id.is_some()
                            && self.queue.get(idx).and_then(|tr| tr.album_id.as_deref())
                                != t.target_album_id.as_deref()
                    });
                    if end_of_album_hit {
                        self.sleep_timer = None;
                        self.current_index = Some(idx);
                        self.anchor_position_ms = 0;
                        self.anchor_time_ms = now_ms;
                        self.status = PlaybackStatus::Paused;
                        self.bump_revision(now_ms);
                        return self.activate_current_outcome(false);
                    }
                }
                self.current_index = Some(idx);
                self.anchor_position_ms = 0;
                self.anchor_time_ms = now_ms;
                let keep_playing = auto_advance || self.status == PlaybackStatus::Playing;
                self.status = if keep_playing {
                    PlaybackStatus::Playing
                } else {
                    PlaybackStatus::Paused
                };
                self.bump_revision(now_ms);
                self.activate_current_outcome(keep_playing)
            }
            None => {
                if auto_advance
                    && self
                        .sleep_timer
                        .as_ref()
                        .is_some_and(|t| t.mode == SleepTimerMode::EndOfAlbum)
                {
                    self.sleep_timer = None;
                }
                self.status = PlaybackStatus::Stopped;
                self.anchor_position_ms = 0;
                self.anchor_time_ms = now_ms;
                self.bump_revision(now_ms);
                let directives = self
                    .active_device_id
                    .clone()
                    .map(|id| {
                        vec![TargetedDirective {
                            device_id: id,
                            directive: DeviceDirective::Pause { position_ms: 0 },
                        }]
                    })
                    .unwrap_or_default();
                SessionOutcome {
                    directives,
                    broadcast_snapshot: true,
                }
            }
        }
    }

    fn previous(&mut self, now_ms: u64) -> SessionOutcome {
        if self.queue.is_empty() {
            return SessionOutcome::default();
        }

        if self.effective_position_ms(now_ms) > PREVIOUS_RESTART_THRESHOLD_MS {
            return self.seek(0, now_ms);
        }

        let current = self.current_index.unwrap_or(0);
        let prev_idx = if current > 0 {
            current - 1
        } else if self.repeat == RepeatMode::All {
            self.queue.len() - 1
        } else {
            0
        };

        self.current_index = Some(prev_idx);
        self.anchor_position_ms = 0;
        self.anchor_time_ms = now_ms;
        let playing = self.status == PlaybackStatus::Playing;
        self.bump_revision(now_ms);
        self.activate_current_outcome(playing)
    }

    fn set_volume(&mut self, volume: u8, now_ms: u64) -> SessionOutcome {
        let clamped = volume.min(100);
        self.volume = clamped;
        self.bump_revision(now_ms);

        let directives = self
            .active_device_id
            .clone()
            .map(|id| {
                vec![TargetedDirective {
                    device_id: id,
                    directive: DeviceDirective::SetVolume { volume: clamped },
                }]
            })
            .unwrap_or_default();

        SessionOutcome {
            directives,
            broadcast_snapshot: true,
        }
    }

    fn set_shuffle(&mut self, enabled: bool, seed: Option<u64>, now_ms: u64) -> SessionOutcome {
        if self.shuffle == enabled {
            return SessionOutcome::default();
        }
        self.shuffle = enabled;

        if self.queue.is_empty() {
            self.bump_revision(now_ms);
            return SessionOutcome {
                directives: Vec::new(),
                broadcast_snapshot: true,
            };
        }

        let pos = self.effective_position_ms(now_ms);
        self.anchor_position_ms = pos;
        self.anchor_time_ms = now_ms;

        if enabled {
            self.original_queue = self.queue.clone();
            let current_idx = self.current_index.unwrap_or(0);
            let current_track = self.queue.get(current_idx).cloned();
            let mut rest: Vec<Track> = self
                .queue
                .iter()
                .enumerate()
                .filter(|(idx, _)| *idx != current_idx)
                .map(|(_, t)| t.clone())
                .collect();

            let mut rng = match seed {
                Some(s) => rand::rngs::StdRng::seed_from_u64(s),
                None => rand::rngs::StdRng::from_entropy(),
            };
            rest.shuffle(&mut rng);

            let mut new_queue = Vec::with_capacity(self.queue.len());
            if let Some(track) = current_track {
                new_queue.push(track);
                self.current_index = Some(0);
            }
            new_queue.extend(rest);
            self.queue = new_queue;
        } else {
            let current_id = self.current_track().map(|t| t.id.clone());
            if !self.original_queue.is_empty() {
                self.queue = self.original_queue.clone();
            }
            self.current_index = current_id
                .and_then(|id| self.queue.iter().position(|t| t.id == id))
                .or(if self.queue.is_empty() { None } else { Some(0) });
        }

        self.bump_revision(now_ms);
        SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        }
    }

    fn add_to_queue(&mut self, tracks: Vec<Track>, now_ms: u64) -> SessionOutcome {
        if tracks.is_empty() {
            return SessionOutcome::default();
        }
        let was_empty = self.queue.is_empty();
        self.original_queue.extend(tracks.clone());
        self.queue.extend(tracks);
        if was_empty {
            self.current_index = Some(0);
            self.status = PlaybackStatus::Paused;
            self.anchor_position_ms = 0;
            self.anchor_time_ms = now_ms;
        }
        self.bump_revision(now_ms);
        SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        }
    }

    fn play_next(&mut self, tracks: Vec<Track>, now_ms: u64) -> SessionOutcome {
        if tracks.is_empty() {
            return SessionOutcome::default();
        }
        if self.queue.is_empty() {
            return self.add_to_queue(tracks, now_ms);
        }
        let insert_at = self
            .current_index
            .map(|idx| (idx + 1).min(self.queue.len()))
            .unwrap_or(0);
        for (offset, track) in tracks.iter().enumerate() {
            self.queue.insert(insert_at + offset, track.clone());
        }
        self.original_queue.extend(tracks);
        self.bump_revision(now_ms);
        SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        }
    }

    fn remove_from_queue(
        &mut self,
        index: usize,
        now_ms: u64,
    ) -> Result<SessionOutcome, SessionError> {
        if index >= self.queue.len() {
            return Err(SessionError::InvalidQueueIndex(index));
        }

        let removed = self.queue.remove(index);
        if let Some(orig_pos) = self.original_queue.iter().position(|t| t.id == removed.id) {
            self.original_queue.remove(orig_pos);
        }

        let mut directives = Vec::new();
        match self.current_index {
            Some(curr) if self.queue.is_empty() => {
                self.current_index = None;
                self.status = PlaybackStatus::Stopped;
                self.anchor_position_ms = 0;
                self.anchor_time_ms = now_ms;
                if let Some(id) = self.active_device_id.clone() {
                    directives.push(TargetedDirective {
                        device_id: id,
                        directive: DeviceDirective::Pause { position_ms: 0 },
                    });
                }
                let _ = curr;
            }
            Some(curr) if index < curr => {
                self.current_index = Some(curr - 1);
            }
            Some(curr) if index == curr => {
                let next_idx = curr.min(self.queue.len() - 1);
                self.current_index = Some(next_idx);
                self.anchor_position_ms = 0;
                self.anchor_time_ms = now_ms;
                directives = self
                    .activate_current_outcome(self.status == PlaybackStatus::Playing)
                    .directives;
            }
            _ => {}
        }

        self.bump_revision(now_ms);
        Ok(SessionOutcome {
            directives,
            broadcast_snapshot: true,
        })
    }

    fn move_queue_item(
        &mut self,
        from: usize,
        to: usize,
        now_ms: u64,
    ) -> Result<SessionOutcome, SessionError> {
        if from >= self.queue.len() {
            return Err(SessionError::InvalidQueueIndex(from));
        }
        if to >= self.queue.len() {
            return Err(SessionError::InvalidQueueIndex(to));
        }
        if from == to {
            return Ok(SessionOutcome::default());
        }

        let item = self.queue.remove(from);
        self.queue.insert(to, item);

        if let Some(curr) = self.current_index {
            self.current_index = Some(if curr == from {
                to
            } else if from < curr && to >= curr {
                curr - 1
            } else if from > curr && to <= curr {
                curr + 1
            } else {
                curr
            });
        }

        self.bump_revision(now_ms);
        Ok(SessionOutcome {
            directives: Vec::new(),
            broadcast_snapshot: true,
        })
    }

    fn jump_to_index(&mut self, index: usize, now_ms: u64) -> Result<SessionOutcome, SessionError> {
        if index >= self.queue.len() {
            return Err(SessionError::InvalidQueueIndex(index));
        }
        self.current_index = Some(index);
        self.anchor_position_ms = 0;
        self.anchor_time_ms = now_ms;
        if self.active_device_id.is_none() {
            self.active_device_id = self.first_playable_device();
        }
        self.status = if self.active_device_id.is_some() {
            PlaybackStatus::Playing
        } else {
            PlaybackStatus::Paused
        };
        self.bump_revision(now_ms);
        Ok(self.activate_current_outcome(self.status == PlaybackStatus::Playing))
    }

    fn clear_queue(&mut self, now_ms: u64) -> SessionOutcome {
        self.queue.clear();
        self.original_queue.clear();
        self.current_index = None;
        self.status = PlaybackStatus::Stopped;
        self.anchor_position_ms = 0;
        self.anchor_time_ms = now_ms;
        self.bump_revision(now_ms);

        let directives = self
            .active_device_id
            .clone()
            .map(|id| {
                vec![TargetedDirective {
                    device_id: id,
                    directive: DeviceDirective::Deactivate,
                }]
            })
            .unwrap_or_default();

        SessionOutcome {
            directives,
            broadcast_snapshot: true,
        }
    }

    fn report_progress(
        &mut self,
        device_id: &str,
        track_id: &str,
        position_ms: u64,
        now_ms: u64,
    ) -> SessionOutcome {
        if self.active_device_id.as_deref() != Some(device_id) {
            return SessionOutcome::default();
        }
        let Some(track) = self.current_track() else {
            return SessionOutcome::default();
        };
        if track.id != track_id {
            return SessionOutcome::default();
        }

        if let Some(dev) = self.devices.get_mut(device_id) {
            dev.last_seen_ms = now_ms;
        }

        let clamped = self.clamp_to_current_duration(position_ms);
        let expected = self.effective_position_ms(now_ms);
        let drift = clamped.abs_diff(expected);

        self.anchor_position_ms = clamped;
        self.anchor_time_ms = now_ms;

        if drift > PROGRESS_DRIFT_BROADCAST_THRESHOLD_MS {
            self.bump_revision(now_ms);
            SessionOutcome {
                directives: Vec::new(),
                broadcast_snapshot: true,
            }
        } else {
            SessionOutcome::default()
        }
    }

    fn resolve_target_device(&self, requested: Option<DeviceId>) -> Result<DeviceId, SessionError> {
        if let Some(id) = requested {
            let dev = self
                .devices
                .get(&id)
                .ok_or_else(|| SessionError::DeviceNotFound(id.clone()))?;
            if !dev.capabilities.can_play_audio {
                return Err(SessionError::DeviceNotPlayable(id));
            }
            return Ok(id);
        }

        if let Some(ref active) = self.active_device_id {
            if self.is_playable(active) {
                return Ok(active.clone());
            }
        }

        self.first_playable_device()
            .ok_or(SessionError::NoPlayableDevice)
    }

    fn is_playable(&self, device_id: &str) -> bool {
        self.devices
            .get(device_id)
            .map(|d| d.capabilities.can_play_audio)
            .unwrap_or(false)
    }

    fn first_playable_device(&self) -> Option<DeviceId> {
        self.devices
            .values()
            .find(|d| d.capabilities.can_play_audio)
            .map(|d| d.id.clone())
    }

    fn activate_current_outcome(&self, playing: bool) -> SessionOutcome {
        let directives = match (self.active_device_id.clone(), self.current_track().cloned()) {
            (Some(device_id), Some(track)) => vec![TargetedDirective {
                device_id,
                directive: DeviceDirective::Activate {
                    track: Box::new(track),
                    position_ms: self.anchor_position_ms,
                    playing,
                    volume: self.volume,
                },
            }],
            _ => Vec::new(),
        };
        SessionOutcome {
            directives,
            broadcast_snapshot: true,
        }
    }

    fn freeze_position(&mut self, now_ms: u64) {
        self.anchor_position_ms = self.effective_position_ms(now_ms);
        self.anchor_time_ms = now_ms;
    }

    fn clamp_to_current_duration(&self, position_ms: u64) -> u64 {
        match self.current_track().map(|t| t.duration_ms) {
            Some(dur) if dur > 0 => position_ms.min(dur),
            _ => position_ms,
        }
    }

    fn bump_revision(&mut self, now_ms: u64) {
        self.revision = self.revision.saturating_add(1);
        self.anchor_time_ms = now_ms;
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::{DeviceCapabilities, DeviceKind};

    fn make_device(id: &str, can_play: bool) -> DeviceInfo {
        DeviceInfo {
            id: id.into(),
            name: id.into(),
            kind: DeviceKind::Desktop,
            capabilities: DeviceCapabilities {
                can_play_audio: can_play,
                can_control_volume: true,
            },
            connected_at_ms: 1000,
            last_seen_ms: 1000,
        }
    }

    fn make_track(id: &str, duration_ms: u64) -> Track {
        Track {
            id: id.into(),
            title: format!("Track {id}"),
            artist: "Artist".into(),
            artist_id: Some("art-1".into()),
            album: "Album".into(),
            album_id: Some("alb-1".into()),
            duration_ms,
            track_number: Some(1),
            disc_number: Some(1),
            year: Some(2025),
            cover_art_id: Some(format!("cov-{id}")),
            content_type: Some("audio/flac".into()),
            suffix: Some("flac".into()),
            bit_rate: Some(900),
            bit_depth: None,
            sampling_rate: None,
            genre: Some("Rock".into()),
            genres: Vec::new(),
            starred: false,
        }
    }

    #[test]
    fn register_sets_first_playable_active_without_playing() {
        let mut engine = SessionEngine::new(None, 1000);
        engine
            .apply(
                SessionCommand::RegisterDevice(make_device("ctrl", false)),
                1000,
            )
            .unwrap();
        assert_eq!(engine.snapshot(1000).active_device_id, None);

        engine
            .apply(
                SessionCommand::RegisterDevice(make_device("pc", true)),
                1100,
            )
            .unwrap();
        let snap = engine.snapshot(1100);
        assert_eq!(snap.active_device_id.as_deref(), Some("pc"));
        assert_eq!(snap.status, PlaybackStatus::Stopped);
    }

    #[test]
    fn handoff_extrapolates_position_and_switches_active_device() {
        let mut engine = SessionEngine::new(None, 1000);
        engine
            .apply(
                SessionCommand::RegisterDevice(make_device("pc", true)),
                1000,
            )
            .unwrap();
        engine
            .apply(
                SessionCommand::RegisterDevice(make_device("phone", true)),
                1000,
            )
            .unwrap();

        let tracks = vec![make_track("t1", 180_000), make_track("t2", 200_000)];
        let start = engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks,
                    start_index: 0,
                    target_device_id: Some("pc".into()),
                },
                2000,
            )
            .unwrap();
        assert!(start.broadcast_snapshot);
        assert_eq!(start.directives.len(), 1);
        assert_eq!(start.directives[0].device_id, "pc");

        // 15 seconds pass while playing on PC.
        let outcome = engine
            .apply(
                SessionCommand::Handoff {
                    target_device_id: "phone".into(),
                    start_playing: None,
                },
                17_000,
            )
            .unwrap();

        assert_eq!(outcome.directives.len(), 2);
        assert_eq!(outcome.directives[0].device_id, "pc");
        assert_eq!(outcome.directives[0].directive, DeviceDirective::Deactivate);
        assert_eq!(outcome.directives[1].device_id, "phone");
        match &outcome.directives[1].directive {
            DeviceDirective::Activate {
                track,
                position_ms,
                playing,
                volume,
            } => {
                assert_eq!(track.id, "t1");
                assert_eq!(*position_ms, 15_000);
                assert!(*playing);
                assert_eq!(*volume, 80);
            }
            other => panic!("unexpected directive: {other:?}"),
        }

        let snap = engine.snapshot(17_000);
        assert_eq!(snap.active_device_id.as_deref(), Some("phone"));
        assert_eq!(snap.status, PlaybackStatus::Playing);
        assert_eq!(snap.position_ms, 15_000);
    }

    #[test]
    fn active_device_disconnect_pauses_and_freezes_position() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        engine
            .apply(SessionCommand::RegisterDevice(make_device("tv", true)), 0)
            .unwrap();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![make_track("t1", 100_000)],
                    start_index: 0,
                    target_device_id: Some("pc".into()),
                },
                1000,
            )
            .unwrap();

        let out = engine
            .apply(
                SessionCommand::DisconnectDevice {
                    device_id: "pc".into(),
                },
                11_000,
            )
            .unwrap();
        assert!(out.broadcast_snapshot);

        let snap = engine.snapshot(50_000);
        assert_eq!(snap.active_device_id, None);
        assert_eq!(snap.status, PlaybackStatus::Paused);
        assert_eq!(snap.position_ms, 10_000);
    }

    #[test]
    fn previous_restarts_after_three_seconds_and_steps_back_before() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![make_track("t1", 100_000), make_track("t2", 100_000)],
                    start_index: 1,
                    target_device_id: None,
                },
                0,
            )
            .unwrap();

        // At 5s -> restarts current track.
        engine.apply(SessionCommand::Previous, 5_000).unwrap();
        assert_eq!(engine.snapshot(5_000).current_index, Some(1));
        assert_eq!(engine.snapshot(5_000).position_ms, 0);

        // At 6s (1s into restarted track) -> steps back to index 0.
        engine.apply(SessionCommand::Previous, 6_000).unwrap();
        assert_eq!(engine.snapshot(6_000).current_index, Some(0));
    }

    #[test]
    fn repeat_modes_handle_auto_vs_manual_next() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![make_track("t1", 100_000), make_track("t2", 100_000)],
                    start_index: 0,
                    target_device_id: None,
                },
                0,
            )
            .unwrap();

        engine
            .apply(
                SessionCommand::SetRepeat {
                    repeat: RepeatMode::One,
                },
                0,
            )
            .unwrap();

        // Auto advance repeats track 0.
        engine
            .apply(SessionCommand::Next { auto_advance: true }, 100_000)
            .unwrap();
        assert_eq!(engine.snapshot(100_000).current_index, Some(0));

        // Manual next advances to track 1.
        engine
            .apply(
                SessionCommand::Next {
                    auto_advance: false,
                },
                101_000,
            )
            .unwrap();
        assert_eq!(engine.snapshot(101_000).current_index, Some(1));

        // Repeat All wraps from end to 0.
        engine
            .apply(
                SessionCommand::SetRepeat {
                    repeat: RepeatMode::All,
                },
                101_000,
            )
            .unwrap();
        engine
            .apply(SessionCommand::Next { auto_advance: true }, 201_000)
            .unwrap();
        assert_eq!(engine.snapshot(201_000).current_index, Some(0));

        // Repeat Off stops after last track.
        engine
            .apply(
                SessionCommand::SetRepeat {
                    repeat: RepeatMode::Off,
                },
                201_000,
            )
            .unwrap();
        engine
            .apply(
                SessionCommand::Next {
                    auto_advance: false,
                },
                201_000,
            )
            .unwrap();
        engine
            .apply(SessionCommand::Next { auto_advance: true }, 301_000)
            .unwrap();
        assert_eq!(engine.snapshot(301_000).status, PlaybackStatus::Stopped);
    }

    #[test]
    fn shuffle_round_trip_restores_original_order_and_current_track() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        let tracks: Vec<Track> = (0..6)
            .map(|i| make_track(&format!("t{i}"), 60_000))
            .collect();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks,
                    start_index: 2,
                    target_device_id: None,
                },
                0,
            )
            .unwrap();

        engine
            .apply(
                SessionCommand::SetShuffle {
                    enabled: true,
                    seed: Some(42),
                },
                1000,
            )
            .unwrap();
        let shuffled = engine.snapshot(1000);
        assert_eq!(shuffled.current_index, Some(0));
        assert_eq!(shuffled.queue[0].id, "t2");
        assert_eq!(shuffled.queue.len(), 6);

        // Turn shuffle back off: original order restored, current track still t2.
        engine
            .apply(
                SessionCommand::SetShuffle {
                    enabled: false,
                    seed: None,
                },
                2000,
            )
            .unwrap();
        let restored = engine.snapshot(2000);
        assert_eq!(restored.current_index, Some(2));
        let ids: Vec<&str> = restored.queue.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["t0", "t1", "t2", "t3", "t4", "t5"]);
    }

    #[test]
    fn ignores_non_active_progress_and_only_broadcasts_large_drift() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        engine
            .apply(
                SessionCommand::RegisterDevice(make_device("phone", true)),
                0,
            )
            .unwrap();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![make_track("t1", 100_000)],
                    start_index: 0,
                    target_device_id: Some("pc".into()),
                },
                1000,
            )
            .unwrap();

        let rev_before = engine.snapshot(1000).revision;

        // Non-active device progress is ignored.
        let ignored = engine
            .apply(
                SessionCommand::ReportProgress {
                    device_id: "phone".into(),
                    track_id: "t1".into(),
                    position_ms: 50_000,
                },
                2000,
            )
            .unwrap();
        assert!(!ignored.broadcast_snapshot);
        assert_eq!(engine.snapshot(2000).position_ms, 1000);

        // Small drift from active device updates anchor silently.
        let small = engine
            .apply(
                SessionCommand::ReportProgress {
                    device_id: "pc".into(),
                    track_id: "t1".into(),
                    position_ms: 1400,
                },
                2000,
            )
            .unwrap();
        assert!(!small.broadcast_snapshot);
        assert_eq!(engine.snapshot(2000).revision, rev_before);
        assert_eq!(engine.snapshot(2000).position_ms, 1400);

        // Large drift triggers broadcast.
        let large = engine
            .apply(
                SessionCommand::ReportProgress {
                    device_id: "pc".into(),
                    track_id: "t1".into(),
                    position_ms: 9000,
                },
                2500,
            )
            .unwrap();
        assert!(large.broadcast_snapshot);
        assert_eq!(engine.snapshot(2500).revision, rev_before + 1);
    }

    #[test]
    fn queue_manipulation_and_errors() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();

        assert_eq!(
            engine.apply(SessionCommand::Play, 0),
            Err(SessionError::QueueEmpty)
        );
        assert_eq!(
            engine.apply(
                SessionCommand::Handoff {
                    target_device_id: "missing".into(),
                    start_playing: None
                },
                0
            ),
            Err(SessionError::DeviceNotFound("missing".into()))
        );

        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![
                        make_track("t1", 60_000),
                        make_track("t2", 60_000),
                        make_track("t3", 60_000),
                    ],
                    start_index: 0,
                    target_device_id: None,
                },
                0,
            )
            .unwrap();

        engine
            .apply(
                SessionCommand::PlayNext {
                    tracks: vec![make_track("t_next", 60_000)],
                },
                0,
            )
            .unwrap();
        let snap = engine.snapshot(0);
        let ids: Vec<&str> = snap.queue.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["t1", "t_next", "t2", "t3"]);

        engine
            .apply(SessionCommand::MoveQueueItem { from: 3, to: 1 }, 0)
            .unwrap();
        let snap = engine.snapshot(0);
        let ids: Vec<&str> = snap.queue.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["t1", "t3", "t_next", "t2"]);

        engine
            .apply(SessionCommand::RemoveFromQueue { index: 1 }, 0)
            .unwrap();
        let snap = engine.snapshot(0);
        let ids: Vec<&str> = snap.queue.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["t1", "t_next", "t2"]);
    }

    #[test]
    fn sleep_timer_after_ms_and_end_of_album() {
        let mut engine = SessionEngine::new(None, 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();

        let mut t1 = make_track("t1", 60_000);
        t1.album_id = Some("alb-a".into());
        let mut t2 = make_track("t2", 60_000);
        t2.album_id = Some("alb-a".into());
        let mut t3 = make_track("t3", 60_000);
        t3.album_id = Some("alb-b".into());

        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![t1, t2, t3],
                    start_index: 0,
                    target_device_id: None,
                },
                1000,
            )
            .unwrap();

        // AfterMs expires and pauses playback.
        engine
            .apply(
                SessionCommand::SetSleepTimer {
                    timer: Some(SleepTimer {
                        mode: SleepTimerMode::AfterMs,
                        ends_at_ms: Some(10_000),
                        target_album_id: None,
                    }),
                },
                1000,
            )
            .unwrap();
        assert!(!engine.check_sleep_timer(9_999).broadcast_snapshot);
        assert_eq!(engine.snapshot(9_999).status, PlaybackStatus::Playing);
        let fired = engine.check_sleep_timer(10_000);
        assert!(fired.broadcast_snapshot);
        assert_eq!(engine.snapshot(10_000).status, PlaybackStatus::Paused);
        assert_eq!(engine.snapshot(10_000).sleep_timer, None);

        // Resume and test EndOfAlbum boundary.
        engine.apply(SessionCommand::Play, 11_000).unwrap();
        engine
            .apply(
                SessionCommand::SetSleepTimer {
                    timer: Some(SleepTimer {
                        mode: SleepTimerMode::EndOfAlbum,
                        ends_at_ms: None,
                        target_album_id: None,
                    }),
                },
                11_000,
            )
            .unwrap();
        assert_eq!(
            engine
                .snapshot(11_000)
                .sleep_timer
                .unwrap()
                .target_album_id
                .as_deref(),
            Some("alb-a")
        );

        // Same album continues playing.
        engine
            .apply(SessionCommand::Next { auto_advance: true }, 60_000)
            .unwrap();
        assert_eq!(engine.snapshot(60_000).current_index, Some(1));
        assert_eq!(engine.snapshot(60_000).status, PlaybackStatus::Playing);

        // Crossing to alb-b pauses and clears timer.
        engine
            .apply(SessionCommand::Next { auto_advance: true }, 120_000)
            .unwrap();
        let snap = engine.snapshot(120_000);
        assert_eq!(snap.current_index, Some(2));
        assert_eq!(snap.status, PlaybackStatus::Paused);
        assert_eq!(snap.sleep_timer, None);
    }

    #[test]
    fn radio_seed_and_legacy_persisted_session_compat() {
        let legacy_json = r#"{
            "queue": [],
            "original_queue": [],
            "current_index": null,
            "position_ms": 0,
            "repeat": "off",
            "shuffle": false,
            "volume": 75
        }"#;
        let parsed: PersistedSession = serde_json::from_str(legacy_json).unwrap();
        assert!(!parsed.radio_enabled);

        let mut engine = SessionEngine::new(Some(parsed), 0);
        engine
            .apply(SessionCommand::RegisterDevice(make_device("pc", true)), 0)
            .unwrap();
        engine
            .apply(
                SessionCommand::SetQueueAndPlay {
                    tracks: vec![
                        make_track("t1", 60_000),
                        make_track("t2", 60_000),
                        make_track("t3", 60_000),
                    ],
                    start_index: 0,
                    target_device_id: None,
                },
                0,
            )
            .unwrap();
        engine
            .apply(SessionCommand::SetRadio { enabled: true }, 0)
            .unwrap();
        assert!(engine.radio_seed_if_low().is_none());

        engine
            .apply(SessionCommand::JumpToIndex { index: 1 }, 0)
            .unwrap();
        let (seed, existing) = engine.radio_seed_if_low().unwrap();
        assert_eq!(seed.id, "t3");
        assert_eq!(existing.len(), 3);
    }
}
