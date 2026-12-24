# Staple App

The Android app on Warwick's phone for Staple: what needs him first, then what's happening, and a yes or no behind his fingerprint. Requirement: [warwickallan/staple#242](https://github.com/warwickallan/staple/issues/242). Its server side is [warwickallan/staple#241](https://github.com/warwickallan/staple/issues/241); both build to the phone contract written on those two issues.

## Install on the phone
1. **Tailscale on**, signed in to the same tailnet as Staple. Staple is only on the tailnet, so without it the app says "Can't reach Staple. Is Tailscale on?"
2. **A fingerprint set up** (Settings, Security). Decisions are signed with it; the app won't pair without one, and offers the screen to add it.
3. **Get the app:** on the phone, open https://github.com/FusionOSv2/staple-app/releases/latest/download/staple-app.apk. The first time, Android asks to allow installs from your browser: allow it once.
4. **Pair:** type Staple's address (https:// is added for you), tap Pair, and approve "Pair this phone?" on the board. Check that both key fingerprints on the board match the phone. The app moves on by itself within 10 seconds.
5. **Updates:** open the same link and install over the top. That keeps the pairing only while builds are signed with the stable key (see Build); a debug-signed build has to be uninstalled first, and then the phone pairs again.

The version (0.1.<build number>) shows at the top of every screen.

## How it works
- **First run:** enter the Staple server's private address (https only; https:// is added if left out). The app makes two ECDSA P-256 keys in Android Keystore, a device key and a decide key, sends both to the server to pair (`POST /api/phone/pair`, the second as `decideKey`), and waits on "waiting for your yes on the board". It shows a short fingerprint of each key, so the pairing request on the board can be matched with this phone. It checks again every 10 seconds, and on "Check now".
- **Home:** "Needs you" first, then "What's happening". It refreshes each time the app opens, and on pull-down. Tapping an item opens its link.
- **Approve or reject:** signed only by the decide key, which Keystore lets sign once per strong-biometric fingerprint and never otherwise. The server checks decide calls against that key alone, so a decision provably followed his fingerprint. Enrolling a new fingerprint invalidates the key, and the phone has to pair again. A release go-live is shown but stays a typed yes on the board for now.
- **Signing:** every call after pairing carries `X-Staple-Device`, `X-Staple-Time` and `X-Staple-Signature`: base64 of the DER ECDSA signature (SHA256withECDSA) over `METHOD\nPATH\nTIME\nsha256(body)`, where the hash is the lowercase hex of the exact body bytes (empty for GET). The public key is sent as base64 of its X.509 SubjectPublicKeyInfo. Redirects are never followed.
- **Notifications:** reuses the 30-minute WorkManager background feed check over the private network (no Google push, no new server call or account). Sends one summary notification ("N things need you", with the newest title) only for new items not already seen or notified, and tapping it opens Home. Asks once for Android 13+ notification permission with an explanation, works without it, and has its own toggle in the app (bell button on Home).
- **Widgets:** two for the home screen, fed by the same 30-minute check. **Staple** shows how many things need him and the newest one. **JARVIS** ([warwickallan/staple#404](https://github.com/warwickallan/staple/issues/404)) shows the count with two buttons, Talk and New chat. They open JARVIS's own page at `/?open=talk` and `/?open=new`; the link carries nothing else, and JARVIS does its own sign-in. The first tap asks for JARVIS's address, once; to change it later, use "JARVIS's address" in the app's menu. Before opening, the app checks once that JARVIS answers, and says so if it doesn't. A count more than 2 hours old isn't redrawn as a count, and the time always shows its day.
- **Kept on the phone:** the server address, JARVIS's address, device id, approval flag, last saved feed (so Staple opens straight into cached content before refreshing), notification toggle, whether the permission prompt was shown, and seen item ids. The keys never leave Keystore. "Start over" forgets the pairing, cache, and seen item ids, and keeps JARVIS's address.

## Build
GitHub Actions (`.github/workflows/android-build.yml`) runs the unit tests, JVM Compose UI tests, and Roborazzi screenshot tests (`recordRoborazziDebug`, kept as the `staple-app-screenshots` artifact on every PR and push to `main`), runs lint, builds the APK and keeps it as the `staple-app-apk` download. Each build of `main` is also published as a GitHub Release with `staple-app.apk` attached (the link above). The APK is signed with one stable key when the `STAPLE_KEYSTORE_B64` (a PKCS12 keystore), `STAPLE_KEYSTORE_PASSWORD`, `STAPLE_KEY_ALIAS` and `STAPLE_KEY_PASSWORD` secrets are set, and with the debug key otherwise. The version code is the run number, so each build installs over the one before. There's no committed Gradle wrapper: the workflow provides Gradle 8.13, as in fusion-health.

## Not yet
- Push alerts (Firebase): a later package; they need a new account and key.
