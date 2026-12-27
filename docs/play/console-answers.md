# Google Play Console: answers for Dial

Play Console → App content (Policy → App content). Answers match the code at 1.19.1 (flavor `play`, `main` at `2a58190`), rechecked 2026-12-27 against the code and `landing/privacy/` (effective 27 December 2026); see the audit at the end.

## Privacy policy
https://dial.piesio.cloud/privacy/

## Ads
No, the app does not contain ads.

## App access
All functionality is available without special access (no login).

## Content rating (IARC questionnaire)
- Category: "Utility, Productivity, Communication, or Other".
- Violence, sexuality, language, controlled substances, gambling: No to all. (Coffee is not a controlled substance; no alcohol recipes.)
- User interaction: **users can share content** (owner decision, 2026-12-27). What they share is what they make in Dial: a share link (a recipe or a brew, carried in the URL fragment after `#`, `https://coffee.piesio.cloud/s#…`), a brew card image, or the Brew Passport text. It leaves the device only through the Android share sheet, the clipboard or a file the user saves, to the app or person the user picks. Dial has no in-app chat, feed, profiles, comments or server that stores shared content. An opened link shows a preview first and saves a text-only copy (`verified: false`) only when the user taps Save; nothing is overwritten or started on its own.
- Community recipes (opt-in, off by default) are user submissions through a public GitHub issue form; a maintainer reviews each one before it enters `shared/community/recipes.json`. If the questionnaire asks about user-generated content shown in the app, answer yes and name this review.
- No location sharing; no digital purchases.
- Expected rating: Everyone / PEGI 3, with the interactive element "Users Interact". Copy the certificate Play shows after the questionnaire; this line is a forecast.

## Target audience and content
- Age groups: 18 and over (simplest; avoids the Families policy). The app is not designed for children.
- Appeals to children: No.

## Data safety
- Does your app collect or share any of the required user data types? **No.**
- Is all user data encrypted in transit? Answer only appears if you collect data; with "No" above it is skipped. (The community download is HTTPS.)
- Account creation: the app does not let users create an account.
- Data deletion URL: not required with no data collected.
Reason: everything stays on the device (settings, recipes, journal, beans and their stock, bean photos, water profiles, grinders and calibration, statistics); the only network call (community recipes, opt-in) downloads a public file and sends no user data. Google's guidance: data processed only on the device is not "collected".
- Bean photos: picked with the system photo picker (`PickVisualMedia`, no `READ_MEDIA_*` permission), downscaled and kept in `filesDir/bean-images`. Export leaves them out unless the user includes them.
- Share links, brew cards and Brew Passport: built on the device and sent only by the user's own action (share sheet, clipboard, saved file) to a recipient the user picks. The developer never receives them, and an opened link is decoded on the device: the payload stays in the URL fragment, which is not sent to any server. Google's Data safety guidance does not count a transfer the user starts and expects (sharing through another app) as "sharing", so no data type is declared.
- CSV exports (journal, history, coffees and stock, grinder observations) and JSON export are files the user saves through the system document picker (`CreateDocument`).
- App Links: Android and Google fetch `/.well-known/assetlinks.json` from coffee.piesio.cloud to verify the link; the system does this, not Dial, and no app data is sent.

## Government apps, financial features, health
No / none. Health apps declaration: not a health app.

## News app
No.

## Foreground service permissions
Permission `FOREGROUND_SERVICE_SPECIAL_USE`, task type: other (special use).
Description: "Coffee brew timer. While a brew runs, the service keeps a Live Update notification with the current pour step and its progress, and alerts the user at each timed step boundary (sound/vibration). It starts only when the user taps Start brewing and stops when the brew is paused or finished."
Video: Play asks for a short screen recording of the feature. Use `docs/play/media/fgs-demo.mp4` (Start brewing → notification with progress → pause stops the service).

## Wear OS
Advanced settings → Form factors → add Wear OS, upload `dial-wear-<version>.aab` on the same tracks. The two bundles share the package `app.dial.coffee`, so Play needs a distinct versionCode for each: the phone bundle uses `dialVersionCode`, the watch bundle `dialVersionCode + 1000000` (play flavor in `android/wear/build.gradle.kts`; `play-bundle.sh` prints both). The github flavor keeps `dialVersionCode` for both, because the phone's watch auto-update compares the codes. Wear OS needs its own screenshots (at least 1, 384×384 or larger, square, no device frame).

## Notifications permission (POST_PROMOTED_NOTIFICATIONS)
No declaration form; Live Updates are a normal permission on Android 16.

## Requirements audit (2026-12-27, version 1.19.1)

The build rows (target API, 16 KB, bundle contents) were checked on the built 1.12.3 bundles (`bundlePlayRelease`, `:wear:bundlePlayRelease`); the final audit rebuilt `bundlePlayRelease` at 1.19.0 (8.0 MiB phone, 2.6 MiB watch, no `REQUEST_INSTALL_PACKAGES`) but did not rerun the 16 KB check. The feature rows were rechecked against the 1.19.1 code on 2026-12-27. Recheck in Play Console before the first upload: the policy pages change.

| Requirement | Status |
|---|---|
| Target API: phone apps and updates must target API 36 (Android 16) since 31 Aug 2026; Wear OS apps API 35 | OK: phone `targetSdk 36`, watch `targetSdk 36` (min 33). |
| 16 KB memory page size (targets 35+) | OK: the only native library, `libandroidx.graphics.path.so` (4 ABIs), has 16 KB LOAD alignment and `zipalign -P 16` passes. |
| Android App Bundle, Play App Signing | OK: `scripts/play-bundle.sh` builds both AABs signed with the upload key and checks them. Play App Signing must get the existing `dial-release.jks` key through PEPK, or GitHub and Play installs cannot update each other. |
| `REQUEST_INSTALL_PACKAGES` (restricted; installing other packages is not an allowed core use) | OK: only in the `github` watch manifest; `play-bundle.sh` fails if it appears in a Play bundle. The phone never declares it. |
| Self-update / code from outside Play (Device and Network Abuse policy) | OK: `play` has no Kadb, no bundled watch APK, `BuildConfig.SIDELOAD = false` skips `WearUpdate.autoSync`, and the watch `Installer` ignores APK channels. |
| Foreground service `specialUse` (apps targeting 34+ declare each type in App content, with a description, user impact and a video) | Declared above. The manifest's `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` says the same. The service starts only from Start brewing and stops on pause or finish, as the policy requires (user-initiated, perceptible). Record `docs/play/media/fgs-demo.mp4` before submitting; it does not exist yet. Risk: Play may answer that a timer fits `shortService` or no FGS at all; the answer is that pour-over and immersion brews run 3–10 min and cold brew 16 h (57600 s) with an alert at each step, longer than the 3 min of `shortService`, and the user must hear the step while the screen is off. |
| Live Updates (`POST_PROMOTED_NOTIFICATIONS`) | Normal permission, no declaration. |
| `INTERNET` | Community recipes download only (opt-in, `AppState.kt`, the one `HttpURLConnection` in the app). Share links make no request: the app decodes the fragment locally. No data safety entry: no user data is sent. |
| Photo and video permissions policy | OK: bean photos use the system photo picker; the manifest declares no `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` or storage permission. |
| Android App Links (`autoVerify` on `https://coffee.piesio.cloud/s`) | `web/static/.well-known/assetlinks.json` holds the release certificate SHA-256. Play App Signing re-signs with the app signing key; because that key is the existing `dial-release.jks` (PEPK), the hash stays valid. If Play ever generates its own key, add its SHA-256 (Play Console → App integrity) to `assetlinks.json`, or links open in the browser. Verification on a device is unchecked (UV-07). |
| User-generated content policy | Shared links and cards travel outside Dial between people who choose to exchange them; Dial hosts nothing. Community recipes are reviewed by a maintainer before they ship, and each has "Report a problem" (GitHub issue form `report.yml`). |
| Data safety | "No data collected or shared" holds: no analytics, crash reporting, ads or account SDKs in the `play` dependency tree; bean photos, share links, brew cards and CSV stay on the device or leave it only by the user's own share or save. The Wear Data Layer carries only the brew step and pause/resume between the user's own devices through Google Play services; this is not a Play user-data type. |
| Wear OS distribution | Same package `app.dial.coffee`, same signing key, `com.google.android.wearable.standalone = false` (needs the phone app). Add the Wear OS form factor in Advanced settings and upload the watch AAB on the same tracks. Wear OS app quality review (WO-*) applies: square screenshots, works on round screens, no scrolling-only text cut off. |
| Personal developer account | Production needs a closed test with at least 12 testers opted in for 14 days in a row first. |
| Android developer verification (sideloading) | Not a Play requirement, but it affects the `github` flavor: since 30 Sep 2026 certified devices in Brazil, Indonesia, Singapore and Thailand block apps from unverified developers outside the advanced flow, worldwide in 2027. The Play developer account counts as verified; register the same package name and signing key there so the GitHub APK keeps installing. |
