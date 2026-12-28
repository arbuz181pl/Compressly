# Compressly for Windows

One `.exe` for Windows 10 and 11 (64-bit). It shows the editor from [`docs/`](../docs) in its own window through
WebView2, which Windows 11 and updated Windows 10 already have. Videos stay on the computer.

Compared with the website it adds speed, music, fades, and a "Save as" window. The Android app still has the most features.

```powershell
powershell -ExecutionPolicy Bypass -File windows\build.ps1
```

The result is `windows\build\Compressly.exe`. It is not signed, so Windows SmartScreen may warn on the first start.
WebView2 is © Microsoft Corporation; its licence is packed with the
[NuGet package](https://www.nuget.org/packages/Microsoft.Web.WebView2).
