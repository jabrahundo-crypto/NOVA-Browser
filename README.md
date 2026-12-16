# NOVA Browser

NOVA Browser is an early Android browser prototype with a built-in Media3 video player.

## Source archive
The Android Studio project is packed as an XZ-compressed TAR archive and stored in three base64 text parts:
- `source-archive.b64.part1`
- `source-archive.b64.part2`
- `source-archive.b64.part3`

GitHub Actions joins and restores these parts, builds the Android debug APK, and uploads the APK as a downloadable workflow artifact.

## Included in version 0.1.0
- Android System WebView browser and address/search bar
- In-memory multi-tab navigation
- Basic private tab mode (history is not saved; cookies are not isolated from normal tabs)
- Basic hostname blocklist (not equivalent to Brave Shields)
- Bookmarks, history and Android DownloadManager integration
- Built-in Media3 player for direct media URLs and local video files
- Playback speed, swipe seek/brightness/volume and Picture-in-Picture where supported

## Important limitations
This is an initial development build, not a production-hardened Chromium browser. DRM-protected streams, blob/MSE-based site video, and site-specific players may need to remain in the website player. Private mode is not fully isolated. The app has not yet been tested across physical Android devices.

## Build
Open the extracted `nova-browser/` folder in Android Studio, or use the Actions tab to download the `NOVA-Browser-0.1.0-debug` artifact after a successful build.
