# Wear OS companion Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A `:wear` module that mirrors the phone's brew session, embedded in the phone APK and installed by the phone over wireless ADB, then kept at the phone's version over the Data Layer.

**Architecture:** Phone renders a small session payload and puts it on the Data Layer; the watch only displays it and sends pause/resume messages. The phone carries `dial-wear.apk` in its assets, installs it with Kadb (pair + TLS connect + install), and later streams it through `ChannelClient` to the watch, which installs with `PackageInstaller`.

**Tech Stack:** Kotlin, Compose (phone M3 1.5, watch `androidx.wear.compose:compose-material3:1.7.2`), `com.google.android.gms:play-services-wearable:20.0.1`, `com.flyfishxu:kadb:2.1.5`.

**Spec:** `docs/superpowers/specs/2026-12-20-wear-companion-design.md`

## Global Constraints

- `applicationId = "app.dial.coffee"` on both modules; debug suffix `.debug` on both; same signing config.
- Phone `minSdk = targetSdk = 36`; watch `minSdk 33`, `targetSdk 36`.
- One version: `android/gradle.properties` `dialVersionCode` / `dialVersionName`, read by both modules and `scripts/release.sh`.
- No domain logic on the watch. Every button gets `shapes = ButtonDefaults.shapes()` on the phone.
- UI strings in `values` (EN) and `values-pl` on both modules.

## Review Focus

- Watch app closed when a brew starts: the watch still vibrates on steps (listener service + ongoing notification).
- No watch paired / no Play services on the phone: Data Layer calls fail quietly, Settings shows "no watch", brewing is unaffected.
- Pairing code wrong or the pairing port expired: an error text, the form stays, nothing crashes.
- Session ends on the phone: the watch clears its screen and notification (`status = none`).
- Release build (R8) with Kadb/BouncyCastle: install path works on the release APK, not only debug.

---

### Task 1: One version source, `:wear` module skeleton, APK embedding

**Files:** Create `android/gradle.properties` entries, `android/wear/build.gradle.kts`, `android/wear/src/main/AndroidManifest.xml`, `android/wear/proguard-rules.pro`. Modify `android/settings.gradle.kts` (`include(":wear")`), `android/app/build.gradle.kts`, `scripts/release.sh`.

- [ ] Version from `gradle.properties` in both modules; `release.sh` reads it.
- [ ] `:app` copies `:wear:assemble<Variant>` output to generated assets `wear/dial-wear.apk`.
- [ ] Verify: `./gradlew assembleDebug` and `unzip -l app-debug.apk | grep wear/dial-wear.apk`.

### Task 2: Session payload (phone) + tests

**Files:** Create `app/src/main/java/app/coffeecalc/wear/WearFrame.kt`, test `app/src/test/java/app/coffeecalc/WearFrameTest.kt`.

**Produces:** `data class WearFrame(status: String, title: String, step: String, target: String, stepEnd: Long, stepLeft: Long, stepLen: Long)`; `fun wearFrame(s: Session?, now: Long, wall: Long, lang: String, units: Units): WearFrame`.

- [ ] Tests: null session → `status == "none"`; running at plan 0 → `step == "1/N"`, `stepEnd == wall + stepLen`; paused → `stepLeft > 0`, `stepEnd == 0`; done → `status == "done"`.

### Task 3: Phone Data Layer sync and commands

**Files:** Create `app/.../wear/WearSync.kt`, `app/.../wear/PhoneWearService.kt` (WearableListenerService). Modify `TimerState.set`, manifest.

- [ ] `WearSync.push(ctx)` puts `/dial/session` (urgent) from `TimerState.set`.
- [ ] Service handles `/dial/pause`, `/dial/resume`, `/dial/watch` data change (stores watch version).

### Task 4: Watch app

**Files:** `wear/src/main/java/app/coffeecalc/wear/{MainActivity,WatchState,WatchService,Installer}.kt`, resources.

- [ ] Screen: idle text, or title / step / target / countdown ring / Pause-Resume.
- [ ] Service: on `/dial/session` change vibrate when `step` changes or status becomes `done`; ongoing notification while running/paused; cancel on `none`.
- [ ] Publishes `/dial/watch` (versionCode, versionName, canInstall) on start and on `MY_PACKAGE_REPLACED`.
- [ ] Channel `/dial/apk/...` → file → SHA-256 check → `PackageInstaller` session.

### Task 5: Phone installer (ADB + Data Layer update) and Settings UI

**Files:** `app/.../wear/AdbInstall.kt`, `app/.../wear/WearUpdate.kt`, `app/.../ui/WatchSection.kt`; strings.

- [ ] Kadb key in `filesDir/adb`; NSD discovery of pairing/connect endpoints; manual `host:port`.
- [ ] Pair → connect → `install(apk, "-r")`; result text.
- [ ] Update over channel when watch `versionCode` < own; automatic once per version on app start.

### Task 6: Verify and document

- [ ] Phone + Wear emulators: Kadb pair (forwarded pairing port) + install from the phone app; watch app starts.
- [ ] Unit tests, lint, release build; release smoke test on emulator.
- [ ] CLAUDE.md section "Wear OS companion".
