# Google Play Console: answers for Dial

Catalogue counts (2026-12-30; generated from `shared/data`, checked by `node scripts/catalog-counts.mjs --check`): 58 recipes, 18 brew methods, 34 grinders, 24 converting models, 10 notation-only models, 5 water recipes. Verification states: 20 primary recipes, 8 verified-core recipes, 6 secondary recipes, 8 adapted recipes, 13 generic recipes, 1 experimental recipe, 2 unverified recipes.

Play Console → Monitor and improve → Policy and programs → App content. Answers match the `play` flavor at **1.20.0** (versionCode 37 phone, 1000037 watch; `main` at `3f27f3d`), rechecked on **2026-12-28** against the play manifests, the code, the merged manifests of the built bundles (see "Built bundles" below) and `landing/privacy/` (effective 27 December 2026). Policy facts come from the Google pages listed under "Sources", read 2026-12-28. Recheck in Play Console before the first upload: the policy pages change.

Version at the closure HEAD (2026-12-30): **1.21.0**, versionCode 38 phone, 1000038 watch, not built for Play, released or uploaded. Since `3f27f3d` the manifests changed only in a comment and `android/app/build.gradle.kts` gained only instrumentation-test dependencies, so the permissions, SDK levels and dependency tree below still describe HEAD. The "Built bundles" table is the 1.20.0 build: rebuild and recheck it for the version that is uploaded.

Order in the Console: Ads, App access and Privacy policy come first, because the Content rating help page names them as prerequisites of the "Target audience and content" section.

## Privacy policy
https://dial.piesio.cloud/privacy/

Required even though Dial collects nothing: "even developers with apps that do not collect any user data must complete this form and provide a link to their privacy policy" (Data safety help, read 2026-12-28).

## Ads
No, the app does not contain ads.

## App access
All functionality is available without special access (no login, no account, no paid feature).

## Content rating (IARC questionnaire)
Steps (Content rating help, read 2026-12-28): App content → Content rating → Start; enter the email IARC writes to; pick the category; answer; review the calculated ratings on the Summary page; Submit. One draft at a time. A later update that changes an answer needs a new questionnaire.
- Category: "Utility, Productivity, Communication, or Other".
- Violence, sexuality, language, controlled substances, gambling: No to all. (Coffee is not a controlled substance; no alcohol recipes.)
- User interaction: **users can share content** (owner decision, 2026-12-27). What they share is what they make in Dial: a share link (a recipe or a brew, carried in the URL fragment after `#`, `https://coffee.piesio.cloud/s#…`), a brew card image, or the Brew Passport text. It leaves the device only through the Android share sheet, the clipboard or a file the user saves, to the app or person the user picks. Dial has no in-app chat, feed, profiles, comments or server that stores shared content. An opened link shows a preview first and saves a text-only copy (`verified: false`) only when the user taps Save; nothing is overwritten or started on its own.
- Community recipes (opt-in, off by default) are user submissions through a public GitHub issue form; a maintainer reviews each one before it enters `shared/community/recipes.json`. If the questionnaire asks about user-generated content shown in the app, answer yes and name this review.
- No location sharing; no digital purchases.
- Expected rating: Everyone / PEGI 3, with the interactive element "Users Interact". Copy the certificate Play shows after the questionnaire; this line is a forecast. The help page does not list the questions, so the exact wording of the sharing question was not confirmed.

## Target audience and content
- Age groups: 18 and over (simplest; avoids the Families policy). The app is not designed for children.
- Appeals to children: No.

## Data safety
- Does your app collect or share any of the required user data types? **No.**
- Is all user data encrypted in transit? Only asked when data is collected; with "No" above it is skipped. (The community download is HTTPS.)
- Account creation: the app does not let users create an account.
- Data deletion URL: not required with no data collected.

Why "No" holds (Data safety help, read 2026-12-28: "'Collect' means transmitting data from your app off a user's device"; data "only processed locally on the user's device and not sent off device does not need to be disclosed"; a transfer "based on a specific user-initiated action, where the user reasonably expects the data to be shared" is not sharing):
- Everything stays on the device: settings, recipes, journal, beans and their stock, bean photos, water profiles, grinders and calibration, statistics.
- The only request Dial makes is the community download (opt-in, `AppState.kt`, the one `HttpURLConnection` in the app): a GET of a public file from raw.githubusercontent.com, at most once a day, with no user data.
- Bean photos: picked with the system photo picker (`PickVisualMedia`, no `READ_MEDIA_*` permission), downscaled and kept in `filesDir/bean-images`. Export leaves them out unless the user includes them.
- Share links, brew cards and Brew Passport: built on the device and sent only by the user's own action (share sheet, clipboard, saved file) to a recipient the user picks. The developer never receives them, and an opened link is decoded on the device: the payload stays in the URL fragment, which is not sent to any server.
- CSV and JSON exports are files the user saves through the system document picker (`CreateDocument`).
- Wear OS: the Data Layer (`play-services-wearable`) carries the current brew step and pause/resume between the user's own phone and watch. Nothing reaches the developer.
- App Links: Android and Google fetch `/.well-known/assetlinks.json` from coffee.piesio.cloud to verify the link; the system does this, not Dial, and no app data is sent.
- No analytics, crash reporting, ads or account SDK in the play dependency tree (`android/app/build.gradle.kts`: Compose, Glance, kotlinx-serialization, play-services-wearable; Kadb is `githubImplementation` only).

## Government apps, financial features, health
No / none. Health apps declaration: not a health app.

## News app
No.

## Foreground service permissions
Play asks, per type (FGS help, read 2026-12-28): the use case from a preset list, a description of the functionality, the user impact if the system defers the task and if it interrupts it, and a link to a video. Only `TimerService` has a type; the WorkManager `SystemForegroundService` that Glance brings in has no `foregroundServiceType`, and Dial never calls `setForeground`, so nothing else is declared.

- Permission and type: `FOREGROUND_SERVICE_SPECIAL_USE`, `specialUse`. Use case: Other (special use).
- Description: "Coffee brew timer. The user opens the brew screen and taps Start; after a 3-second countdown, which can be turned off, the brew begins and only then does the service start. While it runs, the service keeps a Live Update notification with the current pour step and its progress, and alerts the user at each timed step boundary with a sound and vibration, including while the screen is off. After the planned end it keeps counting until the user taps Drawdown done, or ends by itself 30 minutes later. Pausing or finishing the brew stops the service."
- User impact if deferred: "The step alert would come late: the user pours at the wrong time, which changes how the coffee tastes. Steps are timed to the second (for example a 45 s bloom, then a pour)."
- User impact if interrupted: "The brew loses its timer and its step alerts mid-brew; the user cannot tell when to pour next or when the brew ends, and the journal records a wrong brew time."
- Why not another type (if the reviewer asks): `shortService` stops after about 3 minutes (FGS types page, read 2026-12-28); pour-over and immersion brews run 3–10 min and cold brew is planned at 16 h, with an alert at each step. No other defined type fits a user-started timer. The manifest's `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` reads "Coffee brew timer: alerts the user at each timed pour step."
- Lifecycle in the code (`timer/TimerService.kt`, `TimerState.kt`): opening the brew screen only prepares a pending start (`TimerState.pending`, in process, no service); `TimerService.sync` starts the service only once the session is RUNNING, after Start and the countdown; `startForeground` with `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`, then `stopSelf` as soon as the session is not RUNNING; `onDestroy` never changes the session. A session restored after process death is re-synced from `MainActivity` (the app is on screen).
- Video: not recorded yet. Plan and steps: `screenshots.md` → "FGS video". The help page only says "Include a link to a video" and that it "should demonstrate the steps the user needs to take in your app in order to trigger the feature"; an unlisted YouTube link is the usual choice.

## Notifications permission (POST_PROMOTED_NOTIFICATIONS)
No declaration form; Live Updates use a normal permission on Android 16.

## Wear OS
Test and release → Advanced settings → Form factors → Add form factor → Wear OS; opt in and agree to the Wear OS review policy; add Wear OS screenshots to the listing; upload `dial-wear-<version>.aab` on the same tracks (Packaging guide, read 2026-12-28).
- Same package `app.dial.coffee` and the same signing key as the phone (WO-G7). `uses-feature android.hardware.type.watch` without `required="false"` and `com.google.android.wearable.standalone = false` are in the built watch manifest.
- versionCode must be unique across form factors: phone `dialVersionCode` (38 at HEAD, 37 in the 1.20.0 bundles), watch `dialVersionCode + 1000000` (1000038, 1000037 in the 1.20.0 bundles; play flavor in `android/wear/build.gradle.kts`; `scripts/play-bundle.sh` checks both). The github flavor keeps `dialVersionCode` for both, because the phone's watch auto-update compares the codes.
- The packaging guide names these rejection reasons: no "Wear OS" in the listing, no Wear screenshot, layouts not made for round screens. `listing.md` keeps a Wear OS section; screenshots: `screenshots.md`.
- Wear screenshots: 1:1, at least 384×384, app interface only, no device frame, mask, transparent background or extra text (Preview assets help and WO-G5).
- The watch app has no tile and no complication, so the listing names none (WO-G2).

## Built bundles (2026-12-28, 1.20.0)

`./gradlew :app:bundlePlayRelease :wear:bundlePlayRelease` in `android/` (JDK 17), unsigned in this worktree (`jarsigner -verify`: "no manifest"; `scripts/play-bundle.sh` signs and verifies on the owner's machine). Merged manifests read with `aapt2 dump xmltree` (build-tools 37.0.0); bundletool is not installed, so APK sizes per device were not computed.

| | Phone `app-play-release.aab` | Watch `wear-play-release.aab` |
|---|---|---|
| Size | 8,404,252 bytes (8.0 MiB) | 2,722,129 bytes (2.6 MiB) |
| versionCode / name | 37 / 1.20.0 | 1000037 / 1.20.0 |
| minSdk / targetSdk / compileSdk | 36 / 36 / 37 | 33 / 36 / 37 |
| Permissions | `POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `VIBRATE`, `INTERNET` (Dial); `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED` (WorkManager, via Glance); `app.dial.coffee.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (androidx core, signature) | `VIBRATE`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `app.dial.coffee.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` |
| `REQUEST_INSTALL_PACKAGES` | absent | absent |
| Foreground service types | `TimerService`: `specialUse` with the subtype property; WorkManager `SystemForegroundService`: none | none |
| Native code | `libandroidx.graphics.path.so` (4 ABIs), ELF LOAD alignment 16384 in every ABI | same library, 16384 |
| Sideloading code | no Kadb, no `assets/wear/dial-wear.apk` | play `Installer` ignores APK channels |

None of the extra permissions needs a Console declaration: `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK` and `ACCESS_NETWORK_STATE` are normal permissions that WorkManager uses to reschedule Glance's widget updates.

## Requirements audit (2026-12-28, version 1.20.0)

| Requirement | Status |
|---|---|
| Target API (Target API help, read 2026-12-28): phone apps and updates API 36 or higher since 31 Aug 2026; Wear OS API 35 or higher since 31 Aug 2026 | OK: phone `targetSdk 36`, watch `targetSdk 36` (min 33). The Wear quality page still says API 34; the Play help page is newer and stricter. |
| 16 KB memory page size (targets 35+) | OK on the 1.20.0 bundles: ELF LOAD alignment 16384 for all 8 `.so` files. Zip alignment of the generated APKs is Play's job and was not checked here (bundletool not installed); the 1.12.3 audit passed `zipalign -P 16`. |
| Android App Bundle, Play App Signing | `scripts/play-bundle.sh` builds both AABs signed with the upload key and checks them. Play App Signing must get the existing `dial-release.jks` key through PEPK (owner decision), or GitHub and Play installs cannot update each other. |
| `REQUEST_INSTALL_PACKAGES` (restricted) | OK: absent from both built play bundles; only the `github` watch manifest has it, and `play-bundle.sh` fails if it appears. |
| Self-update / code from outside Play (Device and Network Abuse policy) | OK: `play` has no Kadb, no bundled watch APK, `BuildConfig.SIDELOAD = false` skips `WearUpdate.autoSync`, the watch `Installer` ignores APK channels, and Settings → Watch only says "Install or update Dial from Google Play on the watch". |
| Foreground service `specialUse` | Declared above; manifest subtype matches; user-started and perceptible (Live Update). Video still to record. Risk: Play may answer that a timer fits `shortService`; the answer is above. |
| Live Updates (`POST_PROMOTED_NOTIFICATIONS`) | Normal permission, no declaration. |
| `INTERNET` | Community recipes download only (opt-in). Share links make no request: the app decodes the fragment locally. |
| Photo and video permissions policy | OK: system photo picker; no `READ_MEDIA_*` or storage permission in the merged manifest. |
| Android App Links (`autoVerify` on `https://coffee.piesio.cloud/s`) | `web/static/.well-known/assetlinks.json` holds the release certificate SHA-256. Play App Signing re-signs with the app signing key; because that key is the existing `dial-release.jks` (PEPK), the hash stays valid. If Play ever generates its own key, add its SHA-256 (Play Console → Test and release → App integrity) to `assetlinks.json`, or links open in the browser. Device check of a Play install: not done; check a cold start and a warm start (Dial already running), since the earlier device pass used no Play-signed install. |
| User-generated content | Shared links and cards travel outside Dial between people who choose to exchange them; Dial hosts nothing. Community recipes are reviewed by a maintainer before they ship, and each has "Report a problem" (GitHub issue form `report.yml`). |
| Data safety | "No data collected or shared" holds; reasons above. |
| Wear OS distribution | Same package and key, non-standalone, unique versionCodes, Wear OS named in the listing. Round-screen layout (WO-V16: content inside a 192 dp circle, nothing cut off) was checked on a Wear OS 5 emulator only (2026-12-20); the Data Layer mirror needs a real watch. |
| Personal developer account (Testing requirements help, read 2026-12-28) | Production needs a closed test with at least 12 testers opted in for at least 14 days in a row; then Dashboard → Apply for production (review usually 7 days or less). Steps: `checklist.md`. |
| Android developer verification (sideloading) | Not a Play requirement, but it affects the `github` flavor: since 30 Sep 2026 certified devices in Brazil, Indonesia, Singapore and Thailand block apps from unverified developers outside the advanced flow, worldwide in 2027 (from the 1.19.1 audit; not reread on 2026-12-28). The Play developer account counts as verified; register the same package name and signing key there so the GitHub APK keeps installing. |

## Sources (read 2026-12-28)

- Create and set up your app (name 30, short 80, full 4000; 2–8 phone screenshots): https://support.google.com/googleplay/android-developer/answer/9859152
- Add preview assets (icon, feature graphic, screenshots, Wear OS screenshots, taglines): https://support.google.com/googleplay/android-developer/answer/9866151
- Metadata policy (no emoji, no "#1"/"best"/"new" in the title, no keyword repetition): https://support.google.com/googleplay/android-developer/answer/9898842
- Foreground service and full-screen intent requirements: https://support.google.com/googleplay/android-developer/answer/13392821
- Foreground service types (specialUse, shortService): https://developer.android.com/develop/background-work/services/fgs/service-types
- Data safety section: https://support.google.com/googleplay/android-developer/answer/10787469
- Content rating requirements: https://support.google.com/googleplay/android-developer/answer/9859655
- Target API level requirements: https://support.google.com/googleplay/android-developer/answer/11926878
- Wear OS app quality: https://developer.android.com/docs/quality-guidelines/wear-app-quality
- Packaging and distributing Wear OS apps: https://developer.android.com/training/wearables/packaging
- Testing requirements for new personal developer accounts: https://support.google.com/googleplay/android-developer/answer/14151465

Not found on these pages: the 500-character limit of release notes (the Console enforces it) and the IARC question texts.
