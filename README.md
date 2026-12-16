# NOVA Browser

An early Android browser prototype with a built-in video player.

## Project source
The Android Studio source project is stored in `NOVA-Browser-Android-Project.zip` as four base64 parts:
- `source-archive.b64.part1`
- `source-archive.b64.part2`
- `source-archive.b64.part3`
- `source-archive.b64.part4`

GitHub Actions restores the archive, builds the Android debug APK, and uploads it as a workflow artifact.

## Current prototype scope
- Android System WebView browser
- In-memory multi-tab navigation
- Basic private tab mode (history is not saved; cookie isolation is not complete)
- Basic hostname blocklist (not equivalent to Brave Shields)
- Bookmarks, history, downloads
- Media3 player for direct media URLs and local video files
- Playback speed, seek/brightness/volume gestures and Picture-in-Picture where supported

## Limitations
This is an initial development build, not a production-hardened Chromium browser. DRM-protected streams, blob/MSE-based site video, and site-specific players may need to remain in the website player. Privacy mode is not fully isolated. Test before everyday use.

## Build
Open the extracted `nova-browser/` folder in Android Studio, or use the GitHub Actions workflow to build `app-debug.apk`.
