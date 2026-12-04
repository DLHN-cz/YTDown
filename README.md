# YTDown

Native Android app for downloading YouTube videos with yt-dlp. The interface is written in Java and saves downloaded videos to the device gallery.

## Features

- Paste a YouTube URL and download the video to `Movies/YTDown`.
- Choose the default quality: highest available, 1080p, 720p, or 480p.
- Receive shared YouTube links through Android's Share menu and start a download.
- View recent download history and open completed videos from the gallery.
- Check for stable yt-dlp updates in the app.
- Bundle yt-dlp 2026.11.23 as the default version. FFmpeg is provided by the Android wrapper library.

## Build

Open the project directory in Android Studio and let Gradle sync. The project uses the Gradle wrapper; on Windows, build a debug APK with:

```powershell
.\gradlew.bat assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. `local.properties`, which contains the local Android SDK path, is intentionally excluded from version control.

## Project details

- Application ID: `cz.middle.ytdown`
- Minimum Android version: Android 10 (API 29)
- Android wrapper and bundled FFmpeg: `youtubedl-android` 0.18.1
- Bundled yt-dlp: 2026.11.23

The project depends on third-party libraries. Review their licenses and terms before redistributing the app.
