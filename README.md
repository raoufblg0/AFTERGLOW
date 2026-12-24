# AFTERGLOW

A dark, orange-accented Android music player starter project built with Kotlin, Jetpack Compose and Media3 ExoPlayer.

## Features in this build
- Scans and plays audio files stored on the Android device.
- Searches tracks available through the Audius public API and streams the returned track URLs.
- Shows Audius artwork when the API provides it.
- Saves favorites (including saved Audius track details) between app launches.
- Creates playlists, adds local or Audius tracks, and saves playlists between app launches.
- Search and a compact in-app player.

## Requirements
- Android Studio (current stable version)
- Android SDK 35
- Internet connection for Gradle dependencies and Audius search/streaming

## Open and build
1. Extract this archive.
2. In Android Studio, open the `AFTERGLOW` folder.
3. Let Gradle sync and install any requested Android SDK components.
4. Choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. The debug APK is normally created at `app/build/outputs/apk/debug/app-debug.apk`.

## Notes
- Local tracks work offline. Audius search and streaming require an internet connection.
- Availability and playback rights depend on the individual tracks and Audius platform terms. This app does not fetch or redistribute Spotify/YouTube copyrighted catalogs.
- This is a starter build. It does not yet include a dedicated background playback service/notification, synchronized cloud playlists, or guaranteed album artwork for local files.
