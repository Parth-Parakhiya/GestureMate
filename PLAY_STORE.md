# Publishing GestureMate on Google Play

## 1. Back up the upload key (do this first)

`signing/` holds the upload key (`gesturemate-upload.jks`) and its password (`keystore.properties`). It is git-ignored on purpose.

- **Copy the whole `signing/` folder somewhere safe and private**, such as a password manager or an encrypted drive. Never put it anywhere public.
- **If you lose it:** Play App Signing lets you request an upload key reset in Play Console, but that's a support process and takes time.

## 2. Build the release

```bash
./gradlew bundleRelease
# → app/build/outputs/bundle/release/app-release.aab
```

Before each new release, raise `versionCode` (and usually `versionName`) in `app/build.gradle.kts`.

## 3. Create the app in Play Console

- **App name (store title):** GestureMate: Screen Off & Lock (30 of 30 characters), and the same pattern in each language (`store/listings/<locale>/title.txt`). The name comes first and matches the installed app (`app_name` in the APK); the short phrase after it tells Play search what the app does. Keep it to that one phrase: Play rejects keyword-stuffed titles.
- **Package:** `com.gesturemate.app`. It can't change after the first upload.
- **Default language:** English
- **App or game:** App. **Free or paid:** Free
- **Category:** Tools
- **Contact email:** parthparakhiya.dev@gmail.com (the in-app "Report a problem" email goes here too)
- **Privacy policy URL:** https://parth-parakhiya.github.io/GestureMate/PRIVACY.html (served by GitHub Pages from `PRIVACY.md`; edit that file and push to update it)

### Store listing

The files uploaded to Play Console are in `store/listings/<locale>/` (`title.txt`, `short_description.txt`, `full_description.txt`) for en-US, de-DE, es-ES, fr-FR, hi-IN, ja-JP and pt-BR. Run `python tools/check_listings.py` to check them against Play's limits (title 30, short 80, full 4000 characters); it exits 1 if a file is missing or over. The full descriptions use Play's HTML subset (`<b>`), and the tags count towards the limit. The English text below is the source; keep `store/listings/en-US` in step with it.

**Short description (max 80 characters):**
> Double-tap to lock or wake. Plus chop, twist, edge swipes and more gestures.

**Full description:**
> Pixel phones can't lock with a double-tap. GestureMate adds it, plus a set of optional gestures.
>
> **Double tap**
> • Double-tap any empty spot on your home screen to lock. No widget needed.
> • Double-tap the lock screen to turn the display back off.
> • Fingerprint and face unlock keep working, just like pressing the power button.
> • Smart about mistakes: taps in the app drawer, recent apps, on icons or after swipes are ignored.
> • Pick the action: lock, screenshot, flashlight, notifications, Quick Settings, recent apps or power menu.
> • Optional triple-tap for a second action.
> • Optional: double-tap the status bar to lock from inside any app. Games and apps you choose are excluded.
> • Works with the Pixel Launcher, Nova, Niagara and other launchers.
> • Quick Settings tiles, adjustable tap speed and a practice pad.
> • Feedback you can feel: a different vibration for done, switched on, switched off and blocked, with a short message, or vibration only, or nothing.
> • A Status page shows whether everything GestureMate needs is still allowed, with a Fix button, and your recent gestures with the reason any was blocked.
> • Pause every gesture from a Quick Settings tile, and resume with one tap.
> • Try it: on a gesture's page, practise it and see that it was noticed, without running its action.
> • Tells you if Android ever switches it off.
> • Search finds any setting and opens it highlighted.
>
> **More gestures (each off until you turn it on)**
> • Chop twice for the flashlight, twist for the camera, tap the back of the phone, shake, or flip it face down for Do Not Disturb.
> • Put the phone away to lock it, with pocket protection so nothing fires by accident.
> • Edge handles: swipe in, up, down or hold. Hold a handle to drag it anywhere along either edge, from any screen.
> • A floating button, a shortcuts panel, a hand wave over the screen, and a swipe on the status bar for brightness.
> • The floating button fades when idle, tucks into the edge, moves out of the keyboard's way, opens a menu on long press, and can hide for an hour or in apps you choose.
> • Chop and twist can work with the screen off and on the lock screen. On phones without the needed low-power sensors this uses noticeably more battery, and GestureMate asks first.
> • New actions: back to the previous app, and app shortcuts such as a contact or a route.
> • The shortcuts panel switches the flashlight, Do Not Disturb, vibrate, silent, media mute, auto-brightness and "stay awake" in place. It shows whether Wi-Fi, Bluetooth, location and battery saver are on, and opens Android's own controls for them, since Android doesn't let apps switch those. It opens as a card beside the thumb over a dimmed screen, or as a narrow strip against the edge, and a long press on a toggle opens its page in Android's settings, as in Quick Settings.
> • Press a volume key twice for an action of your choice.
> • An island around the camera: music with album art, a seek bar, controls, the app's own buttons and a volume slider; calls with the caller's photo; timers, the stopwatch and the recorder in big digits; turn-by-turn navigation; the flashlight with a brightness slider; a volume card with media, ring and alarm sliders; live updates like deliveries and scores; new notifications with their buttons; a charging card with power and temperature; and system moments like headphones, ring mode and Do Not Disturb. Tap, hold or swipe it; with two activities going, swipe sideways to switch between them, or open them all as a stack of cards. Add several home-screen widgets to it. Its alerts are grouped like Android's own settings: battery, connections, and sound and display.
>
> Private by design: no internet access, no ads, no data collection. GestureMate uses Android's Accessibility Service only to detect your taps and gestures, show the handles and button you turn on, and run the actions you pick. It never reads what's on your screen.

**Graphics (ready in `store/`):**
- `store/icon-512.png`: 512×512 app icon
- `store/feature-graphic-1024x500.png`: feature graphic
- `store/screenshots/<locale>/`: 8 phone screenshots per language (en-US, de-DE, es-ES, fr-FR, hi-IN, ja-JP, pt-BR), 1080×1920 (9:16), numbered 1–8: double-tap, home, motion gestures, island stack, shortcuts panel, floating button menu, edge gestures, privacy. Upload each folder under its language in Play Console. Made from emulator captures in light theme: `tools/capture_screenshots.sh <serial> <locale>` records the raw shots and `python tools/store_screenshots.py build/screenshots-raw store/screenshots` frames them with captions (captions per locale live in that script).

**Translations:** the app ships in English, Spanish, German, French, Portuguese (Brazil), Hindi and Japanese. Translated store listings for the same languages are in `store/listings/` (see above). Add each in Play Console under its language.

## 4. App content forms

### Accessibility API declaration

Google restricts the Accessibility API for apps that aren't accessibility tools, so expect extra review. GestureMate is declared with `isAccessibilityTool="false"` and shows a prominent disclosure before sending users to accessibility settings. That screen is `DisclosurePage` in `Disclosure.kt`: a full screen with an affirmative "Agree and continue" (the only way on to Android's switch) and "Not now", after which the app keeps working. Setup shows its content as the privacy step; Home shows it before "Open accessibility settings" until the service has been on once.

Suggested answers:

- **Core functionality that requires the API:**
  > GestureMate's only purpose is to let users lock their phone, or run another action they choose, by double-tapping the home screen or lock screen. Android provides no other API for detecting taps on the launcher or locking the screen without Device Admin (which disables biometric unlock). The service uses a 1×1 pixel accessibility overlay with FLAG_WATCH_OUTSIDE_TOUCH to receive touch-down events, window state events to know whether the home or lock screen is in front, and performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) to lock.
- **Data accessed:**
  > Window type and package name of the foreground window (package name is used only to recognise the launcher, and, if the user turns on the optional status-bar double-tap, to skip games and user-excluded apps), view IDs of specific system views (to avoid acting in the app drawer, recents, notification shade or PIN entry), and click/scroll event types. No on-screen text is read. Nothing is stored or transmitted; the app has no INTERNET permission.
- **Gestures:** the service declares `canPerformGestures` only to pass a single tap through to the app underneath, so the optional status-bar strip and the edge handles never block what's below them.
- **Video:** Google will likely ask for a short screen recording showing the disclosure, enabling the service and the double-tap working. Also show an edge swipe, the floating button and one motion gesture.

The optional gestures add to the answers above. Paste these after them in the same fields:

- **Core functionality (continued):**
  > Optional gestures, each off by default: motion gestures (chop, twist, back tap, shake, flip, put away) read the accelerometer, gyroscope and proximity sensor; edge handles, a floating button, a shortcuts panel and the camera island are accessibility overlays (TYPE_ACCESSIBILITY_OVERLAY) that run actions the user picks or show system events (charging, headphones, ringer, Do Not Disturb, flashlight, unlock, airplane mode, Wi-Fi, VPN, auto-rotate, adaptive brightness, dark theme, Bluetooth and USB devices) and, with the user's separate notification access, live activities (media, calls, timers, navigation including text in the navigation app's own notification layout, progress), a flashlight activity whose slider sets torch brightness through CameraManager's torch strength API (no camera permission, the camera is never opened) and notification previews around the camera (with "Reply from the island", off by default, a focusable overlay text box passes a typed reply to the notification's own reply action, as the notification shade does); app widgets the user picks (one or several, opened as a stack from the island) are shown through AppWidgetHost, with Android's own bind-permission screen); "Press a volume key twice" uses FLAG_REQUEST_FILTER_KEY_EVENTS, requested at runtime only while that setting is on, to tell a double press from ordinary presses. A single press, a held key and three or more quick presses stay normal volume changes, and only volume up and down are examined. "Volume in the island" (on once the user turns the island on; it can be switched off) uses the same flag, requested only while the island and it are both on, to change media volume itself and show the level in the island instead of Android's volume panel (a tap on the level opens media, ring and alarm sliders and a ringer-mode chip, through AudioManager; silent needs Do Not Disturb access where Android requires it, and is skipped otherwise); calls, ringing and camera apps keep Android's own behaviour. Chop and twist can also work with the screen off: on phones with low-power wake-up sensors these are used with batching; on phones without them, and only after the user agrees on a screen that explains the battery cost, a partial wake lock keeps the normal sensors running while the phone moves, released as soon as it lies still. Actions the user can pick include "Previous app" (switches back to the app used before the one in front) and app shortcuts that other apps offer through Android's standard create-shortcut screen (for example a contact or a route), which GestureMate launches like a home-screen shortcut.
- **Data accessed:** adds sensor values (used in the moment, never stored, except on the hidden tester page "Record your gestures": there, only while the tester follows its steps, accelerometer and gyroscope values plus phone make and model, Android version, GestureMate version and whether the phone has wake-up accelerometer/gyroscope sensors are written to one file in the app's private storage, excluded from backup, which leaves the phone only if the user sends it through the share sheet), volume key events (only while "Press a volume key twice" or "Volume in the island" is on), and whether media is playing. If the user turns on "Show recent apps" in the shortcuts panel settings (off by default, explained in the in-app disclosure), the package names of the last 12 foreground apps, taken from window state events, are kept in the app's private storage to show them in the panel. The list never leaves the device, is excluded from backup, and is deleted when the setting is turned off. While "Previous app" is assigned, the package name of the app used before the one in front is held in memory only (never stored, backed up or sent) and forgotten when the action is unassigned. App shortcuts the user sets up are stored on the device only and excluded from backup. The Status page also keeps the last 30 gestures (time, gesture, and the action or the reason it was blocked) for 24 hours, on the device only and excluded from backup.
- **Permissions to explain:** `ACCESS_NOTIFICATION_POLICY` (flip to silence, Do Not Disturb and Silent actions), `WRITE_SETTINGS` (brightness slide, auto-rotate and auto-brightness actions), `HIGH_SAMPLING_RATE_SENSORS` (back tap), `QUERY_ADVANCED_PROTECTION_MODE` (normal permission; reads only whether Android's Advanced Protection is on, so the app can say that is why the service is off), `ACCESS_WIFI_STATE` (shows whether Wi-Fi is on in the shortcuts panel; the app can't change Wi-Fi, so tapping opens Android's Wi-Fi panel), `ACCESS_NETWORK_STATE` (the island's optional Wi-Fi and VPN alerts), `BLUETOOTH_CONNECT` (runtime, asked only when the user turns on the island's Bluetooth devices alert: device name and battery; no scanning). `WAKE_LOCK` (keeps the phone awake for a few seconds after a screen-off motion gesture until its action has run, and holds it while the phone moves in the optional awake mode described above; on the hidden tester page "Record your gestures", for one step at a time, at most 65 seconds, so the recording keeps going if the tester turns the screen off). `POST_NOTIFICATIONS` and `RECEIVE_BOOT_COMPLETED` (a periodic check, also after a restart, that tells the user with a notification if Android has switched the service off). `VIBRATE` (feedback when an action runs). The island's notification listener is special access the user grants in Android settings; notifications are read on the device, held only while shown, and never stored or transmitted.

### Data safety

- **Does your app collect or share any of the required user data types?** No. Play counts data as "collected" only when it leaves the device; the optional recent-apps list (package names of recently opened apps) is processed only on the phone and excluded from backup, so it isn't collected. Mention it in the accessibility declaration (above) instead. The same goes for a tester recording ("Record your gestures", see the declaration): the file stays in private storage unless the user taps "Send recording", which opens Android's share sheet so the user sends it through their own email app, choosing the app and able to cancel. GestureMate has no internet access and transmits nothing itself; user-initiated sharing of that file through the user's own app is not collection by the app.
- **Is all user data encrypted in transit?** Not applicable (no data is transmitted).
- **Can users request data deletion?** Not applicable (no data is collected).

### Other forms

- **Ads:** No ads.
- **Content rating:** complete the questionnaire. GestureMate is a utility with no user-generated content, so it should be rated "Everyone".
- **Target audience:** 18+ (simplest; not designed for children).
- **Government / financial / health features:** None.

## 5. Reduce review risk

Accessibility apps that aren't accessibility tools get close review, and each extra capability adds questions. Before investing in the store listing:

1. Upload the bundle to an **Internal testing** track first. Policy review starts there, so you learn Google's verdict early.
2. If the review objects to the in-app status-bar feature, you can ship without it. It's off by default and self-contained (`StatusBarStrip`, `isExcluded`, `canPerformGestures`), so it can be removed or hidden behind a build flag.

## 6. Release

1. **Internal testing:** upload the `.aab` to an Internal testing track first and install it from Play on your own phone.
   - **Uninstall the debug GestureMate first.** It has the same app ID (`com.gesturemate.app`) but a different signing key, so Play can't install over it ("App not installed").
   - After installing from Play, turn GestureMate's accessibility service back on. Settings return through Android backup if it's enabled. Screen positions (floating button, edge handles) and the island widget are kept in a separate file (`gesturemate_device.xml`) that backup and device transfer leave out.
2. **Closed testing (personal accounts made after 13 November 2023):** Play gives production access only after a closed test with at least 12 testers who stayed opted in for 14 days in a row, and they must still be opted in when you apply. Open testing doesn't count, and organisation accounts are exempt. Ask testers to try the motion gestures too: GestureMate's chop, twist and back tap were tuned on one person and one phone.
3. **Production:** apply for production access in Play Console once the closed test qualifies, then promote the release.

After launch, watch **Android vitals → Excessive partial wake locks**. Since 1 March 2026 Play may hide apps from recommendations, or show a battery warning on the listing, when over 5% of user days hold more than 2 hours of wake locks. GestureMate's tags are `gesturemate:screen-off` (awake mode), `gesturemate:motion` (a few seconds after a screen-off gesture), `gesturemate:pocket-wait` (at most 1.2 seconds at screen-off in awake mode, until the proximity sensor's first reading) and `gesturemate:recording` (testers only: one step of "Record your gestures", timed to the step plus 5 seconds, at most 65 seconds, released when the step ends or the page is left). Awake mode is capped at 90 minutes a day and, on phones with a wake-up proximity sensor, is released while the phone is in a pocket, which keeps these tags under the 2-hour mark.

## 7. Run the closed test

Section 6 gives the rule (12 testers, 14 days in a row, still opted in when you apply). These are the steps:

1. In Play Console open **Testing → Closed testing**, create a track (the default "Closed testing - Alpha" is fine) and choose **Create new release**.
2. Upload the signed `.aab` (see the checklist below) and add release notes: "First closed test. Please try the gestures and send a recording."
3. Under **Testers**, create an email list (for example "GestureMate friends") and paste each tester's Google account email, the one they use in the Play Store. Aim for 15 to 20 people, so a few drop-outs still leave 12.
4. Save, then send the release for review. Closed tracks get reviewed too, so allow a few days.
5. Once it is live, copy the **opt-in link** from the track's Testers tab ("Copy link") and send it with the invitation below.
6. Check the tester count in Play Console each day or two. Remind anyone who has left to join again: you need 12 opted in on the day you apply.
7. After 14 days in a row with 12 or more testers, go to **Dashboard → Apply for production** and answer the questions. Use what testers reported to describe what you changed.

Recordings arrive by email at parthparakhiya.dev@gmail.com with the subject "GestureMate gesture recording" and a `.csv` file attached.

## 8. Tester invitation

Copy, fill in `[JOIN LINK]` and `[YOUR NAME]`, and send.

> **Subject:** Help me test GestureMate (2 minutes to join, then just use it)
>
> Hi!
>
> I've made an Android app called GestureMate. It lets you lock your phone by double-tapping the home screen, and adds a few optional gestures like chopping the phone twice to turn on the flashlight. Before I can put it on Google Play for everyone, Google needs a group of people to test it for 14 days. Would you be one of them?
>
> **How to join (Android phones only)**
> 1. On your Android phone, open this link: [JOIN LINK]
> 2. Tap "Become a tester" and accept.
> 3. Tap the Play Store link on that page and install GestureMate.
> 4. If you already have GestureMate from somewhere else, delete it first. Play can't install over it.
>
> **Please stay a tester for the next 14 days.** Don't leave the test and don't uninstall before I tell you it's done. Google counts how many people stay in for the full 14 days, and I need at least 12. If you leave early, my count goes down.
>
> **What to try**
> - When you open GestureMate, follow the short setup. Android will ask you to switch on GestureMate in its Accessibility settings. That's normal: it's how the app notices your taps. GestureMate only uses it to notice your taps and run the gesture, and it doesn't collect or send anything.
> - Double-tap an empty spot on your home screen. The phone locks.
> - Double-tap the lock screen. The screen turns off again.
> - If you like, turn on one or two extra gestures in the app: chop the phone twice for the flashlight, twist your wrist twice for the camera, tap the back of the phone, or shake it.
> - If you like, try the island: a small pill around the front camera that shows music, calls and timers (it asks for your permission first).
> - Just use your phone as usual and tell me if anything feels off.
>
> **Help me tune the gestures (optional, 5 minutes)**
> Gestures work differently on different phones, and I've only tried mine. Open GestureMate and scroll to the bottom of its main page, to the "More" section. Press and hold "Report a problem" until "Record your gestures" opens. It walks you through 5 short steps: chop twice, twist, tap the back of the phone, shake, and carry on normally. Tap Start for each one, or Skip any you don't want to do. The screen stays on while a step runs; in the last step it's fine to turn it off and put the phone in your pocket. At the end, tap "Send recording" and choose your email app. The email goes to me, addressed to parthparakhiya.dev@gmail.com, and nothing is sent unless you press send.
>
> **If something goes wrong**
> Open GestureMate and scroll to the bottom of its main page, to the "More" section. Next to "Report a problem", tap the Report button (a quick tap, not a hold) and choose email. It opens an email with the details filled in. Add a line about what happened and send it. Or just message me.
>
> **Privacy:** GestureMate has no internet access, so nothing leaves your phone unless you send it yourself. There are no ads and no tracking.
>
> Thank you so much, it really helps.
>
> [YOUR NAME]

## 9. Before each upload

- [ ] Raise `versionCode` (and usually `versionName`) in `app/build.gradle.kts`. Play rejects a bundle with a version code it has seen.
- [ ] `./gradlew -q testDebugUnitTest lintDebug assembleDebug` exits 0.
- [ ] `python tools/check_listings.py` exits 0 (all seven listings within Play's limits).
- [ ] Build the release (`./gradlew bundleRelease`) and run `bash tools/release-smoke.sh <emulator-serial>` against it.
- [ ] `signing/` is backed up (section 1) and nothing from it is committed.
