# Google Play submission: owner checklist

Only the owner can do these steps: they need the Play Console account, the signing key or a device. Prepared on 2026-12-28, moved to 1.21.0 on 2026-12-30, for version **1.21.0** (phone versionCode 38, watch 1000038). Nothing has been uploaded or submitted. Do them in this order; each step says what is already prepared.

Rules behind the order: Google's pages listed in `console-answers.md` → Sources (read 2026-12-28).

## 1. Account and identity
- [ ] Finish the Play Console developer account verification (identity, contact phone and email). The personal account exists (2026-12-23).
- [ ] Android developer verification: register package `app.dial.coffee` and the `dial-release.jks` certificate, so the GitHub build keeps installing on certified devices.
- Prepared: decisions in memory and `console-answers.md` (last audit row).

## 2. Create the app
- [ ] Play Console → Create app: name "Dial: Coffee Brewing Timer", default language English (en-US), App, Free; accept the declarations.
- [ ] Add Polish (pl-PL) as a listing translation with "Dial: parzenie kawy i timer".
- Prepared: `listing.md` §1 (26 and 27 characters).

## 3. Signing: Play App Signing with the existing key (PEPK)
- [ ] (The PEPK flow below is from the 2026-12-23 decisions, not reread from Google on 2026-12-28; follow the Console's own App signing page if it differs.) On the first release, Play asks for the app signing key: choose to export and upload a key from a Java keystore, download Google's PEPK tool and encryption key, run PEPK yourself on `~/.config/dial/dial-release.jks`, upload the encrypted zip.
- [ ] Use the same key as the upload key (`scripts/play-bundle.sh` signs with it).
- [ ] After setup, open Test and release → App integrity and check that the app signing certificate SHA-256 equals the one in `web/static/.well-known/assetlinks.json`. If not, add Play's SHA-256 there and deploy, or share links open in the browser.
- Prepared: the key and passwords exist (`android/keystore.properties`, never committed). Back up both before you start.

## 4. Build the bundles
- [ ] Run `scripts/play-bundle.sh` from the repo root. It runs the web and play unit tests, builds and signs `dist/play/dial-1.21.0.aab` and `dist/play/dial-wear-1.21.0.aab`, verifies the signatures, fails on `REQUEST_INSTALL_PACKAGES`, and prints the versionCodes (expect 38 and 1000038).
- Prepared: the unsigned bundles build (8.0 MiB phone, 2.6 MiB watch, 2026-12-28); merged permissions in `console-answers.md` → Built bundles.
- [ ] Install the release build on the phone and open it once (R8 problems do not show in unit tests).

## 5. App content (Policy and programs → App content)
Copy the answers from `console-answers.md`, in this order:
- [ ] Privacy policy: https://dial.piesio.cloud/privacy/
- [ ] Ads: No. App access: everything without login.
- [ ] Content rating (IARC): your email for IARC, category "Utility, Productivity, Communication, or Other", users can share content.
- [ ] Target audience: 18 and over; not appealing to children.
- [ ] Data safety: no data collected or shared.
- [ ] Government, financial, health, news: none.
- [ ] Foreground service permissions: `specialUse`, description and the two user-impact texts, and the video link (step 7).

## 6. Store listing
- [ ] Main store listing en-US and pl-PL: short and full description from `listing.md` §2–3 (counts in its table), category Food & Drink, website https://dial.piesio.cloud/, contact email (shown publicly; your choice).
- [ ] App icon: `docs/brand/icon-512.png` (512×512; export a 32-bit PNG from `docs/brand/icon.svg` if the Console asks for alpha).
- [ ] Feature graphic 1024×500: upload `docs/play/media/feature-graphic-en.png` (en-US) and `feature-graphic-pl.png` (pl-PL); made 2026-12-30, see `listing.md` §5.
- [ ] Phone screenshots, 8 per language, and 2 Wear OS screenshots: captured 2026-12-31 (play debug 1.21.0, CPH2581 and SM-L505F), in `docs/play/media/` (`phone-<1..8>-<en|pl>.png`, `wear-1.png`, `wear-2.png`); upload them. What was captured and how: `screenshots.md` → Captured.

## 7. Record the FGS video
- [ ] Record on the phone with the play build, following `screenshots.md` → FGS video; upload unlisted to YouTube; paste the link in step 5.
- Prepared: shot list and adb commands. A draft was recorded on 2026-12-31 (play debug 1.21.0 on the CPH2581, 90 s, kept outside the repository). It leaves out shot-list steps 3 and 4 (shade and lock screen), because OxygenOS showed the owner's other notifications there and locking needs the PIN, so the Live Update itself is not visible in it. Record steps 3 and 4 yourself, or the whole video, before uploading.

## 8. Wear OS form factor
- [ ] Test and release → Advanced settings → Form factors → Add form factor → Wear OS; opt in and accept the Wear OS review policy.
- [ ] Add the Wear OS screenshots (step 6).
- Prepared: watch bundle with distinct versionCode, non-standalone flag, Wear OS section in the description.

## 9. Closed test (new personal account)
- [ ] Create a closed testing track; upload both bundles (phone and watch) to it with the 1.21.0 release notes from `listing.md` §6.
- [ ] Add at least 12 testers (an email list or a Google Group) and send them the opt-in link. Each must stay opted in for at least 14 days in a row; someone who opts out and back in restarts the count.
- [ ] Start the rollout; keep testers using it and collect their feedback (the production application asks how you recruited testers, their engagement, a feedback summary and what you changed).
- Prepared: listing and release notes; no tester list.

## 10. Apply for production
- [ ] After 14 days with 12 or more opted-in testers: Dashboard → Apply for production; answer "About your closed test", "About your app/game", "About your production readiness". Review usually takes 7 days or less; Google may ask for more testing.
- [ ] When approved: create the production release with the same (or a newer) pair of bundles. A newer version needs both bundles rebuilt with the next `dialVersionCode` and its own release notes from `shared/data/changelog.json`.

## After the first Play release
- [ ] On a phone with the GitHub build, the Play listing must offer Open or Update, not Install (same package and key); the next Play update must install over it. Install the watch app from Play on the watch. Open a share link to check App Links on the Play install.
- [ ] Recheck `console-answers.md` whenever permissions, the FGS behaviour, the network use or the sharing features change.
