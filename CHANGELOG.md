# Changelog

## v2.0.6 — Hidden Vault Pill Removal, News Race Fix & Settings Card Fix
- **Discreet Home (`Homepage.kt`):** Removed the **`Vault`** pill from the Normal Home screen (keeps sleek centered **`Wallpaper` | `Updates`** pills — Private Vault stays discreet inside Settings → `Kitsune Vault`).
- **News Hub race condition fix (`StoriesScreen.kt`):** Cancelled previous feed/genre requests on switch and guarded state writes so fast genre changes (e.g. `All → Action`) never display stale items or leave `Refresh` stuck.
- **Settings card polish (`SettingsFragment.kt`, `preference_category_kitsune.xml`, `preferences.xml`):**
  - Fixed `SettingsGroupCardDecoration` using `PreferenceGroupAdapter.getItem(pos) is PreferenceCategory` so each Settings section now renders in its own clean rounded `18dp` card below its header.
  - Added missing icon on **`DNS over HTTPS`** so every row aligns cleanly.

## v2.0.5 — Custom Wallpaper Toolbar Tabs & Menu Visibility Fix
- **Fixed invisible Tabs counter & 3-dot Menu on custom wallpapers (`HomeFragment`, `WallpaperToolbarScrim`):**
  - Provided `textColor = 0xFFFFFFFFL` in `LocalWallpaperState` when a custom gallery wallpaper is active so `HomeToolbarComposable`, `BrowserSimpleToolbar`, and `WallpaperToolbarScrim` all render crisp white **Tabs** counter, **3-dot Menu**, and status/navigation bar icons over a rich dark scrim.
  - Enabled `WallpaperToolbarScrim` whenever a custom wallpaper is active (`0.72` max / `0.44` mid alpha).
- **Settings card polish (`SettingsFragment`):** Slightly widened rounded group cards (`8dp` outer inset) for cleaner icon breathing room.

## v2.0.4 — Home Wallpaper Shadows & Modern Card-Grouped Settings
- **Home Screen Custom Wallpaper Contrast (`WallpaperBackground`, `Homepage`, `HomepageHeader`, `WordmarkAndLogo`, `TopSites`, `AddShortcutItem`):**
  - Strengthened vertical gradient scrim over custom gallery wallpapers.
  - Added frosted dark circular badges + `8dp` shadows behind the top-left **News** and top-right **Private** icons when a custom wallpaper is active.
  - Added crisp drop shadow + subtle circular glow behind the **Kitsune Vault** logo & wordmark.
  - Bumped shortcut circle elevation (`6dp → 12dp` + subtle border) and added white text with dark drop shadow on all shortcut labels.
- **Modern Card-Grouped Settings (`preferences.xml`, `preference_category_kitsune.xml`, `SettingsFragment.kt`):**
  - Added crisp vector icons on every visible Settings row (accent-tinted on the top **Kitsune Vault** section).
  - Grouped each Settings category inside rounded Material 3 cards (`18dp` corners, subtle border, hairline inner dividers) adapting cleanly to Light & Dark theme.

## v2.0.3 — Clean Settings Page Cleanup
- **Decluttered Settings (`preferences.xml`, `SettingsFragment.kt`):**
  - Removed the duplicate **`Kitsune Vault Labs`** entry under **Advanced** (was upstream `pref_key_firefox_labs`).
  - Removed the oversized **`Sign in`** promo card wedged between **Private Vault** and **General**.
  - Hidden unused clutter: **`Autofill`**, **`Translations`**, **`Page summaries`**, **`AI controls`**, **`Link sharing`**, **`Remote debugging via USB`**, and **`Gecko logs`** (debug toggles still appear if secret debug menu is unlocked).

## v2.0.2 — Clean Refresh, News Hub (Anime/Manga/Upcoming/Custom RSS), Tor & Firefox VPN Removed
- **Upgraded News Hub (`AnimeNewsRepository`, `StoriesScreen`, `StoriesFragment`):**
  - Removed the inline horizontal **Anime News** bar from Normal Home and moved everything into the dedicated **News** screen (top-left newspaper icon, synced with the toggle in **Settings → Home** and **Kitsune Vault Labs**).
  - Added **4 tabs**:
    - **Anime**: MyAnimeList RSS news with 16:9 covers (ANN fallback).
    - **Manga**: Anime News Network Manga / Comics / Novels feed with category badges.
    - **Upcoming**: AniList GraphQL upcoming anime release dates (SFW only, 17 genre chips, cover posters, format tags, tap to open).
    - **Custom**: User-added **RSS 2.0 / Atom** news sources with **`+ Add Source`**, 1-tap presets (`ANN All News`, `MyAnimeList`), source filter chips, and **Manage / Remove** dialog.
- **Removed Tor & Firefox VPN:**
  - Removed `TorProxyController`, `tor-android`, and `gpmaven` completely (cleaner, lighter APK with no dead proxy toggle).
  - Hidden Firefox **IP Protection / VPN** everywhere (**Settings**, **3-dot Menu**, and **Shield / Trust Panel**) so it no longer prompts for a Firefox account.
- **Clean Refresh & Easy Settings Access:**
  - Removed the duplicate **`+ Add Shortcut`** pill on Normal Home (keeping the circular **`+ Add shortcut`** icon plus frosted **`Wallpaper`**, **`Vault`**, & **`Updates`** pills — **`Updates`** opens GitHub Releases directly inside the browser).
  - Updated **Kitsune Vault Labs** (top of Settings) with **Vault Lock (PIN / Fingerprint)**, **Privacy & Browsing** (device shield + auto-hide toolbar), **News Hub** (toggle + `+ Add Source` / `Manage`), **Hidden Space** (`Clear Hidden Space History`), and **Storage & Shortcuts** (`Open Vault`, `Clear Cache`, `Reset Home Wallpaper`).
  - Added a direct **1-tap `Private Vault`** row right underneath **Kitsune Vault Labs** in Settings.
  - Moved custom disk/preference reads in `Homepage`, `StoriesScreen`, and `KitsuneVaultLabsFragment` onto `Dispatchers.IO` (`StrictMode` clean).

## v2.0.1 — Anime News Feed Replacing Upstream Stories
- **Replaced Firefox Stories / News with Anime News (`AnimeNewsRepository`, `HomeSettingsFragment`, `home_preferences.xml`, `Homepage.kt`):**
  - Replaced the upstream Pocket Stories toggle in **Settings → Home** with **Anime News** (public **MyAnimeList** RSS feed with **Anime News Network** fallback, 15-minute in-memory cache, sampled `LruCache` thumbnails, auto-paused when Tor Mode is ON).
  - Rendered sleek horizontal frosted **Anime News** cards (`Refresh`, cover image, 2-line headline, relative time) directly on the clean Normal Homepage.
  - Hidden unused **Privacy Report**, **Weather**, and **Sports (Wrexham)** toggles from Home Settings.

## v2.0.0 — Lighter Build, Kitsune Vault Labs, Tor Mode, Vault Lock/PIN & Streaming Move
- **Kitsune Vault Labs (`Settings → Kitsune Vault Labs`):**
  - Centralized all Kitsune Vault custom features into one clean Jetpack Compose screen (`KitsuneVaultLabsFragment`).
  - **Tor Mode ON/OFF (`TorProxyController`):** Routes browser traffic & DNS through local Tor/Orbot SOCKS5 (`127.0.0.1:9050`, remote DNS enabled, WebRTC disabled while ON) with live port status and **Open / Get Orbot** shortcut — 0 MB extra binary bloat.
  - **Private Vault Lock (`VaultLockManager`):** Optional salted SHA-256 PIN lock + Android **Biometric/Fingerprint** unlock, auto-lock on background, and **one-tap Lock icon** directly in Private Vault's top bar.
  - **Privacy & Experience Toggles:** Centralized **Hide phone model & fingerprint** (`DevicePrivacyShield`) and **Auto-hide address bar on scroll** switches.
  - **Storage Breakdown:** Live Private Vault + Browser Cache sizes with one-tap **Open Vault** and **Clear Cache**.
- **Move to Device Storage (Big Files like 12 GB):**
  - Added `PrivateVaultStorage.moveToGalleryOrDownloads()` with `StatFs` free-space pre-check, `1 MB` buffered streaming, live progress bar + **Cancel** button, size verification, and automatic deletion of the Vault copy once verified (with optional **Copy** choice).
- **Lighter & Cleaner App (~18–19 MB Smaller APKs):**
  - Added `localeFilters` (`en`, `en-rGB`, `en-rUS`) in `app/build.gradle`, cutting APK sizes from `132M → 114M` (`arm64-v8a`), `129M → 110M` (`armeabi-v7a`), `137M → 119M` (`x86_64`), and `298M → 280M` (`universal`).
  - Cleaned up Normal Home (removed promo banners, sports widget, setup checklist, trackers card, and collections promos) and added a quick frosted **Vault** pill alongside **Add Shortcut** & **Wallpaper**.
  - Simplified Private Vault layout (moved summary stats into the top bar subtitle, shortened item dropdown menus).
  - Hid unused Firefox Settings clutter (sign-in/promo cards, credit cards, link sharing, remote debugging/logs unless secret debug menu unlocked).
  - Throttled `kitsune-media-fit` `MutationObserver` (`300ms` debounce, `childList`-only, only runs when `<video>` nodes are inserted).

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
