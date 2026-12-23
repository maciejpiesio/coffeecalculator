# Google Play Console: answers for Dial

Play Console → App content (Policy → App content). Answers match the code at 1.7.3 (flavor `play`).

## Privacy policy
https://dial.piesio.cloud/privacy/

## Ads
No, the app does not contain ads.

## App access
All functionality is available without special access (no login).

## Content rating (IARC questionnaire)
- Category: "Utility, Productivity, Communication, or Other".
- Violence, sexuality, language, controlled substances, gambling: No to all. (Coffee is not a controlled substance; no alcohol recipes.)
- User interaction: users cannot communicate or share content in the app; no location sharing; no digital purchases.
- Expected rating: Everyone / PEGI 3.

## Target audience and content
- Age groups: 18 and over (simplest; avoids the Families policy). The app is not designed for children.
- Appeals to children: No.

## Data safety
- Does your app collect or share any of the required user data types? **No.**
- Is all user data encrypted in transit? Answer only appears if you collect data; with "No" above it is skipped. (The community download is HTTPS.)
- Account creation: the app does not let users create an account.
- Data deletion URL: not required with no data collected.
Reason: everything stays on the device; the only network call (community recipes, opt-in) downloads a public file and sends no user data. Google's guidance: data processed only on the device is not "collected".

## Government apps, financial features, health
No / none. Health apps declaration: not a health app.

## News app
No.

## Foreground service permissions
Permission `FOREGROUND_SERVICE_SPECIAL_USE`, task type: other (special use).
Description: "Coffee brew timer. While a brew runs, the service keeps a Live Update notification with the current pour step and its progress, and alerts the user at each timed step boundary (sound/vibration). It starts only when the user taps Start brewing and stops when the brew is paused or finished."
Video: Play asks for a short screen recording of the feature. Use `docs/play/media/fgs-demo.mp4` (Start brewing → notification with progress → pause stops the service).

## Wear OS
Advanced settings → Form factors → add Wear OS, upload `dial-wear-<version>.aab` on the same tracks. Wear OS needs its own screenshots (at least 1, 384×384 or larger, square, no device frame).

## Notifications permission (POST_PROMOTED_NOTIFICATIONS)
No declaration form; Live Updates are a normal permission on Android 16.
