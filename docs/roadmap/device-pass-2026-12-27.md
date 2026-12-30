# Device pass, 2026-12-27

> Historical: baseline v1.19.0, superseded by docs/roadmap/pre-2.0-closure-status.md
> See [current closure status](pre-2.0-closure-status.md). Original dates, version scopes and ticket namespaces below remain historical; they do not certify HEAD.

Phone: OnePlus 12 (CPH2581), Android 16, ColorOS. Build: 1.19.1 release (`github` flavor, R8, signed), over wireless ADB. Font scale 0.95 normally, 2.0 for the large-text rows (restored afterwards). Bugs found here are fixed in 1.19.2.

| Row | What | Result |
|---|---|---|
| Start | Release build starts, What's new 1.19.1 pops up once | pass |
| UV-01 | Repeat of a legacy journal entry: disclosure shown, "Continue with the current recipe" restores 22 g / 80 g / 99 °C, "rebuilt from the current recipe" note | pass |
| UV-06 | Dial-in card after a sour brew: "Try 19 clicks, before 20", Why, Repeat with / without change | pass |
| Brew | OXO SOUP shot, full 0:40 run: Live Update `ProgressStyle` on `timer_live`, foreground service; Pause gives a quiet `timer_paused` notification and stops the service; in the background the channel is `timer_bg`; finish screen | pass |
| UV-07 | App Link `coffee.piesio.cloud`: `pm get-app-links` says verified with the release signature | pass |
| UV-07 | Share link on a cold start opens the share preview | pass |
| UV-07 | Share link while Dial is running | **fail**: dropped (MainActivity `standard` launch mode, no `onNewIntent`). Fixed in 1.19.2 (`singleTop`, `setIntent`) |
| UV-07 | Brew card (portrait, dark) renders; system share sheet opens with one image (cancelled, nothing sent) | pass |
| UV-04 | Water Lab: Holy Water GH 62 / KH 23; direct salts MgSO4·7H2O 0.153 g for 1 L with the small-mass warning | pass |
| UV-05 | Grinders page: list, µm per step, "estimated burr travel" label | pass |
| UV-12 | 200 % text, Brew home | **fail**: bottom bar labels broke mid-word (Parzen/ie, Dzienn/ik, Ustawi/enia). Fixed in 1.19.2 (one line, auto-size) |
| UV-12 | 200 % text, recipe screen | **fail**: unverified note squeezed beside its badge, mid-word break. Fixed in 1.19.2 (FlowRow, note wraps below) |
| UV-12 | 200 % text, brew screen | pass: clock whole, middle scrolls, buttons whole |
| UV-03 | Package photo added to a saved coffee on 1.19.3 (owner, 2026-12-28) | pass |
| UV-08 | Journal CSV export opened on the phone (owner, 2026-12-28): columns, ISO dates and Polish text correct in a second spreadsheet app. Google Sheets for Android reads a local CSV as Windows-1252 and ignores the BOM (shows `ï»¿id`, `klikÃ³w`); the file is valid UTF-8 with BOM as Excel needs, no change | pass |

Not done in this pass: UV-02 onboarding (would reset the owner's setup), TalkBack, UV-09 FIX-007 rows not listed above, UV-10 Wear, UV-11 web.

1.19.2 rows to recheck on the phone after release: warm share link, widget recipe while running, notification open-session, nav labels and the unverified row at 100 % and 200 %.
