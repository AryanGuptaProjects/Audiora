# Audiora accounts and listener statistics

The v3.2 candidate uses the system browser for Google sign-in. After approving access, the listener taps **Return to Audiora** to finish on the original phone. The app stores its own session in private app storage. The Account tab shows the Google display name, profile photo, and a sign-out button. Signing out revokes that phone's session. Existing device playlists transfer to the first account used after upgrade.

## Release setup

1. Create a Google OAuth client of type **Web application** and add the exact authorized redirect URI `https://audiora-studio.aryangupta15096.workers.dev/auth/callback`. Configure the consent screen and enable the intended audience. In testing mode, add the accounts that will test the app.
2. From the Studio Worker directory, set `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` with Wrangler secret put or the Cloudflare dashboard. Keep the secret out of source control.
3. Apply `accounts.sql` to the existing audiora-catalog D1 database and deploy Studio, including the public Android App Links association file.
4. Install the signed candidate over v3.1 on a test phone. Verify the browser returns to the app, reopening preserves the session, the account photo loads, sign-out returns to the gate and a second account sees its own playlists. Check Studio's listener counts.
5. Publish the tested APK as Audiora-3.2.apk on the v3.2 GitHub Release with Android versionCode 14 using the release instructions in the root README.

## Reading the dashboard

Open Studio with the admin key. Listener activity shows registered accounts and distinct signed-in accounts active today, over seven days, and over thirty days. Expand the history for daily counts in UTC. Activity is recorded when the app opens online and periodically while it is in the foreground. Multiple phones using one account count as one listener. Users on earlier app versions are outside these metrics.

D1 stores the Google subject identifier, display name, photo URL, session token hashes, and dates of activity. Email is not requested. Music URLs retain the existing public distribution model.
