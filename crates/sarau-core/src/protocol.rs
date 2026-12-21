use serde::{Deserialize, Serialize};

use crate::domain::{
    DeviceCapabilities, DeviceId, DeviceKind, RepeatMode, SessionSnapshot, SleepTimer, Track,
    TrackId,
};

pub const PROTOCOL_VERSION: u32 = 1;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ClientMessage {
    Hello {
        protocol_version: u32,
        device_id: DeviceId,
        name: String,
        kind: DeviceKind,
        capabilities: DeviceCapabilities,
    },
    Command {
        command: ClientCommand,
    },
    Progress {
        track_id: TrackId,
        position_ms: u64,
    },
    Ping {
        ts_ms: u64,
    },
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "action", rename_all = "snake_case")]
pub enum ClientCommand {
    Play,
    Pause,
    TogglePlayPause,
    Seek {
        position_ms: u64,
    },
    Next {
        #[serde(default)]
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
    },
    Handoff {
        target_device_id: DeviceId,
        #[serde(default)]
        start_playing: Option<bool>,
    },
    SetQueueAndPlay {
        tracks: Vec<Track>,
        start_index: usize,
        #[serde(default)]
        target_device_id: Option<DeviceId>,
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
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ServerMessage {
    Welcome {
        protocol_version: u32,
        device_id: DeviceId,
        snapshot: SessionSnapshot,
    },
    State {
        snapshot: SessionSnapshot,
    },
    Directive {
        directive: DeviceDirective,
    },
    Error {
        code: String,
        message: String,
    },
    Pong {
        ts_ms: u64,
        server_ts_ms: u64,
    },
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "action", rename_all = "snake_case")]
pub enum DeviceDirective {
    Activate {
        track: Box<Track>,
        position_ms: u64,
        playing: bool,
        volume: u8,
    },
    Deactivate,
    Play {
        position_ms: u64,
    },
    Pause {
        position_ms: u64,
    },
    Seek {
        position_ms: u64,
    },
    SetVolume {
        volume: u8,
    },
}
