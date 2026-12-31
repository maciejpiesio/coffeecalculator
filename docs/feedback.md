# Sound and haptics (Dial-Feedback)

Source package: `Dial-Feedback.zip` (prompt `Dial-Prompt.md`, `feedback.json`, 12 WAV, `render.py`, preview MP3).

## Files

- `shared/feedback/audio/dial_*.wav`: the 12 original samples, PCM 16-bit mono 48 kHz, unchanged. The only copy in the repo.
- `shared/feedback/feedback.json`: event → file, group, length, Android haptic, web vibration; timer waveforms for phone and watch.
- `shared/feedback/render.py`: the generator, kept as a source for later changes. The build never runs it.
- The preview MP3 (+7 dB) is not in the repo or in any app.
- Android: Gradle task `copyFeedbackAudio` copies the WAV into generated `res/raw` before resources merge (`app/build.gradle.kts`). The watch APK carries no WAV.
- Web: static `?url` imports in `web/src/lib/sensory.ts`. Vite gives hashed file names, so a new sample is a new URL and a new precache entry. `dial_tick.wav` (2.5 kB) is under Vite's 4 kB inline limit and lands in the JS chunk as a data URL; the other 11 are precached files (`generateSW` globPatterns include `wav`).

## One decision

`decide()` in `web/src/lib/feedback.ts` and `android/.../domain/Feedback.kt` (same vectors: `shared/test-vectors/feedback.json`). Input: event, origin (`user`, `timer`, `remote`, `restore`), success, monotonic time, preferences, capabilities, boundary key. Output: at most one sound and one haptic.

- Nothing for a failed action, a command from the watch, another tab, or a restore.
- `step` / `finish` carry the key `sessionId:signaled` or `sessionId:done`; a key sounds once, so a manual Next and the clock on the same target give one signal. The session's `signaled` index already prevents a backlog; the key is the second guard.
- `tick` / `mark` are quiet while a timer sample plays (its `durationMs`), at most one pulse per 80 ms and one click per 100 ms; skipped positions are never replayed. `mark` replaces `tick`: reaching the recipe value, or passing a multiple of 10 positions of the quantised index (`round(value / step)`; 0.1 g, 1 g or 0.01 oz). The visible 60-tick face is decoration, not a value scale, so the tenth position is the accent.
- Adapters are called after the decision; their errors are swallowed, so audio or vibration never stops a brew or a save.

Who calls it:

| Event | Web | Android |
|---|---|---|
| tick / mark | `DialControl.svelte` `emit` (drag, +/−) | `DialControl.kt` `emit` (drag, +/−, TalkBack slider) |
| select | Coffee/Water/Cup and 4:6 options, only on a change | same (`Segmented`, `Choice`) |
| on / off | `toggleFavorite`; Sound & vibration switches | favourite stars; Sound & vibration switches |
| save / reject | save copy, import (after the store confirms; nothing in temporary mode or for duplicates only) | save copy, import |
| start | `startBrew` when a session was created | `RecipeScreen` when `TimerState.start` returned true |
| pause / resume | `pauseBrew` / `resumeBrew` when the stored session changed | `SessionScreen` when `TimerState.pause/resume` returned true |
| step / finish | clock tab's `tick`; Next and Finish in the tab that sent them | `TimerState.tick` (service or screen), Next, Finish |

Typing a value in the dial field is silent. Opening a running timer, cancelling, dismissing the finish dialog, hitting the end of the dial range, changing the language, `initStorage`, attach after process death and recovery give nothing. Ending a session early gives no finish.

## Reliability (1.7.1)

- **Settings across tabs** (`settings.svelte.ts`): each page writes only the options it changed (`saveSettings`, merged into `cc.settings`) and takes every valid option another page changed from the `storage` event without writing it back; an unsaved local edit of another option is kept; the same option changed in two pages: the later write wins. localStorage has no cross-tab lock, so the read and write of one save run in one synchronous task.
- **PWA samples** (`audio.ts`): per sample and AudioContext generation, ready / loading / failed. `response.ok` is checked; one request per sample; a failure is retried on a later gesture or the `online` event after 1, 2, 4 … 30 s; an explicit preview retries its own sample at once and waits for nothing else. Step and finish load first, only switched-on categories load, a closed context is replaced, loads from an old context are dropped, a sample that arrives after its event is never played.
- **Restore** (`swiss.svelte.ts`, `TimerState.attach`): a restored, resumed or taken-over clock first moves the stored session to that moment silently (state, `signaled`, maybe done); only boundaries after it signal. A 120 s brew reopened after 1000 s ends as done with no sound or vibration.
- **SoundPool** (`feedback/Samples.kt`): a pool that cannot be built, a load id 0, an error status in the load callback and a failing play leave a failed sample, retried after the same 1–30 s backoff on a later warm or preview; late callbacks for dropped ids are ignored; nothing is queued. The pool lives for the process.

## Settings and defaults

| Setting | Web key (`cc.settings`) | Android pref (`cc`) | Web | Android |
|---|---|---|---|---|
| Touch feedback / Haptyka interfejsu | `touchHaptics` | `fb.touchHaptics` | on | on |
| Interface sounds / Dźwięki interfejsu (incl. start, pause, resume) | `uiSounds` | `fb.uiSounds` | off | off |
| Dial clicks / Dźwięk pokrętła (needs interface sounds) | `dialClicks` | `fb.dialClicks` | off | off |
| Brew sounds / Dźwięki parzenia (step, finish) | `brewSounds` | `fb.brewSounds` | on | **off** |
| Brew vibration / Wibracje parzenia | `brewVibration` | `fb.brewVibration` | on | on |

Android brew sounds are off so an update does not start playing sound for phone users who never had it (the PWA always beeped). Missing keys in an old profile take these defaults; only a present, invalid value is backed up as damage. A change applies to the next signal, also in a running session. The web takes switch changes from other tabs (`storage` event), never their effects. The watch has its own switch (idle screen, prefs `watch`/`vibrate`, default on); the protocol is unchanged.

Preview (test) plays one sample of a category regardless of its switch. Opening Settings plays nothing; switching a category off is silent.

## Platform differences

- **Android UI haptics** use Compose `LocalHapticFeedback` (`SegmentFrequentTick`, `SegmentTick`, `ToggleOn/Off`, `Confirm`, `Reject`); the system touch-feedback setting applies. Switch rows are `toggleable` rows with `Switch(onCheckedChange = null)`, so the component adds no second effect.
- **Android timer** waveforms: `VibratorManager`, `USAGE_NOTIFICATION`, default amplitude: step `[0, 42]`, finish `[0, 48, 95, 72]`.
- **Android sound** (1.7.3): two `SoundPool`s on the application context, loaded asynchronously only for switched-on categories (`AudioPolicy.toLoad`; turning Dial clicks on loads tick and mark at once). Interface: `USAGE_MEDIA` + `CONTENT_TYPE_SONIFICATION`, 2 streams, so Dial's switches and the media volume decide; Android's touch sounds setting (`SOUND_EFFECTS_ENABLED`) is for system UI clicks and is not consulted (before 1.7.3 it silenced every interface sound). Brew: also `USAGE_MEDIA` + `CONTENT_TYPE_SONIFICATION`, 1 stream (before 1.21.x it was `USAGE_NOTIFICATION_EVENT`, which Android mutes in vibrate mode). Both play on `STREAM_MUSIC` (`AudioPolicy.STREAM`), so the media volume decides. `AudioPolicy.block` suppresses both in silent mode, under Do Not Disturb (any filter above "all") and at media volume 0; vibrate mode does not block (owner's choice: Dial's sounds in vibrate mode). Neither takes audio focus, changes a volume or asks for a DND exception. Haptics stay when sound is blocked. A play that SoundPool refuses drops the sample, which is loaded again on its next use (within the 1–30 s backoff). Debug builds log `DialFeedback`: emit, policy decision and reason (ringer, filter, stream, volume), warm states and play results; release builds log nothing.
- **Notification** (1.7.3): 1.7.2 posted the running brew on `timer` at `IMPORTANCE_HIGH`, which could show a heads-up banner over the brew screen. A created channel's importance cannot be lowered, so the running brew now uses two channels on one notification id, chosen per post by `AppVisibility` (Activity lifecycle callbacks; a rotation is not a change; a screen lock is background): `timer_live` (`IMPORTANCE_LOW`) while Dial is on screen, never a banner on any device; `timer_bg` (`IMPORTANCE_DEFAULT`, no sound, vibration or light) in the background or locked, which never peeks but, unlike LOW, shows on the lock screen and expanded with progress and Pause (on API 36 a LOW notification goes to the Silent section and is hidden on the lock screen). `timer_paused` stays LOW. Migration (`TimerChannels.plan`, unit tested): a blocked `timer` keeps both new channels blocked, its lock-screen visibility carries over, then `timer` is deleted; an existing new channel is never recreated. The GROUP_ALERT_SUMMARY trick is gone. Live Update extras (ProgressStyle, `requestPromotedOngoing`, short critical text) are unchanged; both channels are above IMPORTANCE_MIN.
- **Watch**: haptic only, waveforms step `[0, 32]`, finish `[0, 38, 105, 52]`. Since 1.7.1 the phone adds `session` (the session UUID) and `boundary` (the 1-based step index) to `/dial/session`; the watch (`Buzz.kt`) stores `u:<session>|<boundary>` and buzzes only for a new session or a later boundary of the same one, so a repeated or re-delivered frame, pause, resume, a language change, a reconnect, a restart or an older frame after the end stay quiet. An older watch ignores the new fields; a frame from an older phone without them falls back to the title/step key. Watch Pause/Resume reach the phone as messages that never trigger phone UI feedback.
- **PWA audio**: one lazy `AudioContext`, unlocked in the capture phase of `pointerdown`/`pointerup`/`click`/`keydown` (a touch `pointerdown` is not user activation in Chrome); samples fetched and decoded off the hot path; a new `AudioBufferSourceNode` per play into one `GainNode` at 1.0. A sample that is not decoded yet is skipped. The context is never closed by ending a brew.
- **PWA vibration**: `navigator.vibrate` with `webVibrationMs` only when it exists; an empty pattern is no call (never a cancel), so tick and mark never vibrate in the PWA. iOS Safari and most desktop browsers have no vibration: the switches show as unavailable. A browser cannot see the phone's silent mode; Dial does not try.
- **PWA background**: only the tab holding the clock lease plays automatic signals; a tab that slept catches up silently. In a background tab signals are best effort.

## Size

- Phone release APK: 7 111 724 B unsigned (v1.6.0 signed: 6 844 256 B), about +267 kB; the WAV are 229 296 B stored. Watch APK: no WAV.
- Web build: 11 WAV files, 226 756 B, precached; `dial_tick.wav` inlined in JS (≈3.4 kB as base64).

## Device test (not done in CI)

Phone (CPH2581 or any Android 16), release APK:

1. Settings → Sound & vibration: defaults as in the table; opening plays nothing.
2. Preview each category; with the phone in silent mode, previews of sound play nothing, vibration still works.
3. Turn Interface sounds and Dial clicks on. Drag the dose dial slowly: a light tick per position, a stronger mark every 10 positions and at the recipe value. Fling fast: no buzz storm, no queued clicks after the finger stops.
4. Start a brew: one Confirm and (sounds on) one start sound, no step on top. Pause / resume: one each. Next: one step. Finish: two pulses and the finish sound once.
5. Let a step boundary pass with the screen off and the app in the background: one step signal, no notification sound next to it.
6. Do Not Disturb on: no sound, vibration stays. Music playing over Bluetooth: Dial never pauses it.
7. System touch sounds off: interface sounds and dial clicks still play (1.7.3); brew sounds play. Media volume at 0: interface and brew sounds silent.
8. Start a brew with Dial open and stay 60 s: no banner at the start or at the first step. Press Home: the notification shows progress, time and Pause; lock the phone: it is on the lock screen. Return: no banner, no reset.
9. Watch: one buzz per step, a distinct two-pulse end; reconnecting or reopening the watch app does not buzz; Pause on the watch gives no phone haptic. The watch switch turns its buzzing off.
10. Vibrate mode, media volume above 0, brew sounds on: start, step and finish sounds play, haptics unchanged. Silent mode: no sound.

PWA on a phone (Chrome, installed and in a tab): steps 1–4 with the web defaults; a second tab open on the brew screen: one signal per boundary.

Do not judge vibration strength on an emulator.

## Roll back

Revert the PR. Settings keys stay in old profiles and are ignored by an older version (web merges known keys; Android reads only the prefs it knows).
