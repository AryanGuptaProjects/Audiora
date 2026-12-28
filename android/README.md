# Audiora native Android app

Version 2.1 is a native Java Android application. It does not include or use HTML, JavaScript, WebView, Tailwind, or network code.

Inter and Plus Jakarta Sans are bundled locally with their licenses in app/src/main/assets. Home uses locally indexed tracks in title order for Trending Songs. The carousels show up to 100 songs and artists. Long press a card for playlist and like actions.

## Music and storage

Audiora requests audio-library permission, lists audio indexed by Android MediaStore, and plays it from existing files on the phone. It does not copy or upload music. Playlists and likes are saved in the app's private SharedPreferences storage. Android backup is disabled. Uninstalling the app removes its playlists and likes but does not remove the phone's audio files.

Playback currently runs in the Activity, so it may stop when the Activity is destroyed. Background playback and media notifications are not implemented yet. Queue ordering is kept in memory for the current session. The native interface follows the supplied Audiora design but is not a pixel-identical reproduction of the HTML prototype.

## Permissions and security

The only requested permissions are READ_MEDIA_AUDIO on Android 13 and newer and READ_EXTERNAL_STORAGE on Android 12 and older. There is no INTERNET permission. The launcher Activity is the only exported component. The APK is signed locally for sideloading, and is not verified by Google Play.

No app can guarantee perfect security. Review the source and test on your own Android 17 device before relying on it.

## Build

The project targets Android API 36 and supports API 23 and newer. Open it in Android Studio and build an APK, or use a local Android SDK with aapt, javac, d8, zipalign, and apksigner. A new signing key produces an APK that cannot update the supplied APK in place.
