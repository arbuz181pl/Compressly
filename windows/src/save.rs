//! "Save as". The page writes into a temporary folder first; the file is then moved to where the person wants
//! it, so "Saved" is only said about a file that is really there.
use std::{env, fs, io, path::{Path, PathBuf}, process, thread};

use tao::{event_loop::EventLoopProxy, window::Window};
use windows_sys::Win32::{Foundation::ERROR_DISK_FULL, Storage::FileSystem::GetDiskFreeSpaceExW};

use crate::{notice::wide, News};

pub struct Outcome {
    /// "saved", "cancelled", "full" or "failed", as docs/app.js knows them.
    pub what: &'static str,
    pub name: String,
}

impl Outcome {
    /// The web view does not say why it could not write; a full disk is easy to recognise.
    pub fn failed(folder: &Path) -> Self {
        let mut free = 0u64;
        let known = unsafe { GetDiskFreeSpaceExW(wide(&folder.to_string_lossy()).as_ptr(), &mut free, std::ptr::null_mut(), std::ptr::null_mut()) };
        Outcome { what: if known != 0 && free < 50_000_000 { "full" } else { "failed" }, name: String::new() }
    }
}

/// This run's own temporary folder.
pub fn waiting_room() -> PathBuf {
    env::temp_dir().join(format!("Compressly-{}", process::id()))
}

/// A free place for a file with the name the page suggested.
pub fn place(room: &Path, suggested: &Path) -> Option<PathBuf> {
    let name = suggested.file_name()?;
    (0..).map(|n| room.join(n.to_string())).find(|folder| !folder.exists()).and_then(|folder| {
        fs::create_dir_all(&folder).ok()?;
        Some(folder.join(name))
    })
}

/// Asks in a thread of its own, so the window stays alive behind the dialog.
pub fn ask(window: &Window, file: PathBuf, news: EventLoopProxy<News>) {
    let name = file.file_name().unwrap_or_default().to_string_lossy().into_owned();
    let ending = file.extension().unwrap_or_default().to_string_lossy().into_owned();
    let dialog = rfd::FileDialog::new().set_parent(window).set_file_name(&name).add_filter(ending.to_uppercase(), &[&ending]);
    thread::spawn(move || {
        let outcome = match dialog.save_file() {
            None => Outcome { what: "cancelled", name },
            Some(target) => Outcome {
                what: match move_to(&file, &target) {
                    Ok(()) => "saved",
                    Err(error) if error.raw_os_error() == Some(ERROR_DISK_FULL as i32) => "full",
                    Err(_) => "failed",
                },
                name: target.file_name().unwrap_or_default().to_string_lossy().into_owned(),
            },
        };
        if let Some(folder) = file.parent() {
            let _ = fs::remove_dir_all(folder);
        }
        let _ = news.send_event(News::Saved(outcome));
    });
}

/// Moves the file, also to another drive. A copy that fails half-way leaves nothing behind.
fn move_to(file: &Path, target: &Path) -> io::Result<()> {
    if fs::rename(file, target).is_ok() {
        return Ok(());
    }
    let unfinished = target.with_extension("compressly-part");
    fs::copy(file, &unfinished).and_then(|_| fs::rename(&unfinished, target)).inspect_err(|_| {
        let _ = fs::remove_file(&unfinished);
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_file_is_moved_over_an_older_one() {
        let room = env::temp_dir().join(format!("compressly-test-{}", process::id()));
        let file = place(&room, Path::new("C:/Downloads/clip.mp4")).unwrap();
        assert!(file.ends_with("0/clip.mp4"));
        fs::write(&file, "new").unwrap();
        let target = room.join("target.mp4");
        fs::write(&target, "old").unwrap();
        move_to(&file, &target).unwrap();
        assert_eq!(fs::read_to_string(&target).unwrap(), "new");
        assert!(!file.exists());
        assert!(place(&room, Path::new("clip.mp4")).unwrap().ends_with("1/clip.mp4"));
        assert!(move_to(&file, &room.join("missing/target.mp4")).is_err());
        fs::remove_dir_all(room).unwrap();
    }
}
