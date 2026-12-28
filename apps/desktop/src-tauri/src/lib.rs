mod ipod;
mod island;
mod media_controls;
#[cfg(target_os = "linux")]
mod wayland_layer;

use tauri::Manager;

#[tauri::command]
fn open_external_url(url: String) -> Result<(), String> {
    let trimmed = url.trim();
    if !(trimmed.starts_with("http://") || trimmed.starts_with("https://")) {
        return Err("Only http/https URLs are allowed".into());
    }

    #[cfg(target_os = "linux")]
    let mut cmd = {
        let mut c = std::process::Command::new("xdg-open");
        c.arg(trimmed);
        c
    };

    #[cfg(target_os = "macos")]
    let mut cmd = {
        let mut c = std::process::Command::new("open");
        c.arg(trimmed);
        c
    };

    #[cfg(target_os = "windows")]
    let mut cmd = {
        let mut c = std::process::Command::new("cmd");
        c.args(["/C", "start", "", trimmed]);
        c
    };

    cmd.spawn()
        .map(|_| ())
        .map_err(|err| format!("Failed to open browser: {err}"))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .manage(island::IslandManager::default())
        .manage(ipod::IpodSyncState::default())
        .setup(|app| {
            let media_state = media_controls::MediaControlsState::new(app.handle());
            app.manage(media_state);
            Ok(())
        })
        .on_window_event(|window, event| {
            if window.label() == "main" && matches!(event, tauri::WindowEvent::Destroyed) {
                if let Some(island) = window.app_handle().get_webview_window("island") {
                    let _ = island.destroy();
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            open_external_url,
            media_controls::update_os_media_metadata,
            media_controls::update_os_playback_state,
            island::configure_island,
            island::set_island_expanded,
            island::broadcast_island_state,
            island::get_island_state,
            island::island_command,
            island::focus_main_window,
            ipod::ipod_list_devices,
            ipod::ipod_eject_device,
            ipod::ipod_install_theme,
            ipod::ipod_install_all_themes,
            ipod::portable_install_echopod_themes,
            ipod::portable_scan_albums,
            ipod::portable_delete_album_dir,
            ipod::portable_delete_album_dirs,
            ipod::portable_list_album_files,
            ipod::ipod_export_theme_zip,
            ipod::ipod_configure_rockbox,
            ipod::ipod_read_scrobbles,
            ipod::ipod_archive_scrobbles,
            ipod::ipod_inspect_albums,
            ipod::ipod_optimize_artwork,
            ipod::ipod_scan_junk,
            ipod::ipod_clean_junk,
            ipod::ipod_plan_sync,
            ipod::ipod_execute_sync,
            ipod::ipod_cancel_sync,
        ])
        .run(tauri::generate_context!())
        .expect("error while running Sarau desktop application");
}
