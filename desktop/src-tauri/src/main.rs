#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use std::path::PathBuf;
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, WindowEvent};
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_notification::NotificationExt;
use tauri_plugin_opener::OpenerExt;

fn show_main(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.show();
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

fn home_dir() -> PathBuf {
    std::env::var("USERPROFILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| PathBuf::from("C:\\"))
}

fn drive_dir() -> PathBuf {
    let home = home_dir();
    let mut c: Vec<PathBuf> = Vec::new();
    for l in ['G', 'H', 'I', 'J', 'D', 'E', 'F'] {
        c.push(PathBuf::from(format!("{}:\\My Drive", l)));
        c.push(PathBuf::from(format!("{}:\\ملفاتي في Drive", l)));
    }
    c.push(home.join("Google Drive").join("My Drive"));
    c.push(home.join("Google Drive"));
    c.push(home.join("My Drive"));
    for p in c {
        if p.is_dir() {
            return p;
        }
    }
    home.join("Documents")
}

#[tauri::command]
fn read_text(path: String) -> Result<String, String> {
    std::fs::read_to_string(&path).map_err(|e| e.to_string())
}

#[tauri::command]
fn write_text(path: String, data: String) -> Result<(), String> {
    std::fs::write(&path, data).map_err(|e| e.to_string())
}

#[tauri::command]
async fn pick_save(app: AppHandle, name: String, json: bool) -> Result<Option<String>, String> {
    let mut d = app.dialog().file().set_directory(drive_dir()).set_file_name(name);
    if json {
        d = d.add_filter("JSON", &["json"]);
    }
    Ok(d.blocking_save_file().map(|p| p.to_string()))
}

#[tauri::command]
async fn pick_open(app: AppHandle) -> Result<Option<String>, String> {
    Ok(app
        .dialog()
        .file()
        .set_directory(drive_dir())
        .add_filter("JSON", &["json"])
        .blocking_pick_file()
        .map(|p| p.to_string()))
}

#[tauri::command]
async fn save_any(app: AppHandle, name: String, data: String) -> Result<bool, String> {
    let picked = app
        .dialog()
        .file()
        .set_directory(home_dir().join("Downloads"))
        .set_file_name(name)
        .blocking_save_file();
    match picked {
        Some(p) => {
            let pb = p.into_path().map_err(|e| e.to_string())?;
            std::fs::write(pb, data).map_err(|e| e.to_string())?;
            Ok(true)
        }
        None => Ok(false),
    }
}

#[tauri::command]
fn notify(app: AppHandle, title: String, body: String) -> Result<(), String> {
    app.notification()
        .builder()
        .title(title)
        .body(body)
        .show()
        .map_err(|e| e.to_string())
}

#[tauri::command]
fn autostart_get(app: AppHandle) -> bool {
    app.autolaunch().is_enabled().unwrap_or(false)
}

#[tauri::command]
fn autostart_set(app: AppHandle, on: bool) -> Result<(), String> {
    let m = app.autolaunch();
    let r = if on { m.enable() } else { m.disable() };
    r.map_err(|e| e.to_string())
}

#[tauri::command]
fn open_url(app: AppHandle, url: String) -> Result<(), String> {
    app.opener()
        .open_url(url, None::<&str>)
        .map_err(|e| e.to_string())
}

#[tauri::command]
fn app_version(app: AppHandle) -> String {
    app.package_info().version.to_string()
}

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            show_main(app);
        }))
        .plugin(tauri_plugin_autostart::init(
            MacosLauncher::LaunchAgent,
            Some(vec!["--minimized"]),
        ))
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .invoke_handler(tauri::generate_handler![
            read_text,
            write_text,
            pick_save,
            pick_open,
            save_any,
            notify,
            autostart_get,
            autostart_set,
            open_url,
            app_version
        ])
        .setup(|app| {
            let show = MenuItem::with_id(app, "show", "فتح مصاريفي", true, None::<&str>)?;
            let add = MenuItem::with_id(app, "add", "حركة جديدة", true, None::<&str>)?;
            let quit = MenuItem::with_id(app, "quit", "خروج", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show, &add, &quit])?;
            let mut tb = TrayIconBuilder::with_id("main")
                .tooltip("مصاريفي")
                .menu(&menu)
                .on_menu_event(|app, ev| match ev.id.as_ref() {
                    "show" => show_main(app),
                    "add" => {
                        show_main(app);
                        let _ = app.emit("desk-add", ());
                    }
                    "quit" => app.exit(0),
                    _ => {}
                })
                .on_tray_icon_event(|tray, ev| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = ev
                    {
                        show_main(tray.app_handle());
                    }
                });
            if let Some(icon) = app.default_window_icon() {
                tb = tb.icon(icon.clone());
            }
            #[allow(deprecated)]
            {
                tb = tb.menu_on_left_click(false);
            }
            tb.build(app)?;
            let hidden = std::env::args().any(|a| a == "--minimized");
            if !hidden {
                if let Some(w) = app.get_webview_window("main") {
                    let _ = w.show();
                    let _ = w.set_focus();
                }
            }
            Ok(())
        })
        .on_window_event(|w, ev| {
            if let WindowEvent::CloseRequested { api, .. } = ev {
                api.prevent_close();
                let _ = w.hide();
            }
        })
        .run(tauri::generate_context!())
        .expect("error while running masarif");
}
