# Mozhou Reader · 墨舟

[中文](README.md) · [Download the latest APK](https://github.com/kdx0101/Mozhou-Reader/releases/latest)

Mozhou is an independently maintained Android novel reader based on [Legado](https://github.com/gedoor/legado). It combines ink landscapes and translucent controls with a choice of grid, list and 3D bookshelf layouts.

## Start reading

1. Under **Assets**, choose the APK named `Mozhou-V<version>.apk`. The build targets ARM64 devices running Android 5.0 or later.
2. Import local files from the bookshelf menu. To add an online source, long-press the layers icon in Discover and choose a link, a local file or a QR code. Tap the icon to manage sources.
3. Search by title or author across all sources, a group or a single source. Tap the middle of a page to open the reading controls. You can adjust typography, highlight dialogue, bookmark a page or listen to the book.

## Updates and privacy

Starting with V1.0.2, the app checks public GitHub releases without requiring an account. Open **我的 → 高级设置 → 应用管理** to check manually or turn off startup checks. After you approve a download, Mozhou verifies its size, digest, package, version and signing certificate before opening the Android installer.

Import only trusted sources that you have permission to access. Sources can run scripts and contact third parties. Edge speech sends the text being read to Microsoft. For local speech, choose an offline system voice. Back up your data locally or via WebDAV before switching devices.

## Development

Use JDK 17 and Android SDK 36. Run `./gradlew :app:assembleAppDebug -PnovelSlim=true` for a local build. Local builds use your own signing key. To update an installation from GitHub, use the signed APK from Releases.

See the [project guide](GLASS.md) and [GPLv3 license](LICENSE). Thanks to the authors and contributors of Legado.
