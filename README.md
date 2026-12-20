# GestureMate

Double-tap the home screen to lock your Android phone. Double-tap the lock screen to turn the display back off. Fingerprint and face unlock keep working.

Built for Pixel phones, which don't have this gesture built in. Requires Android 12 or newer. The current build (targetSdk 37) is tested on Android 12 and 17 emulators and a Pixel on Android 17; Android 13–16 emulators were tested with the previous targetSdk 36 build.

## Features

- **Double-tap anywhere empty on the home screen.** No widget needed. Taps in the app drawer, recent apps, on icons and after swipes are ignored. Tested on the Pixel Launcher, Nova Launcher and Niagara Launcher; other launchers are covered by a launcher-independent app-grid detector. Open folders and an open keyboard (search) are respected too.
- **Double-tap the lock screen** to turn the display off without unlocking. Ignored when the PIN screen, notification shade, camera or a call is showing.
- **Double-tap the status bar inside any app** (optional, off by default). Swiping down still opens the shade; single taps pass through to the status bar (e.g. the call chip). Games and chosen apps can be excluded.
- **Choose the action:** lock (default), screenshot, flashlight, notifications, Quick Settings, recent apps or power menu.
- **Optional triple-tap** for a second action.
- **More gestures** (each optional, off by default), designed from how other phones' gestures behave:
  - **Motion:** chop chop (flashlight), twist twice (camera), back tap (double and triple), shake, flip to silence, put away to lock. Each has a sensitivity slider and a live "try it" pad; chop and twist can also run with the screen off and on the lock screen. On phones without wake-up motion sensors that keeps the phone partly awake (after asking), and lets it sleep again once it has lain still for 15 minutes. Awake mode is capped at 90 minutes a day and is released while the phone is in a pocket (on phones with a wake-up proximity sensor); when the cap is reached, screen-off detection pauses until midnight and the page says so.
  - **On screen:** edge handles with seven moves each (swipe in, in-and-up, in-and-down, swipe-and-hold, slide up, slide down, double-tap; touch and hold a handle to drag it anywhere along its edge from any screen, set its length on screen, and a plain swipe in goes back unless you choose another action), a draggable floating button (fades when idle, tucks into the edge, keeps clear of the keyboard, opens a menu on long press, hides for an hour or in chosen apps), a shortcuts panel of actions and apps, and a slide along the status bar for brightness.
  - **Buttons and sensors:** hold volume up or down (short presses still change volume; never in calls or camera apps), and wave over the screen to pause or skip music.
  - **Pocket protection** stops motion gestures while the phone is in a pocket.
  - **More actions:** previous app, app shortcuts (a contact, a route, anything an app offers as a home-screen shortcut), home, back, split screen, camera, assistant, open any app, media controls, volume panel, Do Not Disturb, ring/vibrate and auto-rotate.
- **The island around the camera** holds several home-screen widgets, and opens everything going on (music, timers, recording, charging, widgets) as a stack of full-width cards. It has its own settings page; its system alerts are in four groups (battery and power, connections, sound and display, GestureMate's own), each on a page of its own.
- **Settings search:** a search bar on the home page finds any setting, in every language, and opens its page with the setting highlighted.
- **Quick Settings tiles** (open GestureMate; pause every gesture), a fade-to-black lock animation, adjustable tap speed and a practice pad.
- **Feedback:** a vibration per outcome (done, switched on, switched off, blocked) from Android's own haptics, with a short message; or vibration only; or off.
- **Status page:** checks GestureMate's permissions with a Fix button for each problem, and lists recent gestures with why any was blocked (too soon, in a pocket, during a call, on the lock screen). Home shows a card when something needs attention or GestureMate is paused.
- **Try it** on a gesture's page, including the volume keys: it shows the gesture was noticed without running the action.
- **First-run setup** that explains the accessibility permission on a full screen before asking for it: what GestureMate uses, what it never does, and that your data stays on the phone. One tap opens accessibility settings with GestureMate's row highlighted; sideloaded installs get a short "Allow restricted settings" guide, and Android 17's Advanced Protection is named when it is what keeps GestureMate off.
- **Languages:** English, Spanish, German, French, Brazilian Portuguese, Hindi and Japanese, with Android 13's per-app language picker.
- **Settings backup** through Android's own backup. Places on this phone's screen (floating button, edge handles), the island's widgets, app shortcuts and the screen-off consent stay out of it.
- **Large text and TalkBack:** settings wrap rather than clip at 200% font size, segmented choices become a list, and the island keeps its size around the camera.
- **After-update check:** after each Android update, a short checklist confirms everything still works.
- **Reminder** if Android turns the accessibility service off.

## How it works

Android only lets apps watch for taps and lock the screen through an accessibility service.

- **Seeing touches:** while the home or lock screen is showing, `TouchWatcher` keeps a 1×1 px invisible window with `FLAG_WATCH_OUTSIDE_TOUCH`. Android tells it each time a finger goes down anywhere else, without blocking the touch or revealing where it landed.
- **Counting taps:** `TapSequenceDetector` counts the touches. It's pure Kotlin and unit tested.
- **Spotting swipes and icon taps:** if the launcher or System UI reports a click, scroll or screen change between touches, the touch was a swipe or an icon tap, not a tap on empty space.
- **Inside apps:** `StatusBarStrip` covers just the status bar (only while it's visible) and classifies its own touches with `StripGesture`. A lone tap is re-dispatched with `dispatchGesture` so it still reaches what's underneath.
- **Blocked screens:** some screens look like the home or lock screen but must never trigger an action. GestureMate recognises them by Pixel-internal view names (`apps_view`, `overview_panel`, `quick_settings_container`, `keyguard_security_container`, …), plus `LauncherGuard`'s generic rule that any large scrolling grid is an app drawer. Android updates may rename these, which is why the after-update check exists.
- **Locking:** `GLOBAL_ACTION_LOCK_SCREEN` behaves like the power button, so biometrics keep working.
- **Motion gestures:** `MotionHub` registers only the sensors the enabled gestures need, at the lowest rate that works, and only while the screen is on unless a gesture's "screen off too" option is set (then it uses wake-up sensors with batching). The detectors in `MotionDetectors.kt` are pure Kotlin and unit tested with synthetic sensor traces.
- **Edges, floating button and panel:** accessibility overlays (`EdgeHandles`, `FloatingButton`, `ShortcutsPanel`). Edge handles use `systemGestureExclusionRects` so Android's back swipe still works on the rest of the edge; `EdgeGesture` classifies the move.
- **Volume double press:** `VolumeKeys` asks for key events only while a double-press action is set (or the island shows volume). The first press goes to Android as usual; a quick second press is held back for 300 ms, and only exactly two quick presses run the action (the first press's step is put back). Holding a key is Android's own fast volume (`DoublePress` has the rules).

## Building

Open the project in Android Studio, or use the command line:

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew installDebug        # install on a connected phone
./gradlew bundleRelease       # signed Play Store bundle (needs signing/, see PLAY_STORE.md)
```

On-device checks for any Android version (needs that version's emulator image):

```bash
ANDROID_HOME=/path/to/Sdk tools/emulator-test.sh 35
```

Debug builds log detection decisions under the `GestureMate` tag (`adb logcat -s GestureMate`). They also include a test hook for changing settings from a PC:

```bash
adb shell am broadcast -n com.gesturemate.app/.DebugPrefsReceiver --es key triple_action --es value FLASHLIGHT
```

To tune motion gestures, `adb shell am broadcast -n com.gesturemate.app/.DebugPrefsReceiver --es key debug_record_sensors --ez value true` records raw sensor values to the app's `files/sensors.csv`.

`adb shell input keyevent` can't test volume-key holds: injected keys skip accessibility key filtering. On a rooted emulator, use `sendevent` on the keyboard device instead.

## Privacy

GestureMate has no internet permission. It does not read on-screen text or collect any data. See [PRIVACY.md](PRIVACY.md).

## License

Copyright 2026 Parth Parakhiya

Licensed under the [Apache License, Version 2.0](LICENSE).
