# Audiora

Native Android music player with Cloudflare Workers, D1, and KV for the shared catalog.

## Projects
- `android/` is the Android app. Open it in Android Studio with JDK 17 and Android SDK 36.
- `studio/` is the admin dashboard and music service. Deploy with Wrangler after configuring your own D1 and KV bindings and setting the `ADMIN` secret.
- `updates/` contains the update service configuration. Signed APK files and release metadata are deployed separately.

Music files, artwork, admin credentials, signing keys, and built APKs are excluded from Git. Back up the release signing key outside this repository.

Historical source states are tagged `v2.1`, `v2.3`, `v3.0`, and `v3.1`. Tags represent code snapshots, not Google Play releases.
