# Audiora

Audiora is a native Android music player with a shared online catalog. The app is written in Java. Audiora Studio is a browser dashboard for publishing songs and editing their details. Cloudflare Workers serves the dashboard and media, D1 stores song details, and Workers KV stores audio and artwork.

## Repository layout and versions

| Path | Purpose |
| --- | --- |
| `android/` | Native Android app and Gradle project |
| `studio/` | Admin dashboard, catalog API, streaming Worker, and D1 schema |
| `updates/` | Separate Worker configuration and version file for APK updates |

`main` holds the latest source, v3.1. Each earlier version has its own branch and matching tag. Branches and tags are source snapshots. The latest installable APK is attached to the [v3.1 GitHub Release](https://github.com/AryanGuptaProjects/Audiora/releases/tag/v3.1).

| Version | Branch | Main change |
| --- | --- | --- |
| 2.1 | `version/2.1` | Native playback of music on the phone |
| 2.3 | `version/2.3` | Online version check for APK updates |
| 3.0 | `version/3.0` | Shared catalog, artwork, and admin dashboard |
| 3.1 | `version/3.1`, `main` | Catalog reloads when the app opens, with no refresh button |

Tags `v2.1`, `v2.3`, `v3.0`, and `v3.1` mark the same code milestones. Historical branches do not contain songs or APK binaries.

## Install Audiora on an Android phone

**[Download Audiora v3.1 APK](https://github.com/AryanGuptaProjects/Audiora/releases/download/v3.1/Audiora-3.1.apk)**

1. Open the download link on your Android phone and save `Audiora-3.1.apk`.
2. Open the APK from your browser's downloads or the Files app.
3. If Android asks, allow that browser or Files app to install this APK. Review the prompt and approve installation.
4. Open Audiora with an internet connection. The shared library loads when the app opens. Close and reopen it after new songs are published.

If Android says the app cannot be updated, the installed copy may have a different signing certificate. Check that you are using the official release asset linked above. Back up any local likes and playlists before uninstalling an older copy, since uninstalling removes that app data. If Android reports a security warning or a crash, stop and report the exact message and your Android version. The current v3.1 APK was compiled and signed, but it has not been tested on the owner's Android 17 phone.

The [Releases page](https://github.com/AryanGuptaProjects/Audiora/releases) is the place to look for future APK downloads. A source ZIP from a branch or tag is code and will not install on a phone.

## How the music reaches listeners

1. An administrator uploads an MP3 and optional cover through Audiora Studio.
2. The Worker saves the file in KV and its title, artist, album, duration, and file reference in D1.
3. The Android app fetches published songs from `/tracks` when it starts or returns to the foreground.
4. Playback uses `/audio/{id}`. Byte range requests support seeking. Artwork uses `/cover/{id}`.

Adding or editing a song changes the shared catalog without a new APK. In v3.1, close and reopen Audiora to see catalog changes. Published audio URLs are public to anyone who has the link.

## Build the Android app

Open `android/` in Android Studio. Install JDK 17, Android SDK 36, and the SDK 36 build tools, then sync Gradle. Run the app on a test device. For distribution, use **Build → Generate Signed Bundle / APK**.

The application ID is `com.audiora.player`. Increase `versionCode` and update `versionName` in both `android/app/build.gradle` and `android/app/src/main/AndroidManifest.xml` for each release. Retain the same signing certificate to install over an older release. Back up the signing key outside this repository. A different certificate may require users to uninstall first, which removes the app's local likes and playlists.

The catalog address is in `android/app/src/main/assets/catalog.properties`. The update and artwork addresses are currently in `MainActivity.java`. Change all three when using another Cloudflare account or domain. The catalog URL validation currently accepts HTTPS `workers.dev` hosts.

Test catalog loading, artwork, playback, seeking, offline behavior, and an upgrade from an older signed APK on a phone before distributing a release. SDK compilation does not establish that it works on every Android version. Testing on the owner's Android 17 phone has not been recorded here.

## Set up the shared library

The current deployment uses the Cloudflare D1 database `audiora-catalog` and a Workers KV namespace. Their binding IDs are in `studio/wrangler.toml`. For a new Cloudflare account, create your own D1 database and KV namespace, replace those IDs, and run `studio/schema.sql` against D1. This creates the `library` table. An older `tracks` table may exist from a previous prototype, but this version reads `library`.

From `studio/`, run `npm ci`. Create a long random admin key and store it as the Worker's `ADMIN` secret with `npx wrangler secret put ADMIN`. Deploy with `npx wrangler deploy`. Never commit the key or put it in an APK, URL, or public issue. The dashboard asks for the key on each page load. `/admin/*` requires it. Published `/tracks`, `/audio/{id}`, and `/cover/{id}` requests do not.

In the dashboard, choose an MP3 of at most 25 MiB and an optional cover, then enter a title and artist. The dashboard converts uploaded covers to JPEG. It can edit details, hide a song, preview playback, or delete a song and its stored files. Keep separate backups of the originals. Hiding removes a track from the catalog and public media endpoint.

The dashboard sets a 950 MB limit for saved songs and covers, leaving headroom under KV's current 1 GB free storage allowance. Cloudflare also has free request, read, and write limits. At a limit, uploads or playback may fail until usage falls or a quota resets. No provider guarantees a free plan forever. Check [Workers KV pricing](https://developers.cloudflare.com/kv/platform/pricing/) and [Workers pricing](https://developers.cloudflare.com/workers/platform/pricing/) before operating at scale.

## Publish app updates

Every distributed v3.1 APK checks `https://audiora-updates.aryangupta15096.workers.dev/release.json` when Audiora opens. The deployed `updates/` Worker reads this repository's latest published GitHub Release. If its Android `versionCode` is higher than the installed app's, Audiora shows a download prompt. The listener taps **Download**, opens the APK, and approves Android's installation prompt. Android does not silently replace an APK. The update check needs internet access and a working update service.

To release a code change to existing users:

1. Increase `versionCode` in `android/app/build.gradle` and `android/app/src/main/AndroidManifest.xml`; also set the new `versionName`. Each release needs a larger code than 13 and than every previous release.
2. Build and test the APK, including installation over the previous release. **Sign it with the same certificate as v3.1.** Keep the private signing key safe and outside GitHub; losing it prevents a normal in-place upgrade.
3. Push the source to `main`. Optionally preserve a `version/X.Y` branch and `vX.Y` tag as done for earlier versions.
4. Publish a **non-draft, non-prerelease** GitHub Release for the new tag. Upload the signed APK as `Audiora-X.Y.apk` (for tag `vX.Y`) or `Audiora-N.apk` (where `N` is its `versionCode`). Put `Android versionCode: N` on its own line in the release description. Example for a hypothetical v3.2 with code 14: `Android versionCode: 14` and asset `Audiora-3.2.apk`.
5. Check the live `release.json` URL above: it should show `{"versionCode":N}`. Check that `https://audiora-updates.aryangupta15096.workers.dev/releases/Audiora-N.apk` leads to that GitHub asset. Open an older installed Audiora APK with internet access and confirm the prompt and in-place installation.

The Worker caches GitHub's response for up to five minutes, so a new Release may take a few minutes to appear. If GitHub cannot be reached, the Worker falls back to the bundled v3.1 version file. A Git commit or source ZIP alone cannot update installed Android apps: publish a signed APK Release for each app update. Song and artwork changes in Audiora Studio are shared through the online catalog without a new APK.

## Security and privacy

- Git excludes songs, covers, admin credentials, signing keys, APKs, Wrangler state, dependencies, and build outputs.
- The Android manifest allows HTTPS internet access and disables cleartext traffic and Android backup.
- Published songs can be accessed through direct links. Publish files you have permission to distribute.
- The admin key grants control over catalog edits and deletion. Rotate the secret if it is exposed.
- Likes and playlists remain on each device and do not sync between listeners.
- Cloudflare binding IDs and Worker addresses in source identify resources. They are not credentials.
