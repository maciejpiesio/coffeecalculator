# Play screenshots and FGS video: plan

The phone and Wear OS screenshots were captured on 2026-12-31 (see Captured below); the FGS video exists only as a draft. Every image and the video must come from the real `play` build on a real device or emulator; never mock one up or reuse a web capture as an Android screenshot.

## Captured (2026-12-31)

- Build: `play` debug 1.21.0 from `d914b08` (`app.dial.coffee.debug`, debug-signed; the debug build shows no debug marking in the UI). Watch: `:wear` play debug 1.21.0 from the same commit.
- Phone: OnePlus CPH2581, Android 16, 1440×3168 at density 560 (the owner's display size), text size 1.0, Dial theme Light, Swiss palette, gesture navigation. System UI demo mode: clock 09:30, full battery.
- Files: `media/phone-<1..8>-<en|pl>.png`, 1440×3008 PNG (ratio 2.09), shot table below, app language EN and PL, metric. OxygenOS demo mode does not hide notification icons or a third-party status-bar overlay, so the 160 px status bar strip was cropped off each capture (owner's decision); the app UI is the unedited capture. Shot 2 has no Favourites section because no favourite was set. Shot 4 shows the brew time of a skipped-through session (1:05 EN, 0:58 PL).
- Demo data: the `seedJournal` set imported from a JSON file (Mine → Import JSON); the EN set was deleted before the PL set (Polish notes) was imported. Grinder Comandante C40 is the default.
- Wear OS: Samsung SM-L505F (Galaxy Watch, 438×438), app language EN. `media/wear-1.png` (idle screen, vibration switch) and `media/wear-2.png` (step 1 of Ultimate V60 mirrored from the phone, time left). The round display leaves black corners in the square capture; the time at the top is the app's own time text, the real time.
- FGS video: a 90 s draft (not in the repository) without shot-list steps 3 and 4, because the shade and the lock screen showed the owner's other notifications and locking needs the PIN; the Live Update itself is therefore not visible in it. Re-record those steps before uploading.

## Rules that apply (Google, read 2026-12-28)

Sources: Preview assets help (https://support.google.com/googleplay/android-developer/answer/9866151), Create and set up your app (…/answer/9859152), Wear OS app quality WO-G5 (https://developer.android.com/docs/quality-guidelines/wear-app-quality).

- App icon: 512×512, 32-bit PNG with alpha, at most 1024 KB. Ready: `docs/brand/icon-512.png` is 512×512 8-bit RGB without alpha; Play accepts it only if the Console does not insist on alpha. Export a 32-bit PNG from `docs/brand/icon.svg` if it refuses.
- Feature graphic: 1024×500, JPEG or 24-bit PNG without alpha. Made: `media/feature-graphic-en.png` and `media/feature-graphic-pl.png` (1024×500, 24-bit RGB); concept in `listing.md` §5. No "free", "new", "best" or calls to action.
- Phone screenshots: 2 to 8, PNG or JPEG, up to 8 MB each, each side 320–3840 px, the long side at most 2.3 × the short side; 9:16 portrait. A 1080×2400 capture (ratio 2.22) fits.
- Taglines: only if needed, at most 20 % of the image, no small text, no calls to action.
- Wear OS: at least 1, 1:1, at least 384×384, the app interface only: no device frame, mask, transparent background, extra text or graphics.

## Phone set (8 per language)

Device: the user's CPH2581 (Android 16) or a Pixel-class emulator at 1080×2400, the `play` debug or release build (`./gradlew installPlayDebug` in `android/`; the debug build installs as `app.dial.coffee.debug` next to the release build). Swiss palette, dynamic colour off, default text size, 3-button or gesture navigation as on the device. One set in English (app language EN, metric), one in Polish (PL, metric). Light theme except shot 3, which is the black brew screen by design.

Demo data: the same as the landing shots (`scripts/landing-shots.mjs` `seedJournal`): bean "Etiopia Guji" (light roast, washed, roasted 2026-12-12), grinder Comandante C40, three journal entries (Ultimate V60 15 g / 250 g rated 5 "balanced" and 3 "bitter", SOUP shot 22 g / 80 g rated 4 "strong"). On Android there is no seeding script: enter them by hand (three short brews, or Journal → add from the recipe screen) or import a JSON export made in the web app after running the same seed there (Mine → Import; the export carries `journal` and `beans`). Use only names, numbers and notes from this list, so the screenshots never show data the app cannot produce.

| # | Screen | Set-up | Caption (`listing.md` §4) |
|---|---|---|---|
| 1 | Recipe: Ultimate V60 (or SOUP shot), dose dial | Brew → V60 → Ultimate V60, dose 15 g | Any recipe, your dose |
| 2 | Brew home: My gear and the catalogue | Home after the three journal entries; Favourites folded | 57 recipes, 18 brew methods |
| 3 | Brew screen (1.20.0): ring, progress bar, step list | Start Ultimate V60, skip the countdown, capture during pour 2 (Bloom row done with a check, pour 2 current with the red rule) | Every step in view |
| 4 | Journal form at the end of a brew | Drawdown done → form open, rating 5, taste "balanced", grind "20 clicks" | Remember what worked |
| 5 | Journal entry with the next-brew suggestion | The 3-star "bitter" V60 entry, suggestion visible | One change for the next cup |
| 6 | Recipe grind range in clicks | Ultimate V60, grinder Comandante C40, grind row visible | Microns into clicks |
| 7 | Water: Holy Water, grams of each concentrate | Water tab, first recipe, 1 L | Brewing water, on purpose |
| 8 | Settings → General | Modules on, language, units | No account. No ads. No tracking. |

Before capturing: turn on System UI demo mode so the status bar shows a fixed clock and full battery and no notifications:

```
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
```

Capture: `adb exec-out screencap -p > docs/play/media/phone-<n>-<lang>.png` (create `docs/play/media/` then). Exit demo mode with `-e command exit`. Check each file's size with `file` (must stay within 320–3840 px and 2.3:1).

Captions are optional. If used, compose them above the capture in the feature-graphic style (Inter 800, ink on white, one red word), keep them under 20 % of the image height, and keep the capture itself unedited.

## Wear OS set (2)

Device: a Wear OS 5 emulator (`android-35-ext15;android-wear`, see CLAUDE.md) or a real watch, `:wear` play build. Capture with Android Studio → Running Devices → Take screenshot → "Play Store Compatible" (square, no mask), or `adb -s <watch> exec-out screencap -p` on a square emulator.

| # | Screen | Note |
|---|---|---|
| W1 | Idle screen with the vibration switch | Works on an emulator alone. |
| W2 | Running step with time left | Needs the phone session mirrored over the Data Layer, which the emulators cannot pair without the Play Store companion app (CLAUDE.md, Wear section). Capture on a real watch paired with the phone. |

No captions on Wear screenshots.

## Web shots are not Play shots

`scripts/landing-shots.mjs` captures the web app in headless Chrome for the landing page (`landing/assets/shots/<screen>-<lang>-<theme>.webp`). Those show the PWA, not the Android app, so they are not valid Play screenshots ("accurately depicts the app"). Use them only to choose framing and data.

## FGS video

Play asks for a link to a video that "should demonstrate the steps the user needs to take in your app in order to trigger the feature" (FGS help, https://support.google.com/googleplay/android-developer/answer/13392821, read 2026-12-28). Length: about 30–60 s; no narration needed.

Set-up: `play` build on the phone, English, light theme, sounds on, a short recipe (Ultimate V60 or SOUP shot). Show taps: `adb shell settings put system show_touches 1`.

Record: `adb shell screenrecord --time-limit 90 /sdcard/fgs-demo.mp4`, then `adb pull /sdcard/fgs-demo.mp4 docs/play/media/fgs-demo.mp4` (keep the file out of git if it is large; the Console needs only the link).

Shot list:
1. Open the recipe, tap Start brewing; the brew screen slides in.
2. Tap Start; the 3-2-1 countdown; the first step begins (this is when the service starts).
3. Press Home; pull down the shade: the Live Update with step progress and Pause.
4. Lock the phone; the Live Update on the lock screen; wait for a step boundary (sound and vibration).
5. Unlock, tap Pause in the notification: the running notification is replaced by the quiet paused one (the service has stopped).
6. Reopen Dial, resume, skip to the end, tap Drawdown done: the notification goes away.

Upload as an unlisted YouTube video (owner's account) and paste the link in App content → Foreground service permissions.
