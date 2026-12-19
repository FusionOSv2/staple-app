# Staple App

The Android app on Warwick's phone for Staple: what needs him first, then what's happening, and a yes or no behind his fingerprint. Requirement: [warwickallan/staple#242](https://github.com/warwickallan/staple/issues/242). Its server side is [warwickallan/staple#241](https://github.com/warwickallan/staple/issues/241); both build to the phone contract written on those two issues.

## How it works
- **First run:** enter the Staple server's private address (https only). The app makes two ECDSA P-256 keys in Android Keystore, a device key and a decide key, sends both to the server to pair (`POST /api/phone/pair`, the second as `decideKey`), and waits on "waiting for your yes on the board". It shows a short fingerprint of each key, so the pairing request on the board can be matched with this phone. It checks again every 10 seconds, and on "Check now".
- **Home:** "Needs you" first, then "What's happening". It refreshes each time the app opens, and on pull-down. Tapping an item opens its link.
- **Approve or reject:** signed only by the decide key, which Keystore lets sign once per strong-biometric fingerprint and never otherwise. The server checks decide calls against that key alone, so a decision provably followed his fingerprint. Enrolling a new fingerprint invalidates the key, and the phone has to pair again. A release go-live is shown but stays a typed yes on the board for now.
- **Signing:** every call after pairing carries `X-Staple-Device`, `X-Staple-Time` and `X-Staple-Signature`: base64 of the DER ECDSA signature (SHA256withECDSA) over `METHOD\nPATH\nTIME\nsha256(body)`, where the hash is the lowercase hex of the exact body bytes (empty for GET). The public key is sent as base64 of its X.509 SubjectPublicKeyInfo. Redirects are never followed.
- **Kept on the phone:** the server address and device id. The keys never leave Keystore. "Start over" forgets all of them.

## Build
GitHub Actions (`.github/workflows/android-build.yml`) runs the unit tests and lint, builds the APK and keeps it as the `staple-app-apk` download, on every push to `main` and on pull requests. The APK is signed with the debug key; a release key needs Warwick's yes. There's no committed Gradle wrapper: the workflow provides Gradle 8.13, as in fusion-health.

## Not yet
- Push alerts (Firebase): a later package; they need a new account and key.
