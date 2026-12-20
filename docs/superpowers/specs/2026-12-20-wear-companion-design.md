# Wear OS companion, installed by the phone app (design)

Approved 2026-12-20.

## Intent

Dial is distributed through GitHub Releases and Obtainium, not Google Play. A Wear OS app normally reaches
the watch through Play, so without it the user would have to sideload the watch APK from a computer. The user
wants the phone app itself to put a matching ("synchronized") companion on the watch over wireless ADB, and
to keep it at the same version afterwards. On the watch, the user wants to follow the running brew.

## Goals

- The phone APK carries the watch APK. Settings → Watch installs it on the watch over wireless ADB
  (pairing code once), with no computer.
- After that, when the phone app is newer than the watch app, the phone sends the new APK over the Wearable
  Data Layer and the watch installs it (the user confirms on the watch). ADB stays as the fallback.
- The watch shows the phone's current brew session: recipe, step N/M, target text, step countdown, a
  progress ring, Pause/Resume. It vibrates on every step boundary and at the end, also when the watch app
  is closed (ongoing notification on the watch).

## Non-goals

- Browsing recipes or starting a brew from the watch.
- Tiles, complications, watch faces.
- Play Store distribution of the watch app (later, when Play happens).

## Anti-goals

- A third copy of the domain logic. The watch only displays text and times the phone computed.
- Anything that needs a computer for the normal flow.
- Breaking phone updates: `applicationId` stays `app.dial.coffee`.

## Constraints

- Same `applicationId` (`app.dial.coffee`, debug `.debug`) and the same signing key on phone and watch, or
  the Data Layer will not connect them.
- Phone `minSdk 36`. Watch `minSdk 33` (Wear OS 4), so Galaxy Watch 4+ and Pixel Watch are covered.
- Wireless ADB needs the watch and the phone on the same Wi-Fi, and Wireless debugging turned on.
- The Data Layer needs Google Play services on the phone and the watch paired through the watch's own phone
  app (Galaxy Wearable / Pixel Watch). Both are normal for Wear OS users.

## Approaches considered

1. **Phone installs over wireless ADB, updates over wireless ADB too.** One mechanism. But every update
   needs Wireless debugging on, the same Wi-Fi, and a new port lookup; watches turn Wi-Fi off to save
   battery. Updates would often fail.
2. **Essentials model: no ADB in the app.** First install by hand (computer or another app), updates over
   the Data Layer + `PackageInstaller` on the watch. Robust updates, but the first install is exactly what
   the user wants the phone to do.
3. **Picked: ADB for the first install, Data Layer for updates, ADB as fallback.** First install from the
   phone alone; updates do not need Wi-Fi debugging. Cost: two code paths and the Kadb dependency.

## Decisions

- ADB client: **Kadb** (`com.flyfishxu:kadb`, Apache-2.0, used by WearOS Toolbox). It does SPAKE2 pairing,
  TLS, and `install`. Its key goes to `filesDir/adb` through `OkioFilePrivateKeyStore`. Endpoints are found
  with the platform `NsdManager` (`_adb-tls-pairing._tcp`, `_adb-tls-connect._tcp`); the user can type
  `host:port` when discovery fails.
- Data Layer paths:
  - `/dial/session` (DataItem, phone → watch): `status` (`running|paused|done|none`), `title`, `step`
    ("2/5"), `target`, `stepEnd` (epoch ms, running), `stepLeft` (ms, paused), `stepLen` (ms), `seq`.
    Text is rendered on the phone in the phone's language.
  - `/dial/watch` (DataItem, watch → phone): `versionCode`, `versionName`, `canInstall`.
  - `/dial/pause`, `/dial/resume` (messages, watch → phone).
  - `/dial/apk/<versionCode>/<size>/<sha256>` (channel, phone → watch).
- The phone pushes `/dial/session` from `TimerState.set`, which already runs on every state change and on
  every step boundary.
- One version for both apps: `android/gradle.properties` holds `dialVersionCode` and `dialVersionName`;
  `scripts/release.sh` reads them from there.
- The `:app` build copies the matching `:wear` APK (debug into debug, release into release) into generated
  assets as `wear/dial-wear.apk`.
- Automatic sync: when the phone app starts and the watch reports a lower `versionCode`, the phone sends
  the APK once per version; Settings shows the state and a manual button.
- The watch UI is Compose for Wear OS Material 3, black with white ink and the red accent, system font
  (Inter is not bundled on the watch).

## Left to the builder

- Layout details of the watch screens and the phone Settings section, within the design rules.
- Error texts and retry handling.

## Verification

- Unit tests: session payload encoding, version comparison.
- Emulators: Kadb pairing and install from the phone emulator to a Wear emulator (pairing port forwarded
  through the host). The Data Layer cannot be paired between these emulators (no Play Store on the phone
  image), so updates over the Data Layer and the live session need a real watch.
