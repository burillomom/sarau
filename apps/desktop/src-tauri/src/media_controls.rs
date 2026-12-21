use std::sync::Mutex;
use std::time::Duration;

use serde::Serialize;
use souvlaki::{
    MediaControlEvent, MediaControls, MediaMetadata, MediaPlayback, MediaPosition, PlatformConfig,
};
use tauri::{AppHandle, Emitter};
#[cfg(target_os = "windows")]
use tauri::Manager;

#[derive(Debug, Clone, Serialize)]
struct MediaControlPayload {
    action: &'static str,
    #[serde(skip_serializing_if = "Option::is_none")]
    position_ms: Option<u64>,
}

pub struct MediaControlsState {
    controls: Mutex<Option<MediaControls>>,
}

impl MediaControlsState {
    pub fn new(app: &AppHandle) -> Self {
        let hwnd = {
            #[cfg(target_os = "windows")]
            {
                app.get_webview_window("main")
                    .and_then(|w| w.hwnd().ok())
                    .map(|h| h.0 as *mut std::ffi::c_void)
            }
            #[cfg(not(target_os = "windows"))]
            {
                let _ = app;
                None
            }
        };

        let config = PlatformConfig {
            dbus_name: "app.sarau.desktop",
            display_name: "Sarau",
            hwnd,
        };

        let mut controls = match MediaControls::new(config) {
            Ok(c) => c,
            Err(err) => {
                eprintln!("[sarau] OS media controls unavailable: {err:?}");
                return Self {
                    controls: Mutex::new(None),
                };
            }
        };

        let app_handle = app.clone();
        if let Err(err) = controls.attach(move |event: MediaControlEvent| {
            let payload = match event {
                MediaControlEvent::Play => Some(MediaControlPayload {
                    action: "play",
                    position_ms: None,
                }),
                MediaControlEvent::Pause => Some(MediaControlPayload {
                    action: "pause",
                    position_ms: None,
                }),
                MediaControlEvent::Toggle => Some(MediaControlPayload {
                    action: "toggle",
                    position_ms: None,
                }),
                MediaControlEvent::Next => Some(MediaControlPayload {
                    action: "next",
                    position_ms: None,
                }),
                MediaControlEvent::Previous => Some(MediaControlPayload {
                    action: "previous",
                    position_ms: None,
                }),
                MediaControlEvent::Stop => Some(MediaControlPayload {
                    action: "stop",
                    position_ms: None,
                }),
                MediaControlEvent::SetPosition(pos) => Some(MediaControlPayload {
                    action: "seek",
                    position_ms: Some(pos.0.as_millis() as u64),
                }),
                _ => None,
            };

            if let Some(p) = payload {
                let _ = app_handle.emit_to("main", "sarau://media-control", p);
            }
        }) {
            eprintln!("[sarau] failed to attach OS media controls: {err:?}");
            return Self {
                controls: Mutex::new(None),
            };
        }

        Self {
            controls: Mutex::new(Some(controls)),
        }
    }
}

#[tauri::command]
pub fn update_os_media_metadata(
    state: tauri::State<'_, MediaControlsState>,
    title: String,
    artist: String,
    album: String,
    cover_url: Option<String>,
    duration_ms: u64,
) {
    let mut guard = match state.controls.lock() {
        Ok(g) => g,
        Err(_) => return,
    };
    let Some(controls) = guard.as_mut() else {
        return;
    };
    let _ = controls.set_metadata(MediaMetadata {
        title: Some(title.as_str()),
        artist: Some(artist.as_str()),
        album: Some(album.as_str()),
        cover_url: cover_url.as_deref(),
        duration: if duration_ms > 0 {
            Some(Duration::from_millis(duration_ms))
        } else {
            None
        },
    });
}

#[tauri::command]
pub fn update_os_playback_state(
    state: tauri::State<'_, MediaControlsState>,
    playing: bool,
    position_ms: u64,
) {
    let mut guard = match state.controls.lock() {
        Ok(g) => g,
        Err(_) => return,
    };
    let Some(controls) = guard.as_mut() else {
        return;
    };
    let progress = Some(MediaPosition(Duration::from_millis(position_ms)));
    let playback = if playing {
        MediaPlayback::Playing { progress }
    } else {
        MediaPlayback::Paused { progress }
    };
    let _ = controls.set_playback(playback);
}
