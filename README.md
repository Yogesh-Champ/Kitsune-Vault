<p align="center">
  <img src="docs/icon.png" width="128" height="128" alt="Kitsune Vault Logo" />
</p>

<h1 align="center">Kitsune Vault</h1>

<p align="center">
  <strong>Privacy-first Android browser built on Iceraven &amp; Mozilla GeckoView with an isolated Private Download Vault and Omni-style Vault Space.</strong>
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

**Kitsune Vault** is an open-source fork of **[Iceraven Browser](https://github.com/fork-maintainers/iceraven-browser)** powered by **Mozilla GeckoView** and **Mozilla Android Components**. It keeps **all** of Iceraven's full-browser capabilities intact—extensions/add-ons, tab management, bookmarks, history, reader mode, Enhanced Tracking Protection, and customization—while replacing public downloads with an **isolated Private Download Vault** and adding an **Omni Browser-inspired Vault Space**.

---

## Key Features

### 1. Isolated Private Download Vault (Hidden from Android Gallery)
- All browser downloads and long-press **Save Image** actions stream directly into app-private internal storage (`Context.filesDir/vault_downloads` with a `.nomedia` marker).
- Bypasses `android.app.DownloadManager`, `MediaStore`, and `MediaScannerConnection` so downloaded photos, videos, PDFs, and files **never appear in your Android Gallery or public Downloads folder**.

### 2. Omni-Style Private Vault Space (`OmniVaultActivity`)
- Open anytime via **Menu → Downloads → Open Vault Space** (plus a live **Private Vault Storage** summary card at the top of Downloads).
- **Grid & List Views:** Toggle between a 2-column thumbnail grid and a detailed list view.
- **Async Local Thumbnails:** Generates sampled thumbnails in memory (`LruCache`) for **Images** (`BitmapFactory`), **Videos** (`MediaMetadataRetriever`), and **PDFs** (`PdfRenderer`).
- **Category Filters & Search:** Filter by **All**, **Images**, **Videos**, **Documents**, or **Other**, and search by filename.
- **Add / Import Files from Phone:** Tap **+ Add Files** to import existing photos, videos, PDFs, or documents from your device into the private vault—with an optional **Remove Original** prompt to move items out of the public Gallery.
- **Save to Gallery / Export:** Explicitly export any item (or multi-selected batch) back to public storage on demand—images go to `Pictures/Kitsune Vault` (`MediaStore.Images`), videos to `Movies/Kitsune Vault` (`MediaStore.Video`), and documents/archives to public `Downloads` (`MediaStore.Downloads`).
- **Open in Browser Tab:** Open downloaded images, videos, PDFs, or HTML/text files directly in a new **Kitsune Vault** tab, or open externally via `FileProvider`.
- **Rename, Share & Delete:** Full file management inside isolated storage.

### 3. Direct File Upload from Private Vault
- When any website triggers a file upload (`<input type="file">`), Kitsune Vault offers **Choose from Private Vault** alongside **Device Files / Camera**.
- Selected files (single or multiple, with MIME type filtering) are shared directly to the page via `FileProvider` (`content://`) without copying them to public storage.

---

## Installation

1. Download `Kitsune-Vault-arm64-v8a-release.apk` from the **[Releases](https://github.com/Yogesh-Champ/Kitsune-Vault/releases)** page.
2. Open the APK on your Android device (Android 8.0+ / `arm64-v8a`) and allow installation from unknown sources when prompted.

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
./gradlew app:assembleForkRelease -PbenchmarkTest
```

The output APK will be generated under `gradle/build/app/outputs/apk/forkRelease/`.

---

## Project Architecture (Vault Additions)

| Component | Role |
|---|---|
| `android-components/.../PrivateVaultStorage.kt` | Manages `filesDir/vault_downloads`, `.nomedia`, `FileProvider` URIs, device-to-vault import, and Gallery/Downloads export |
| `android-components/.../DefaultDownloadFileWriter.kt` | Streams downloads directly to private vault storage without `MediaStore` or `MediaScannerConnection` |
| `android-components/.../DefaultDownloadFileUtils.kt` | Resolves, renames, deletes, and creates `FileProvider` URIs for vault files |
| `android-components/.../FilePicker.kt` | Adds **Choose from Private Vault** to `<input type="file">` prompts |
| `app/.../settings/downloads/DownloadLocationManager.kt` | Defaults browser downloads to Private Vault storage |
| `app/.../vault/OmniVaultActivity.kt` | Jetpack Compose Omni-style Private Vault UI (grid/list, thumbnails, filters, import, Save to Gallery, picker mode) |
| `app/.../downloads/listscreen/*` | Integrates Private Vault header card, **+ Add Files**, **Save to Gallery**, and **Open in Browser Tab** into Iceraven Downloads |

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
