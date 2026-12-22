use std::sync::Mutex;

use serde::{Deserialize, Serialize};
use tauri::{
    AppHandle, Emitter, LogicalPosition, LogicalSize, Manager, WebviewUrl, WebviewWindowBuilder,
};

// Generous fixed canvas sizes so multi-layer drop shadows are never clipped.
#[cfg(target_os = "linux")]
const INIT_W: f64 = crate::wayland_layer::CANVAS_W as f64;
#[cfg(target_os = "linux")]
const INIT_H: f64 = crate::wayland_layer::CANVAS_H as f64;
#[cfg(not(target_os = "linux"))]
const INIT_W: f64 = 196.0;
#[cfg(not(target_os = "linux"))]
const INIT_H: f64 = 72.0;

#[allow(dead_code)]
const FALLBACK_COLLAPSED_W: f64 = 196.0;
#[allow(dead_code)]
const FALLBACK_COLLAPSED_H: f64 = 72.0;
#[allow(dead_code)]
const FALLBACK_EXPANDED_W: f64 = 428.0;
#[allow(dead_code)]
const FALLBACK_EXPANDED_H: f64 = 192.0;
const EDGE_MARGIN_X: f64 = 12.0;
const EDGE_MARGIN_Y: f64 = 4.0;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IslandStatePayload {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub cover_url: Option<String>,
    pub device_name: String,
    pub playing: bool,
    pub has_track: bool,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub tint: String,
    #[serde(default)]
    pub dynamic_accent_hex: Option<String>,
    #[serde(default)]
    pub position: Option<String>,
}

impl Default for IslandStatePayload {
    fn default() -> Self {
        Self {
            title: "Sarau".into(),
            artist: "".into(),
            album: "".into(),
            cover_url: None,
            device_name: "".into(),
            playing: false,
            has_track: false,
            position_ms: 0,
            duration_ms: 0,
            tint: "brass".into(),
            dynamic_accent_hex: None,
            position: Some("top-center".into()),
        }
    }
}

#[derive(Debug, Clone, Serialize)]
struct IslandCommandPayload {
    action: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    position_ms: Option<u64>,
}

struct IslandInner {
    position: String,
    visibility: String,
    expanded: bool,
    state: IslandStatePayload,
}

pub struct IslandManager {
    inner: Mutex<IslandInner>,
}

impl Default for IslandManager {
    fn default() -> Self {
        Self {
            inner: Mutex::new(IslandInner {
                position: "off".into(),
                visibility: "playing".into(),
                expanded: false,
                state: IslandStatePayload::default(),
            }),
        }
    }
}

fn ensure_island_window(app: &AppHandle, position: &str) -> Option<tauri::WebviewWindow> {
    if let Some(win) = app.get_webview_window("island") {
        return Some(win);
    }
    let builder = WebviewWindowBuilder::new(
        app,
        "island",
        WebviewUrl::App("index.html?window=island".into()),
    )
    .title("Sarau Island")
    .decorations(false)
    .transparent(true)
    .always_on_top(true)
    .skip_taskbar(true)
    .focused(false)
    .resizable(false)
    .shadow(false)
    .visible(false)
    .inner_size(INIT_W, INIT_H);

    match builder.build() {
        Ok(win) => {
            #[cfg(target_os = "linux")]
            {
                let pos = position.to_owned();
                let win_clone = win.clone();
                let _ = app.run_on_main_thread(move || {
                    crate::wayland_layer::attach_island_layer(&win_clone, &pos);
                });
            }
            let _ = position;
            Some(win)
        }
        Err(err) => {
            eprintln!("[sarau] failed to create island window: {err:?}");
            None
        }
    }
}

fn update_island_geometry(app: &AppHandle, position: &str, expanded: bool) {
    let Some(win) = app.get_webview_window("island") else {
        return;
    };

    #[cfg(target_os = "linux")]
    {
        let pos = position.to_owned();
        let win_clone = win.clone();
        let _ = app.run_on_main_thread(move || {
            if crate::wayland_layer::set_island_input_state(&win_clone, &pos, expanded) {
                return;
            }
            let (w, h) = if expanded {
                (FALLBACK_EXPANDED_W, FALLBACK_EXPANDED_H)
            } else {
                (FALLBACK_COLLAPSED_W, FALLBACK_COLLAPSED_H)
            };
            position_window_fallback(&win_clone, &pos, w, h);
        });
        return;
    }

    #[cfg(not(target_os = "linux"))]
    {
        let (w, h) = if expanded {
            (FALLBACK_EXPANDED_W, FALLBACK_EXPANDED_H)
        } else {
            (FALLBACK_COLLAPSED_W, FALLBACK_COLLAPSED_H)
        };
        position_window_fallback(&win, position, w, h);
    }
}

fn position_window_fallback(win: &tauri::WebviewWindow, position: &str, width: f64, height: f64) {
    let _ = win.set_size(LogicalSize::new(width, height));

    let monitor = win
        .primary_monitor()
        .ok()
        .flatten()
        .or_else(|| win.current_monitor().ok().flatten());
    let Some(mon) = monitor else {
        return;
    };
    let scale = mon.scale_factor();
    let mon_w = mon.size().width as f64 / scale;
    let mon_x = mon.position().x as f64 / scale;
    let mon_y = mon.position().y as f64 / scale;

    let x = match position {
        "top-left" => mon_x + EDGE_MARGIN_X,
        "top-right" => mon_x + (mon_w - width - EDGE_MARGIN_X).max(EDGE_MARGIN_X),
        _ => mon_x + ((mon_w - width) / 2.0).max(0.0),
    };
    let y = mon_y + EDGE_MARGIN_Y;
    let _ = win.set_position(LogicalPosition::new(x, y));
}

fn sync_visibility(
    app: &AppHandle,
    mgr: &IslandManager,
    position: &str,
    visibility: &str,
    state: &IslandStatePayload,
) {
    let should_show = position != "off"
        && (visibility == "always" || (visibility == "playing" && state.has_track));
    if should_show {
        let existed = app.get_webview_window("island").is_some();
        if let Some(win) = ensure_island_window(app, position) {
            let was_hidden = !existed || !win.is_visible().unwrap_or(false);
            if was_hidden {
                {
                    let mut inner = mgr.inner.lock().expect("island lock poisoned");
                    inner.expanded = false;
                }
                update_island_geometry(app, position, false);
                let _ = app.emit_to("island", "sarau://island-collapse", ());
                let win_show = win.clone();
                let _ = app.run_on_main_thread(move || {
                    let _ = win_show.show();
                });
            }
        }
    } else if let Some(win) = app.get_webview_window("island") {
        {
            let mut inner = mgr.inner.lock().expect("island lock poisoned");
            inner.expanded = false;
        }
        let _ = app.emit_to("island", "sarau://island-collapse", ());
        let win_hide = win.clone();
        let _ = app.run_on_main_thread(move || {
            let _ = win_hide.hide();
        });
    }
}

#[tauri::command]
pub fn configure_island(
    app: AppHandle,
    mgr: tauri::State<'_, IslandManager>,
    position: String,
    visibility: String,
) {
    let state_snapshot = {
        let mut inner = mgr.inner.lock().expect("island lock poisoned");
        inner.position = position.clone();
        inner.visibility = visibility.clone();
        inner.expanded = false;
        inner.state.position = Some(position.clone());
        inner.state.clone()
    };
    if position == "off" {
        if let Some(win) = app.get_webview_window("island") {
            let _ = app.emit_to("island", "sarau://island-collapse", ());
            let _ = app.run_on_main_thread(move || {
                let _ = win.hide();
            });
        }
        return;
    }
    if ensure_island_window(&app, &position).is_some() {
        update_island_geometry(&app, &position, false);
    }
    let _ = app.emit_to("island", "sarau://island-position", position.clone());
    sync_visibility(&app, &mgr, &position, &visibility, &state_snapshot);
}

#[tauri::command]
pub fn set_island_expanded(
    app: AppHandle,
    mgr: tauri::State<'_, IslandManager>,
    expanded: bool,
) {
    let position = {
        let mut inner = mgr.inner.lock().expect("island lock poisoned");
        inner.expanded = expanded;
        inner.position.clone()
    };
    if position == "off" {
        return;
    }
    update_island_geometry(&app, &position, expanded);
}

#[tauri::command]
pub fn broadcast_island_state(
    app: AppHandle,
    mgr: tauri::State<'_, IslandManager>,
    mut state: IslandStatePayload,
) {
    let (position, visibility) = {
        let mut inner = mgr.inner.lock().expect("island lock poisoned");
        state.position = Some(inner.position.clone());
        inner.state = state.clone();
        (inner.position.clone(), inner.visibility.clone())
    };
    sync_visibility(&app, &mgr, &position, &visibility, &state);
    let _ = app.emit_to("island", "sarau://island-state", state);
}

#[tauri::command]
pub fn get_island_state(mgr: tauri::State<'_, IslandManager>) -> IslandStatePayload {
    mgr.inner.lock().expect("island lock poisoned").state.clone()
}

#[tauri::command]
pub fn island_command(app: AppHandle, action: String, position_ms: Option<u64>) {
    if action == "focus_main" {
        focus_main_window(app);
        return;
    }
    let _ = app.emit_to(
        "main",
        "sarau://island-command",
        IslandCommandPayload {
            action,
            position_ms,
        },
    );
}

#[tauri::command]
pub fn focus_main_window(app: AppHandle) {
    if let Some(win) = app.get_webview_window("main") {
        let _ = win.unminimize();
        let _ = win.show();
        let _ = win.set_focus();
    }
}
