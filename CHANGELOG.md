# Changelog

## v1.0.17 — Media3 ExoPlayer, Auto-Extensions, Web Video Controls, About Page & Multi-ABI APKs
- **Auto-Assign Media Extensions on Downloads (`PrivateVaultStorage`, `VaultOkHttpDownloadEngine`, `AbstractFetchDownloadService`):**
  - Automatically resolves missing or generic (`.bin`, `.dat`, `.tmp`, `.download`, query-suffixed) filenames using `Content-Disposition`, server `Content-Type`, and file-header magic bytes (`MP4`, `MKV`, `WebM`, `MOV`, `JPEG`, `PNG`, `WebP`, `GIF`, `HEIC`, `AVIF`, `PDF`, etc.) before saving so downloaded videos/images save cleanly as `.mp4` / `.jpg` / etc. without manual renaming.
  - Also appends missing extensions when exporting older Vault files via **Save to Gallery / Downloads**.
- **Built-in Media3 ExoPlayer (`OmniVaultActivity`, `app/build.gradle`):**
  - Replaced legacy `VideoView` inside Vault's built-in media viewer with **AndroidX Media3 ExoPlayer (`1.11.1`)** (`DefaultRenderersFactory` with software decoder fallback enabled + `DefaultExtractorsFactory` constant-bitrate seeking), enabling smooth playback of MKV, WebM, fragmented MP4, MOV, TS, FLV, and rotated portrait/landscape videos.
  - Uses an aspect-ratio-fitted `TextureView` inside `HorizontalPager` with **Play/Pause**, **±10s**, **Seekbar**, **`1x / 1.5x / 2x` speed**, **Sound / Mute**, and **Open with VLC / Gallery** fallback.
  - Tapping a Vault image or video from the browser **Downloads** list (`DownloadFragment`) opens it directly in the built-in viewer.
- **Web & Chat Video Preview Fix (`kitsune-media-fit` extension, `Core.kt`):**
  - Cleared cold-start `fingerprintingProtection` / `fdlibmMathEnabled` overrides in `Core.kt` so web images and videos preview reliably on initial load.
  - Added the built-in `kitsune-media-fit@kitsunevault.local` WebExtension so standalone `video/*` / `image/*` tabs and cramped native `<video controls>` previews on chat/web pages expand cleanly and keep full browser controls (**Play/Pause**, **Progress Bar**, **Mute**, and **Fullscreen**).
- **Updated About Page (`AboutFragment`, `AboutItem`, `SupportUtils`):**
  - Updated **About Kitsune Vault** attribution to `@Yogesh-Champ` (crediting Iceraven Browser & Mozilla GeckoView), pointed **What's new** to `Yogesh-Champ/Kitsune-Vault/releases`, **Support** to Telegram (`t.me/lets_time_passs`), and added **Source code on GitHub**.
- **Multi-Architecture & Universal Release APKs (`app/build.gradle`):**
  - Enabled `universalApk true` alongside per-ABI builds so releases include **`arm64-v8a`**, **`armeabi-v7a`** (for older 32-bit ARM processors), **`x86_64`**, and **`universal`** APKs.

## v1.0.13 — Hidden Space Browser, Custom Wallpapers, OkHttp Accelerator & Vault Media Fixes
- **Vault Magic-Byte Media Detection & Resilient Playback (`PrivateVaultStorage`, `OmniVaultActivity`):**
  - Added header magic-byte sniffing (`JPEG`, `PNG`, `WEBP`, `GIF`, `BMP`, `HEIC`, `AVIF`, `MP4/MOV/3GP`, `WEBM/MKV`, `AVI`, `FLV`, `WMV`, `MPEG-TS`, `PDF`, `SVG`) plus extended extension mapping so extensionless / `.bin` / CDN media files no longer fall into **Other** and now appear properly under **Images** or **Videos** with thumbnails.
  - Added `ImageDecoder` (`API 28+`) fallback for `AVIF`/`HEIC` images, `FileInputStream.fd` thumbnail fallback, `Uri.fromFile(...)` video loading (fixes `#`/`?`/`%`/space filenames), and an **Open with Phone Gallery** fallback button on unsupported codecs.
- **Hidden Space — True Two-Browser Isolation (`HiddenSpaceStorage`, `HiddenTabsPage`, `HiddenSpaceHomeOverlay`):**
  - Added locked 3rd **Hidden** tab space in the Tabs Menu (`Normal | Private | Hidden`) backed by an isolated GeckoView container (`contextId = "kitsune_hidden_space"`) with 1-minute background auto-lock.
  - Isolated Top Tab Strip, `+` New Tab, tab counter, and tab restoration so Normal and Hidden tabs never mix.
  - Added separate persistent `hidden_history.json` history viewer with per-entry delete and **Clear History / Clear All** options.
  - Built a frosted-glass **Hidden Space Start Page** with isolated custom shortcuts (`+ Add`, long-press Edit/Delete), search bar, quick History & Vault buttons, and independent **Custom Wallpaper** (from Gallery or Private Vault).
- **Normal Home Polish & Custom Gallery Wallpaper (`Homepage.kt`, `WallpaperBackground.kt`, `WallpaperSettings.kt`):**
  - Added quick frosted **+ Add Shortcut** and **Wallpaper** pills directly on the Normal Homepage and a **Custom Wallpaper** picker with readability scrim.
  - Polished pill/surface contrast across light/dark themes and custom wallpapers.
- **OkHttp Multi-Connection Downloader (`VaultOkHttpDownloadEngine`):**
  - Replaced manual socket loops with an embedded **OkHttp 5.5.1** 6-connection HTTP `Range` + connection-pooling engine for high-speed Vault downloads (`>4 MB` chunked `206` parallel streaming with automatic single-stream fallback).
- **Web Messaging Compatibility (`DevicePrivacyShield`):**
  - Cleared strict `privacy.resistFingerprinting` / `beacon.enabled` overrides while retaining WebRTC local-IP, sensor, battery, and baseline fingerprint protection so interactive web chats (such as Instagram DM) send cleanly.

## v1.0.0 — Initial Kitsune Vault Release
- Forked from `fork-maintainers/iceraven-browser` (GeckoView 162).
- Added `PrivateVaultStorage` isolated internal download storage (`filesDir/vault_downloads` + `.nomedia`).
- Routed all browser downloads and long-press image saves to Private Vault by default (`DownloadLocationManager`, `DefaultDownloadFileWriter`, `DefaultDownloadFileUtils`, `AbstractFetchDownloadService`).
- Added `OmniVaultActivity` with 2-column grid/list toggle, async image/video/PDF thumbnails, category filters, search, rename, share, delete, and **Open in Browser Tab**.
- Added **+ Add Files** import flow (with optional original removal from public storage) and **Save to Gallery / Export to Public Downloads**.
- Integrated **Choose from Private Vault** into `FilePicker` (`<input type="file">`) via `FileProvider`.
- Rebranded app & Home tab wordmark to **Kitsune Vault** with custom anime kitsune + Vault lock icon.
