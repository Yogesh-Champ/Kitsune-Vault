# Changelog

## v1.0.0 — Initial Kitsune Vault Release
- Forked from `fork-maintainers/iceraven-browser` (GeckoView 162).
- Added `PrivateVaultStorage` isolated internal download storage (`filesDir/vault_downloads` + `.nomedia`).
- Routed all browser downloads and long-press image saves to Private Vault by default (`DownloadLocationManager`, `DefaultDownloadFileWriter`, `DefaultDownloadFileUtils`, `AbstractFetchDownloadService`).
- Added `OmniVaultActivity` with 2-column grid/list toggle, async image/video/PDF thumbnails, category filters, search, rename, share, delete, and **Open in Browser Tab**.
- Added **+ Add Files** import flow (with optional original removal from public storage) and **Save to Gallery / Export to Public Downloads**.
- Integrated **Choose from Private Vault** into `FilePicker` (`<input type="file">`) via `FileProvider`.
- Rebranded app & Home tab wordmark to **Kitsune Vault** with custom anime kitsune + Vault lock icon.
