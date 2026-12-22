<p align="center">
  <img src="docs/icon.png" width="128" height="128" alt="Kitsune Vault Logo" />
</p>

<h1 align="center">Kitsune Vault</h1>

<p align="center">
  <strong>Android browser built on Iceraven &amp; Mozilla GeckoView with an isolated Private Download Vault, built-in media gallery &amp; cropper, fast parallel downloads, and device fingerprint masking.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-MPL--2.0-blue.svg" alt="License: MPL-2.0" />
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-green.svg" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Engine-GeckoView%20162-orange.svg" alt="GeckoView 162" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-purple.svg" alt="Jetpack Compose" />
  <a href="https://t.me/lets_time_passs"><img src="https://img.shields.io/badge/Telegram-Support-26A5E4.svg?logo=telegram&logoColor=white" alt="Telegram Support" /></a>
</p>

---

## Overview

**Kitsune Vault** is an open-source fork of **[Iceraven Browser](https://github.com/fork-maintainers/iceraven-browser)** powered by **Mozilla GeckoView** and **Mozilla Android Components**. It keeps all of Iceraven's full-browser capabilities intact—add-ons, tab management, bookmarks, history, reader mode, Enhanced Tracking Protection, and customization—while adding an **isolated Private Download Vault** with folders, an **in-app Gallery + Cropper**, **6-stream parallel download acceleration**, and **built-in device fingerprint masking**.

---

## Key Features

### 1. Isolated Private Download Vault (Hidden from Android Gallery)
- All browser downloads and long-press **Save Image** actions stream directly into app-private internal storage (`Context.filesDir/vault_downloads` with `.nomedia` markers).
- Bypasses `android.app.DownloadManager`, `MediaStore`, and `MediaScannerConnection` so downloaded photos, videos, PDFs, and archives **never appear in your Android Gallery or public Downloads folder**.

### 2. Omni-Style Private Vault Space, Folders & Auto-Hide UI (`OmniVaultActivity`)
- **Custom Subfolders & Move Workflows:** Create nested folders inside Private Vault with breadcrumb navigation (`Vault / Folder / Subfolder`), long-press to **Move to Folder** via the labeled bottom bar, pull already-saved files inside any folder via **+ Move Existing Vault Files Here**, or **`Create & Move`** directly while picking a destination.
- **Grid & List Views + Auto-Hide Header/Search:** Toggle between a 2-column thumbnail grid and a list view; scrolling down smoothly collapses the summary banner, filters, and empty search bar to maximize media space.
- **Async Local Thumbnails:** Generates sampled thumbnails in memory (`LruCache`) for **Images** (EXIF-oriented), **Videos** (`MediaMetadataRetriever`), and **PDFs** (`PdfRenderer`).
- **Add / Import Files & Export on Demand:** Import photos, videos, or files directly into any folder via **+ Add Files** (with optional **Remove Original** prompt), or explicitly **Save to Gallery / Export** back to `Pictures/KitsuneVault`, `Movies/KitsuneVault`, or public `Downloads`.

### 3. Built-in In-App Gallery, Video Player & Crop Editor
- **In-App Photo & Video Gallery (`VaultMediaViewer` + Media3 ExoPlayer):** Tap any photo or video inside Private Vault (or in Browser Downloads) to open it inside the app with left/right swipe, EXIF/ImageDecoder-aware pinch/double-tap zoom (`1x–5x`) + pan, and an embedded **AndroidX Media3 ExoPlayer (`1.11.1`)** player supporting MKV/WebM/fMP4/MOV with play/pause, `±10s`, seek bar, `1x/1.5x/2x` speed, mute toggle, and VLC/external fallback.
- **In-App Crop & Rotate (`VaultImageCropScreen`):** Drag corners, edges (`Free` mode), or inside the selection box with **`Free`**, **`1:1`**, **`4:3`**, **`3:4`**, **`16:9`**, and **`9:16`** aspect presets plus **`Rotate 90°`**, then **`Save Copy`** privately inside the current Vault folder or **`Replace Original`**.

### 4. Fast Parallel Large-File Downloads
- **6-Connection OkHttp `Range` Downloader (`VaultOkHttpDownloadEngine`):** Powered by embedded **OkHttp 5.5.1** with HTTP/2 & connection pooling; downloads Vault files `>= 4 MB` using 6 parallel `206 Partial Content` streams into a pre-sized `.part` file via `RandomAccessFile` before atomic rename, with automatic single-stream fallback.
- **256 KB Buffered Reads & 512 KB Buffered Writes:** Eliminates small unbuffered file writes and per-chunk coroutine throttle allocations across both single-stream downloads and Vault imports.

### 5. Locked Hidden Space ("Two-Browser" Mode) & Custom Wallpapers
- **Isolated 3rd Tab Mode (`Hidden`):** Switch between **Normal**, **Private**, and a locked **Hidden** space inside the Tabs Menu (`HiddenTabsPage`), auto-locking after 1 minute in the background.
- **Full Container & UI Isolation:** Hidden tabs run inside an isolated GeckoView container (`contextId = "kitsune_hidden_space"`) with separate top tab strip, `+` New Tab routing, and persistent **Hidden History** (`hidden_history.json`) + **Clear History / Clear All** controls.
- **Frosted Hidden Start Page & Normal Home Custom Wallpaper:** Dedicated frosted-glass Hidden Space start page with isolated shortcuts (`+ Add` / edit / delete), independent **Gallery or Private Vault Custom Wallpaper**, plus frosted **Add Shortcut** & **Wallpaper** controls on the Normal Homepage (`WallpaperBackground`, `WallpaperSettings`).

### 6. Hide Phone Model & Anti-Fingerprinting (`DevicePrivacyShield`)
- Enabled by default under **Settings → Enhanced Tracking Protection → Hide phone model & fingerprint** (`maskDeviceIdentity`):
  - **WebRTC & Sensor Hardening:** Enables `media.peerconnection.ice.default_address_only` to prevent local IP leaks, disables battery/motion sensor/beacon APIs, and enables **Global Privacy Control** + Firefox's built-in **Fingerprinting Protection**.
- **Scroll-to-Hide Webpage Toolbar:** Browser URL/search bar auto-hides on webpage scroll (**Settings → Customize → Scroll to hide toolbar**).

### 7. Direct File Upload from Private Vault
- When any website triggers `<input type="file">`, Kitsune Vault offers **Choose from Private Vault** alongside **Device Files / Camera**, sharing selected files directly via `FileProvider` without copying to public storage.

### 8. Kitsune Vault Labs, Tor Mode & Vault Lock (`v2.0.0`)
- **Centralized Control Panel (`Settings → Kitsune Vault Labs`):** Manage **Tor Mode (Orbot SOCKS5 `127.0.0.1:9050`)**, **Vault Lock (salted SHA-256 PIN + Fingerprint)**, **Device Privacy Shield**, **Auto-Hide Toolbar**, and **Vault/Cache Storage** in one clean screen.
- **Fast Move to Device Storage:** Stream large files (e.g. 12 GB) out of Private Vault to Gallery/Downloads with a free-space check, live progress bar, Cancel button, and automatic removal of the Vault copy once verified.
- **Leaner Footprint:** English-only resource packaging (`localeFilters`) shrinks APK sizes by ~18–19 MB (`114M` `arm64-v8a`, `110M` `armeabi-v7a`, `280M` `universal`).

---

## Installation

Download the matching APK for your device from the **[Releases](https://github.com/Yogesh-Champ/Kitsune-Vault/releases)** page (Android 8.0+ / API 26+):

| APK Variant | Best For |
|---|---|
| `Kitsune-Vault-arm64-v8a-release.apk` | Most modern 64-bit Android phones (recommended, smaller download) |
| `Kitsune-Vault-armeabi-v7a-release.apk` | Older 32-bit ARM processors / legacy Android phones |
| `Kitsune-Vault-x86_64-release.apk` | Android x86_64 tablets, Chromebooks, and emulators |
| `Kitsune-Vault-universal-release.apk` | All-in-one installer if you are unsure which CPU your device uses |

Open the downloaded APK on your device and allow installation from unknown sources when prompted.

---

## Building from Source

This repository is self-contained with `android-components` included directly (no submodules required).

### Prerequisites
- **JDK 25** (Eclipse Temurin recommended)
- **Android SDK** (`platforms;android-37.2`, `build-tools;37.0.0`, `ndk;30.0.16248370`)
- **Python 3** with `glean_parser~=22.1` (`./automation/iceraven/setup_venv.sh`)

### Steps
```bash
# 1. Set up Python environment for Glean code generation
./automation/iceraven/setup_venv.sh

# 2. Point Gradle to your Android SDK
echo "sdk.dir=$ANDROID_HOME" > local.properties

# 3. Build arm64-v8a Release APK (or assembleForkDebug for debug)
./gradlew app:assembleForkRelease -Dorg.gradle.java.home=$JAVA_HOME --no-daemon
```

The output APK will be generated under `gradle/build/app/outputs/apk/forkRelease/`.

---

## Project Architecture (Kitsune Vault Additions)

| Component | Role |
|---|---|
| `android-components/.../PrivateVaultStorage.kt` | Isolated `filesDir/vault_downloads`, nested folders, recursive move/rename/delete, `.nomedia`, `FileProvider` URIs, fast buffered import & Gallery export |
| `android-components/.../VaultOkHttpDownloadEngine.kt` | Embedded **OkHttp 5.5.1** 6-connection parallel `Range` downloader with HTTP/2 connection pooling & single-stream fallback |
| `android-components/.../HiddenSpaceStorage.kt` | Lock state, isolated `hidden_history.json`, hidden shortcuts, and separate Normal/Hidden custom wallpaper persistence |
| `app/.../browser/HiddenSpaceHomeOverlay.kt` | Frosted-glass Hidden Space start page with isolated shortcuts, history drawer, Vault shortcut, and Gallery/Vault wallpaper picker |
| `app/.../tabstray/ui/tabpage/HiddenTabsPage.kt` | Locked Hidden Space 3rd tab page and history clear controls inside the Tabs Tray |
| `android-components/.../DefaultDownloadFileWriter.kt` | `512 KB` buffered stream writing directly to private Vault storage |
| `android-components/.../FilePicker.kt` | Adds **Choose from Private Vault** to `<input type="file">` prompts |
| `app/src/main/assets/extensions/kitsune-media-fit/` | Built-in WebExtension restoring full video player sizing & controls on standalone media & cramped chat/web video previews |
| `app/.../settings/KitsuneVaultLabsFragment.kt` | Centralized Labs screen for Tor Mode, Vault Lock/PIN, Privacy Shield & storage cleanup |
| `app/.../components/TorProxyController.kt` | Lightweight Orbot/Tor SOCKS5 (`127.0.0.1:9050`) proxy controller with remote DNS & WebRTC leak blocking |
| `app/.../home/AnimeNewsRepository.kt` | Lightweight MyAnimeList/ANN RSS reader (15-min cache, Tor-aware) powering the Home **Anime News** cards |
| `app/.../vault/VaultLockManager.kt` | Salted SHA-256 PIN & Android Biometric lock manager for Private Vault |
| `app/.../vault/OmniVaultActivity.kt` | Jetpack Compose Vault Space, nested folders & move picker, auto-hide header/search, in-app photo/video Gallery (`VaultMediaViewer`), and Crop & Rotate editor (`VaultImageCropScreen`) |
| `app/.../components/DevicePrivacyShield.kt` | Anti-fingerprinting, phone/GPU/timezone/sensor masking, and WebRTC local IP leak protection |
| `app/.../settings/TrackingProtectionFragment.kt` | **Hide phone model & fingerprint** live toggle in Enhanced Tracking Protection |
| `app/.../settings/downloads/DownloadLocationManager.kt` | Defaults browser downloads to Private Vault storage |
| `app/src/forkRelease/res/` | Kitsune Vault anime ice-fox launcher, `#0F172A` splash screen (`ic_splash_logo.xml`), and wordmark branding |

---

## Support & Community

Need help, want to report a bug, or share feedback? Join our Telegram support group:

- **Telegram Support:** [t.me/lets_time_passs](https://t.me/lets_time_passs)
- **GitHub Issues:** [Kitsune-Vault Issues](https://github.com/Yogesh-Champ/Kitsune-Vault/issues)

---

## Credits & Acknowledgments

Kitsune Vault stands on the shoulders of these open-source projects:

- **[Iceraven Browser](https://github.com/fork-maintainers/iceraven-browser)** — Base browser fork, add-on collection support, and community patches maintained by **@forkmaintainers** and contributors.
- **[Mozilla Firefox for Android (Fenix)](https://github.com/mozilla-mobile/firefox-android)** — Upstream browser UI, state architecture, and features.
- **[Mozilla Android Components](https://github.com/mozilla-mobile/firefox-android/tree/main/mobile/android/android-components)** — Modular browser, downloads, prompts, and support components.
- **[Mozilla GeckoView](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/)** (`https://maven.mozilla.org/maven2/`) — The Gecko rendering engine powering web browsing and PDF/media rendering.
- **Omni Browser** — Design inspiration for the media-rich Private Vault workspace.

---

## License

This project is licensed under the **Mozilla Public License, v. 2.0 (MPL-2.0)** — see the [LICENSE](LICENSE) file for full details.
