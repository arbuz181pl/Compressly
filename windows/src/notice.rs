//! A Windows notification, for when the window is not being looked at.
use std::{mem, sync::atomic::{AtomicBool, Ordering}};

use tao::{platform::windows::WindowExtWindows, window::Window};
use windows_sys::Win32::UI::{
    Shell::{Shell_NotifyIconW, NIF_ICON, NIF_INFO, NIF_TIP, NIIF_NONE, NIM_ADD, NIM_DELETE, NOTIFYICONDATAW},
    WindowsAndMessaging::{GetClassLongPtrW, SendMessageW, GCLP_HICONSM, ICON_SMALL, WM_GETICON},
};

static SHOWN: AtomicBool = AtomicBool::new(false);

pub fn wide(text: &str) -> Vec<u16> {
    text.encode_utf16().chain([0]).collect()
}

/// Copies as much as fits and keeps the closing zero.
fn fill(field: &mut [u16], text: &str) {
    let room = field.len() - 1;
    for (to, from) in field[..room].iter_mut().zip(text.encode_utf16()) {
        *to = from;
    }
}

pub fn show(window: &Window, title: &str, text: &str) {
    unsafe {
        let mut data: NOTIFYICONDATAW = mem::zeroed();
        data.cbSize = mem::size_of::<NOTIFYICONDATAW>() as u32;
        data.hWnd = window.hwnd() as _;
        data.uID = 1;
        // The icon next to the clock belongs to the newest message only.
        if SHOWN.swap(true, Ordering::Relaxed) {
            Shell_NotifyIconW(NIM_DELETE, &data);
        }
        data.uFlags = NIF_ICON | NIF_INFO | NIF_TIP;
        data.dwInfoFlags = NIIF_NONE;
        data.hIcon = SendMessageW(data.hWnd, WM_GETICON, ICON_SMALL as _, 0) as _;
        if data.hIcon.is_null() {
            data.hIcon = GetClassLongPtrW(data.hWnd, GCLP_HICONSM) as _;
        }
        fill(&mut data.szTip, "Compressly");
        fill(&mut data.szInfoTitle, title);
        // An empty text would show nothing at all.
        fill(&mut data.szInfo, if text.is_empty() { "Compressly" } else { text });
        Shell_NotifyIconW(NIM_ADD, &data);
    }
}

/// Takes the icon away again once the person is back.
pub fn clear(window: &Window) {
    if SHOWN.swap(false, Ordering::Relaxed) {
        unsafe {
            let mut data: NOTIFYICONDATAW = mem::zeroed();
            data.cbSize = mem::size_of::<NOTIFYICONDATAW>() as u32;
            data.hWnd = window.hwnd() as _;
            data.uID = 1;
            Shell_NotifyIconW(NIM_DELETE, &data);
        }
    }
}
