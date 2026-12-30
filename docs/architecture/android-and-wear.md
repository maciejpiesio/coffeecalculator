# Android And Wear

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Android (android/)

- Phone: `minSdk = targetSdk = 36` (Android 16); watch: `minSdk = 33`, `targetSdk = 36`. This was the user's choice, so no compatibility code is needed.
- `compileSdk { version = release(37) { minorApiLevel = 1 } }`. Compose 1.13 and material3 1.5 require compileSdk 37.1 and AGP ≥ 9.1.
  - material3 1.4 is not an option: its Expressive APIs (`MaterialExpressiveTheme`, `ToggleButton`, `ButtonGroupDefaults`, `LargeFlexibleTopAppBar`, `LinearWavyProgressIndicator`, `MotionScheme`) are `internal` there.
- AGP 9 has **built-in Kotlin**. Do not apply `org.jetbrains.kotlin.android`. Only the `plugin.compose` and `plugin.serialization` plugins are applied, both at 2.5.0.
- Kotlin 2.5 pitfalls:
  - A constructor parameter named `context` that is used inside member functions must be a `val`. Otherwise it resolves to the stdlib `context()` function.
  - Property `var x` with `private set` clashes with a hand-written `fun setX()`. Name such functions `updateX()`.
- Shared data is served as assets straight from `../../shared/data` (`sourceSets["main"].assets.srcDir`). Do not copy the JSON files into `android/`.
- Unit tests read `../../shared` relative to the module dir. Gradle runs tests with working dir `android/app`.
- Local build on this Mac. The toolchain was installed with Homebrew: `openjdk@17`, `android-commandlinetools`, SDK platforms 36 / 37.0 / 37.1, build-tools 36.0.0 / 37.0.0, platform-tools.
  ```
  cd android
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
  ./gradlew testGithubDebugUnitTest testPlayDebugUnitTest assembleGithubDebug   # APK: app/build/outputs/apk/github/debug/app-github-debug.apk
  ```
  `local.properties` (gitignored) sets `sdk.dir=/opt/homebrew/share/android-commandlinetools`.
  Run the tests at the root with `testGithubDebugUnitTest testPlayDebugUnitTest` (what CI runs): the root name matches both `:app` and `:wear`. `testDebugUnitTest` is an alias in `app/build.gradle.kts` for both `:app` flavors only and skips the `:wear` tests (`BuzzTest`). Never use `test`: it also compiles the release variants (R8), which is slow.
- Store flavors (dimension `store`, both `:app` and `:wear`): `github` (GitHub Releases / Obtainium: bundled watch APK, Kadb, `REQUEST_INSTALL_PACKAGES` on the watch) and `play` (Google Play: none of these; Play installs and updates the watch app). Flavor code lives in `src/github`, `src/play` (`WatchInstall`, wear `Installer`); `BuildConfig.SIDELOAD` gates the watch auto-update. Never add sideloading to `play`.
- `Notification.Builder.setRequestPromotedOngoing` does not exist in SDK 36/37.1 stubs. The timer sets the extra `android.requestPromotedOngoing` instead, which is what `NotificationCompat` does.
- The app compiles and the unit tests pass (at 1.19.0: `:app` 237 per flavor, `:wear` 8 per flavor; web 3372). It runs on the user's CPH2581 (Android 16) over wireless ADB; see the [dated verification notes](../verification/history/2026-12-17-to-20.md) and [current device gaps](../roadmap/pre-2.0-closure-status.md).

Structure (`app/src/main/java/app/coffeecalc/`):
- `MainActivity.kt` holds `Dest` (sealed navigation keys: tabs, Search, AllMethods, Method, Recipe) and a saveable back stack (survives rotation). This follows the Navigation 3 model without the dependency. `ShortNavigationBar` has up to 5 tabs: Brew, Water, Journal, Mine, Settings (Water and Journal only while their module is on); it hides on Recipe and while the session covers the app. A back stack that holds a turned-off module falls back to Brew. `Launch` handles the widget (`recipe_id`) and notification (`open_session`) intents.
- `AppState.kt` is a singleton (`AppState.get(ctx)`):
  - It holds the catalog, settings and custom recipes, in SharedPreferences `cc`, exposed as Compose state.
  - `lastRecipeId` feeds the widget.
- `ui/Theme.kt` sets up `MaterialExpressiveTheme` with the expressive motion scheme.
  - The default is a fixed Swiss palette (white/ink + red `#E10600`). Dynamic color is opt-in in settings.
  - Inter TTF (400/600/700/800) lives in `res/font` (from `@expo-google-fonts/inter` 0.4.3, Inter 4.001); the OFL and MIT texts are in `res/raw` and shown in Settings → Licences. Letter spacing is stored in sp because M3 lerps label styles and cannot mix em and sp.
- `ui/Common.kt` has `Section` (2 dp rule + label), `Label`, `Badge`, `Choice` (connected `ToggleButton` group) and `NumberField`.
- `ui/RecipeScreen.kt`, `ui/WaterScreen.kt` and `ui/Screens.kt` (Brew list, Mine, Settings) are joined by focused Journal, Beans/BeanScreen, WaterLab, Grinders/GrinderLab, Stats, SharePreview/ShareSheet and SessionScreen files.
- Language switching goes through the platform `LocaleManager.applicationLocales`. `generateLocaleConfig = true` and `res/resources.properties` set the default locale to `en`. UI strings live in `res/values` (EN) and `res/values-pl`.
- Timer:
  - `timer/TimerState.kt` holds the one `Session` (domain, explicit RUNNING/PAUSED/DONE, `SystemClock.elapsedRealtime`). Compose, the notification and the brew signals all read it; `tick()` gives at most one signal per boundary, through `feedback/Sensory.kt` (keyed `sessionId:signaled|done`). `start()` gives no signal (the screen emits `START`); `pause()`/`resume()` return whether they changed the session, and only the screen confirms (the watch and the notification action stay quiet). Every state change is persisted (`swiss.v1.session` with the boot count): after process death the session continues; after a reboot or a clock jump it comes back paused with a resume/discard dialog.
  - `timer/TimerService.kt` is a foreground service of type `specialUse`, running only while the session runs. It posts an Android 16 **Live Update**: `Notification.ProgressStyle` with one segment per step, the Bundle extra `android.requestPromotedOngoing = true` and `setShortCriticalText`, plus a Pause action. Pausing stops the service and leaves a quiet notification (channel `timer_paused`); `onDestroy` never changes the session. Channels (1.7.3, `timer/TimerChannels.kt`): `timer_live` (LOW) while Dial is on screen and `timer_bg` (DEFAULT, silent) otherwise, picked per post by `timer/AppVisibility.kt`; the old HIGH `timer` channel is migrated (blocked stays blocked, lock-screen visibility kept) and deleted. Never post the running brew on a HIGH channel.
  - `ui/SessionScreen.kt` is the full-screen brew view on black (`CoffeeTheme(brew = true)`); keep-screen-on only while it is visible and running.
  - The Play Store needs a written justification for `specialUse`. The manifest property already contains one.
- `ui/Onboarding.kt` (web `lib/Onboarding.svelte`, logic `lib/onboarding.ts`) is the first-run setup (1.13.0, UX-001): 3 optional screens with Skip (methods, grinders, modules + language/units/hardness), then "To start with": one starter recipe per chosen method (`starterRecipes`: first verified recipe of the method in catalog order, else its first; vectors `shared/test-vectors/starter-recipes.json`). No account, no permission prompt.
  - It shows while the pref `onboarded` is false. The Settings button "Show introduction" opens it again.
  - `Root` in `MainActivity` keeps the flag in `rememberSaveable`, because a language change recreates the activity.
  - Its controls come from `ui/Prefs.kt`, which Settings uses too. Change a preference control there once.
- Hidden brew methods are stored in the pref `hidden` (Android, string set) and in `settings.hidden` (web). The Brew list skips them, and groups with no visible method.
- What's new (`ui/Changelog.kt`, `domain/Changelog.kt`): after an update the app pops up the running version's `changelog.json` entry once (pref `whatsnew.seen`). "Don't show again" and the switch in Settings → What's new set pref `whatsnew` false; the same section lists every version. A first install marks the version seen when onboarding finishes. `release.sh` uses the entry as the GitHub release notes.
- `widget/BrewWidget.kt` is a Glance widget that shows the last opened recipe. `RecipeScreen` updates it on open.

## Wear OS companion (android/wear)

Design: `docs/superpowers/specs/2026-12-20-wear-companion-design.md`.
- `:wear` has the same `applicationId` (`app.dial.coffee`, debug `.debug`) and the same signing key as `:app`, or the Data Layer will not connect them. Watch `minSdk 33`.
- Only the `github` phone APK carries the watch APK (`androidComponents` excludes non-github variants): `EmbedWearApk` in `app/build.gradle.kts` copies `:wear`'s APK of the same build type to generated assets `wear/dial-wear.apk`. Debug builds carry the unminified ~30 MB watch APK; release carries ~2 MB.
- GitHub flavor first install: Settings → Watch → "Install over wireless debugging" (`ui/WatchSection.kt`, `wear/AdbInstall.kt`). Kadb (`com.flyfishxu:kadb`, Apache-2.0) pairs with the 6-digit code (SPAKE2, its key in `filesDir/adb/adbkey`), connects over TLS and runs `cmd package install`. `NsdManager` fills in `_adb-tls-pairing._tcp` / `_adb-tls-connect._tcp`. Kadb's `spake2-java` comes from JitPack, scoped to group `com.github.Flyfish233` in `settings.gradle.kts`.
- GitHub flavor updates: `WearUpdate.autoSync` on app start reads the watch's `/dial/watch` DataItem and, when it is older, streams the APK over `ChannelClient` `/dial/apk/<code>/<size>/<sha256>` once per version. The watch (`Installer.kt`) checks size and hash and commits a `PackageInstaller` session; the user confirms on the watch (a notification if the activity cannot start).
- Watch startup publishes `canInstall=false` in Play without querying `PackageManager.canRequestPackageInstalls` (Play does not declare `REQUEST_INSTALL_PACKAGES`). Only the GitHub flavor queries that permission; version publication failures leave the brew screen available. Flavor JVM tests exercise the permission boundary with a throwing platform callback.
- Watch signals: haptic only, waveforms from `shared/feedback/feedback.json` `timerPatterns.wear` (copied in `Watch.kt`, `FeedbackTest` checks them), its own switch (prefs `watch`/`vibrate`, idle screen). No WAV on the watch.
- Live session: `TimerState.set` calls `WearSync.push`, which puts `/dial/session` (rendered text + wall-clock step end; `wearFrame` in `wear/WearFrame.kt`, tested in `WearFrameTest`). The watch has no domain logic. Its `WatchService` buzzes once per new step and at the end, and keeps an ongoing notification; Pause/Resume are messages `/dial/pause`, `/dial/resume` handled by `PhoneWearService`. Path strings exist in both modules (`Paths`): phone `android/app/src/main/java/app/coffeecalc/wear/Watch.kt`, watch `android/wear/src/main/java/app/coffeecalc/wear/Watch.kt`; change them together. Keep `PhoneWearService` and watch `WatchService` callback/manifest entry points.
- Frame order (wear schema revision 3): `seq` is a revision counter persisted in phone prefs `wear`/`rev` (`WearSync.nextRev`), seeded once from the wall clock so it stays above the wall-clock `seq` of phones up to 1.20, then +1 per put; never the wall clock. The watch (`Mirror.kt`) keeps the newest frame per producer node (item host) and shows the selected phone's (a connected node, nearby first); cached loads and callbacks both go through `Mirror.put`, a deleted item drops that node. A frame without `seq` (0) is taken as legacy.
- Commands: Pause/Resume go only to the node that produced the shown frame, with payload `v1\n<session>\n<seq>` (`commandPayload` / `parseCommand`). `PhoneWearService` applies one only when the session id and the last published revision (`WearSync.rev`) match (`commandApplies`), so a delayed or repeated command never pauses a newer session or undoes a later action; otherwise, or when nothing changed, it republishes the current frame as the reply. Legacy (empty payload from a watch up to 1.20): applied to the current session, the phone's only one.
- Verified on emulators (2026-12-20): pair + install from the phone app (debug and release, R8) to a Wear OS 5 emulator, with the pairing and connect ports forwarded through the host (`adb -s <watch> forward tcp:37000 tcp:<port>`, phone uses `10.0.2.2`); reinstall without a code; watch UI running/paused. The `android-wear-signed` images do not authorize the host adb; use `android-35-ext15;android-wear`. Not verified: the Data Layer (session mirror, pause/resume, updates), because the emulators cannot be paired without the Play Store companion app. Needs a real watch.
