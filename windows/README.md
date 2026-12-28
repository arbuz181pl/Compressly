# Compressly for Windows

One `.exe` for Windows 10 and 11 (64-bit), written in Rust. It shows the editor from [`docs/`](../docs) in its own
window through WebView2, which Windows 11 and updated Windows 10 already have. Videos stay on the computer.

Compared with the website it adds speed, music, fades, and a "Save as" window. The Android app still has the most features.

```powershell
cd windows
cargo build --release
```

This needs [Rust](https://rustup.rs) with the MSVC tools. The result is `windows\target\release\compressly.exe`.
The [Windows workflow](../.github/workflows/windows.yml) builds the same file on GitHub and publishes the releases.

The program is not signed, so Windows SmartScreen may warn on the first start. It uses
[wry](https://github.com/tauri-apps/wry) and [tao](https://github.com/tauri-apps/tao) (Apache-2.0 or MIT), and WebView2,
© Microsoft Corporation ([licence](../docs/licenses/WebView2-LICENSE.txt)).
