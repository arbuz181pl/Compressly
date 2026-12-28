//! Compressly for Windows: the editor from docs/ in its own window, shown by the WebView2 that Windows
//! already has. The pages are packed into this one .exe.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod notice;
mod save;

use std::{borrow::Cow, cell::RefCell, env, fs, path::PathBuf, rc::Rc};

use tao::{
    dpi::LogicalSize,
    event::{Event, WindowEvent},
    event_loop::{ControlFlow, EventLoopBuilder},
    platform::windows::IconExtWindows,
    window::{Icon, Theme, UserAttentionType, WindowBuilder},
};
use wry::{http, NewWindowResponse, PermissionKind, PermissionResponse, WebContext, WebViewBuilder, WebViewBuilderExtWindows};

include!(concat!(env!("OUT_DIR"), "/files.rs"));

/// Names under ".localhost" never leave the computer. docs/app.js knows the program by this address.
const HOME: &str = "https://compressly.localhost/";
const WEBVIEW2: &str = "https://developer.microsoft.com/microsoft-edge/webview2/";

/// What the rest of the program tells the window.
pub enum News {
    /// The page has finished a file; it waits in a temporary folder.
    Ready(PathBuf),
    /// Nothing could be written at all.
    Failed,
    Saved(save::Outcome),
}

fn main() {
    if wry::webview_version().is_err() {
        let answer = rfd::MessageDialog::new()
            .set_title("Compressly")
            .set_description("Compressly needs Microsoft Edge WebView2, which is missing on this computer.\n\nOpen Microsoft's download page?")
            .set_buttons(rfd::MessageButtons::YesNo)
            .show();
        if answer == rfd::MessageDialogResult::Yes {
            let _ = opener::open(WEBVIEW2);
        }
        return;
    }
    if let Err(error) = run() {
        rfd::MessageDialog::new()
            .set_level(rfd::MessageLevel::Error)
            .set_title("Compressly")
            .set_description(format!("Compressly could not start.\n\n{error}"))
            .show();
    }
}

fn run() -> Result<(), Box<dyn std::error::Error>> {
    let events = EventLoopBuilder::<News>::with_user_event().build();
    let window = WindowBuilder::new()
        .with_title("Compressly")
        .with_theme(Some(Theme::Light))
        .with_inner_size(LogicalSize::new(1264.0, 821.0))
        .with_min_inner_size(LogicalSize::new(420.0, 520.0))
        .with_window_icon(Icon::from_resource(1, None).ok())
        .build(&events)?;
    // On a small screen the usual size would hang over the edge.
    if let Some(screen) = window.current_monitor() {
        let (room, size) = (screen.size(), window.outer_size());
        if size.width > room.width || size.height + 60 > room.height {
            window.set_maximized(true);
        }
    }

    let data = env::var_os("LOCALAPPDATA").map(|folder| PathBuf::from(folder).join("Compressly"));
    let mut context = WebContext::new(data);
    let waiting = save::waiting_room();
    // The words for Windows notifications, in the language chosen on the page.
    let words = Rc::new(RefCell::new((String::from("Saved"), String::from("Could not save"))));

    let (started, completed, heard) = (waiting.clone(), events.create_proxy(), words.clone());
    let view = WebViewBuilder::new_with_web_context(&mut context)
        .with_custom_protocol("compressly".into(), |_, request| serve(request.uri().path()))
        .with_https_scheme(true)
        .with_theme(wry::Theme::Light)
        .with_url(HOME)
        .with_background_color((142, 216, 255, 255))
        .with_devtools(false)
        .with_hotkeys_zoom(false)
        .with_browser_accelerator_keys(false)
        .with_default_context_menus(false)
        .with_permission_handler(|kind| match kind {
            // Without this, only the first video of a session could be saved.
            PermissionKind::AutomaticDownloads => PermissionResponse::Allow,
            _ => PermissionResponse::Deny,
        })
        .with_navigation_handler(|address| address.starts_with(HOME) || address.starts_with("blob:") || { open_outside(&address); false })
        .with_new_window_req_handler(|address, _| {
            open_outside(&address);
            NewWindowResponse::Deny
        })
        .with_ipc_handler(move |message| {
            if let Some((saved, failed)) = message.body().split_once('\n') {
                *heard.borrow_mut() = (saved.to_owned(), failed.to_owned());
            }
        })
        .with_download_started_handler(move |_, path| match save::place(&started, path) {
            Some(place) => { *path = place; true }
            None => false,
        })
        .with_download_completed_handler(move |_, path, done| {
            let _ = completed.send_event(match path { Some(path) if done => News::Ready(path), _ => News::Failed });
        })
        .build(&window)?;

    let proxy = events.create_proxy();
    events.run(move |event, _, flow| {
        *flow = ControlFlow::Wait;
        // The web view keeps its data folder in here for as long as it lives.
        let _ = &context;
        match event {
            Event::WindowEvent { event: WindowEvent::CloseRequested, .. } => {
                notice::clear(&window);
                let _ = fs::remove_dir_all(&waiting);
                *flow = ControlFlow::Exit;
            }
            Event::WindowEvent { event: WindowEvent::Focused(true), .. } => notice::clear(&window),
            Event::UserEvent(News::Ready(file)) => save::ask(&window, file, proxy.clone()),
            Event::UserEvent(News::Failed) => {
                let _ = proxy.send_event(News::Saved(save::Outcome::failed(&waiting)));
            }
            Event::UserEvent(News::Saved(outcome)) => {
                let detail = serde_json::json!({ "what": outcome.what, "name": outcome.name });
                let _ = view.evaluate_script(&format!("window.dispatchEvent(new CustomEvent('desk', {{ detail: {detail} }}))"));
                if !window.is_focused() && outcome.what != "cancelled" {
                    let words = words.borrow();
                    notice::show(&window, if outcome.what == "saved" { &words.0 } else { &words.1 }, &outcome.name);
                    window.request_user_attention(Some(UserAttentionType::Informational));
                }
            }
            _ => {}
        }
    })
}

fn page(path: &str) -> Option<&'static [u8]> {
    let name = match path.trim_start_matches('/') { "" => "index.html", name => name };
    FILES.iter().find(|(file, _)| *file == name).map(|(_, bytes)| *bytes)
}

fn serve(path: &str) -> http::Response<Cow<'static, [u8]>> {
    let kind = match path.rsplit('.').next().unwrap_or_default() {
        "js" | "mjs" => "text/javascript; charset=utf-8",
        "css" => "text/css; charset=utf-8",
        "svg" => "image/svg+xml",
        "png" => "image/png",
        "ttf" => "font/ttf",
        "mp4" => "video/mp4",
        "txt" => "text/plain; charset=utf-8",
        _ => "text/html; charset=utf-8",
    };
    let (status, body) = match page(path) { Some(bytes) => (200, bytes), None => (404, &[][..]) };
    http::Response::builder()
        .status(status)
        .header("Content-Type", kind)
        .header("Cache-Control", "no-store")
        .body(Cow::Borrowed(body))
        .unwrap()
}

/// Web addresses go to the usual browser, and the licence texts from inside the program to the text editor.
fn open_outside(address: &str) {
    if let Some(path) = address.strip_prefix(HOME) {
        let Some(text) = page(path).filter(|_| path.ends_with(".txt")) else { return };
        let copy = env::temp_dir().join(format!("Compressly-{}", path.rsplit('/').next().unwrap_or(path)));
        if fs::write(&copy, text).is_ok() {
            let _ = opener::open(copy);
        }
    } else if address.starts_with("https://") {
        let _ = opener::open(address);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_page_and_what_it_needs_are_packed() {
        for name in ["/", "/app.js", "/i18n.js", "/style.css", "/vendor/mediabunny.min.mjs", "/media/sample.mp4", "/licenses/WebView2-LICENSE.txt"] {
            assert_eq!(serve(name).status(), 200, "{name}");
        }
        assert_eq!(serve("/media/demo.mp4").status(), 404);
        assert_eq!(serve("/../Cargo.toml").status(), 404);
    }
}
