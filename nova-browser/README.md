# NOVA Browser — Android starter build

NOVA Browser is an early Android browser prototype using Android System WebView for browsing and AndroidX Media3/ExoPlayer for direct media playback.

## Included in this first development build

- Dark, minimal browser home screen and address/search bar
- Multiple in-memory tabs
- Basic private-tab mode (does not save history and disables normal cache)
- Bookmarks and browsing history
- DownloadManager integration
- Basic built-in ad/tracker hostname blocklist (toggleable)
- Built-in Media3 video/audio player for direct media URLs and locally selected videos
- Playback speed, seek, brightness and volume gestures
- Picture-in-Picture where Android supports it
- GitHub Actions workflow to build a debug APK

## Important limitations

- This is not a Chromium fork and does not yet have Brave's full ad-blocking engine or filter-list compatibility. The initial blocklist is intentionally small and may miss ads/trackers or occasionally affect site behavior.
- Private tabs in this prototype do not have a fully isolated WebView cookie store. They avoid recording history and disable the normal cache, but cookies are not isolated from regular tabs. Do not treat this first build as a high-assurance privacy browser.
- The built-in player handles direct media URLs and local video files. DRM-protected streams, encrypted services, `blob:`/Media Source streams, and some site-specific players must continue using the website's own player.
- External subtitle-file selection and persistent background playback are not included in this first prototype. Embedded subtitles depend on the media stream/container.
- Android System WebView availability and version affect website compatibility.

## Build

Open this folder in Android Studio (Hedgehog or newer), allow Gradle sync, then run the `app` configuration on an Android device (Android 8.0/API 26 or newer).

Or push the project to a GitHub repository. The included workflow builds `app-debug.apk` and uploads it as the `nova-browser-debug-apk` workflow artifact.
