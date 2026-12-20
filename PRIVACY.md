# GestureMate Privacy Policy

_Last updated: 19 December 2026_

GestureMate is an Android app that lets you double-tap your home screen to lock your phone, and double-tap your lock screen to turn the display off. It also has optional extra gestures, such as chop for the flashlight, back tap, edge swipes and a floating button.

## The short version

GestureMate does not collect, sell or share any personal data, and it has no internet access. Nothing it sees leaves your phone. The only thing it can remember about how you use your phone is the optional list of recent apps described below, which stays on the phone.

## Accessibility Service

GestureMate uses Android's Accessibility Service API. This is the only way Android lets an app detect taps on the home screen and lock the phone. With this permission, GestureMate:

- checks which kind of screen is in front: the home screen, the lock screen or another app;
- notices when a finger touches the screen. It does not learn where the touch landed;
- checks whether a touch was a tap, or a swipe or button press, using the system's click and scroll events;
- checks whether specific system screens are open, such as the app drawer, recent apps, notification shade or PIN entry, so it doesn't act there;
- runs the action you chose, such as locking the screen, taking a screenshot or switching the flashlight.

**Only if you turn on the optional status-bar double-tap**, GestureMate also:

- checks which app is in front (its package name), so it can skip games and apps you exclude;
- places an invisible strip over the status bar while an app is open, and passes single taps on it through to the app underneath.

**Only if you turn on edge gestures, the floating button or the shortcuts panel**, GestureMate also checks which app is in front, for the same reason: to hide them in apps you exclude. It shows its handles, button and panel on top of other apps. If you choose "Open an app" as an action, or add apps to the shortcuts panel, GestureMate lists your installed apps so you can pick one.

**Only if you turn on the island** (it's off until you do), GestureMate draws a small black shape around the camera at the top of the screen and listens for a few system events so it can show them there: charging and battery level (including charging power, voltage and temperature while the charging card is open), headphones connecting or disconnecting (with the device's name), ring, vibrate or silent, Do Not Disturb, the flashlight (while it's on, the island shows it with a brightness slider you can drag; it reads and sets the brightness through Android's torch API, nothing else about the camera), unlocking, airplane mode, Wi-Fi and VPN connecting or dropping (not which network), auto-rotate, adaptive brightness and dark theme. While music plays, it also reads the name of the audio output it plays on (such as your earbuds) for the music card. These are used only at that moment to draw the alert. They are never stored, logged or sent anywhere. The island also checks which app is in front, to hide in fullscreen apps and apps you exclude, and so it doesn't show a notification from the app you're already using.

**Only if you also give the island notification access** (Android asks you in its own settings), GestureMate reads your notifications and media sessions on the phone to show music (title, artist, album art, playback controls, the music app's own buttons such as like or shuffle, and its volume), calls (with the caller's name and photo), timers, the stopwatch and recorder, navigation (the next turn, its distance and your arrival time, read from the navigation app's notification, including text the app draws in its own notification layout), live progress updates, and short previews of new notifications with their buttons. Notification text and pictures are held in memory only while the island shows them, never written to storage, logged or sent anywhere. Swiping a preview away clears that notification, just as it would in the notification shade. Album-art colours are worked out on the phone. On the lock screen, previews follow your lock-screen notification settings (none if you hide notifications there, no message text for private ones unless you allow sensitive content), and the island's buttons, reply box and widget ask you to unlock first, as the notification shade does.

**Only if you turn on "Reply from the island"**, a notification's Reply button opens a text box under the preview. What you type is handed straight to that notification's app, exactly as the notification shade's reply box does; GestureMate doesn't keep it, log it or send it anywhere else.

**Only if you turn on "Bluetooth devices"** in the island's settings (and allow Android's Nearby devices permission), GestureMate shows a Bluetooth device's name and battery level when it connects or disconnects. It doesn't scan for devices.

**Only if you turn on "USB"** in the island's settings, GestureMate shows when the phone is connected to a computer and the product name of a USB device (a keyboard, a drive) you plug in. It doesn't open or read the device.

**Only if you put widgets in the island**, Android asks you to allow GestureMate to create widgets, and each widget's own app draws it inside the island, just as on a home screen. GestureMate only shows them; it doesn't read, keep or send what a widget displays. Removing a widget in GestureMate's settings gives it back.

**Only if you turn on "Show recent apps" in the shortcuts panel's settings** (it's off until you do), GestureMate also remembers the names (package names) of the last 12 apps you opened, so the panel can show them. This list is kept only on your phone, in GestureMate's private storage. It is not included in Android backups, is never sent anywhere, and is deleted when you turn the setting off or uninstall GestureMate.

**Only while "Previous app" is assigned** to a gesture, the floating button or a shortcuts panel item, GestureMate also remembers the name of the app you used before the one in front, so it can switch back to it. This is held in memory only, never saved to storage or backed up, never sent anywhere, and is forgotten when the action is unassigned or GestureMate stops.

**Only if you assign "App shortcut"** to a gesture or the floating button, GestureMate keeps the shortcut you picked (its name, icon and what it opens). It may contain a phone number or an address. It is kept only on your phone, in GestureMate's private storage, is not included in Android backups, is never sent anywhere, and is deleted when you pick a different action for that gesture or uninstall GestureMate. Before it opens, GestureMate removes anything that would hand an app access to your data, and turns a direct call into the dialer so you press the call button yourself.

Apart from that list, the name of the app in front is used only at that moment, on your phone. It is never logged, stored or sent anywhere.

## Optional extra gestures

Every extra gesture is off until you turn it on in **Gestures**. Depending on which ones you turn on, GestureMate:

- reads the motion sensors (accelerometer and gyroscope) to recognise chop, twist, back tap, shake, flip and put-away;
- reads the proximity sensor (near the earpiece) to recognise a hand wave, to notice the phone is in a pocket, and for pocket protection;
- watches the volume keys while "Press a volume key twice" is on, to tell a double press from ordinary presses. A single press and a held key go straight to Android as normal volume changes; a quick second press is held back for a moment, and only exactly two quick presses run your action. GestureMate never sees other keys: Android only gives it key events while this setting is on, and it ignores every key except volume up and volume down;
- with "Volume in the island" on, changes media volume itself when you press a volume key and shows the level in the island, using the same volume key events. Tapping the level opens a card where you can also set ring and alarm volume and switch between ring, vibrate and silent (where Android requires Do Not Disturb access for silent, that step does nothing). During calls, while ringing and in camera apps, the keys are left to Android;
- checks whether music or video is playing, to listen for hand waves only then (if you keep that setting on);
- changes Do Not Disturb, ringer mode, silent mode, screen brightness, auto-brightness or auto-rotate, only when you choose those actions and grant Android's matching permission;
- mutes or unmutes media volume, and keeps the screen on with "Stay awake" until you turn it off or the screen goes off, only when you choose those actions;
- checks whether Wi-Fi, Bluetooth, location and battery saver are on, only to show their state in the shortcuts panel when you add them. GestureMate can't switch these itself; tapping one opens Android's own controls.

**Only if you turn on "Screen off too" for chop or twist on a phone without low-power wake-up motion sensors**, GestureMate asks you first, for each of the two, then keeps the phone partly awake while the screen is off so it can keep reading the motion sensor. It lets the phone sleep again once the phone has lain still for 15 minutes, and wakes it again when the phone is moved. With "Also while it lies still" on, or on phones without a significant-motion sensor (which GestureMate needs to notice the phone being moved again), it doesn't let the phone sleep when it lies still: the phone stays partly awake whenever the screen is off. Either way, it keeps the phone awake for at most 90 minutes a day (after that, screen-off detection pauses until midnight), and on phones with a wake-up proximity sensor it lets the phone sleep while it is in a pocket (the sensor covered for 10 seconds). This uses noticeably more battery; it reads nothing else.

Sensor readings are used in the moment to recognise a gesture, and then thrown away. They are never stored or sent anywhere, except a recording you make yourself on the testers' page (see "Recording your gestures" below).

GestureMate does **not** read text on your screen and does not record what you type. Unless you turn on recent apps in the shortcuts panel or assign Previous app to a gesture, it does not keep track of which apps you use. Nothing it observes leaves your phone.

## Data stored on your phone

GestureMate saves only your settings (for example, tap speed, chosen actions and your list of excluded apps), plus a few counters and flags for its own status checks, and two notes for undoing its own changes: which quiet mode a face-down flip turned on, and that the brightness slide paused adaptive brightness. Both are cleared once the change is undone and are never included in backups. If you turn on recent apps in the shortcuts panel, it also keeps that list (see above). These stay in the app's private storage on your phone and are deleted when you uninstall it.

**Recent gestures.** The Status page lists your last gestures so you can see what happened when one didn't seem to work. Each entry holds only the time, which gesture it was, and the action it ran or why it was blocked (for example "in a pocket" or "during a call"). GestureMate keeps at most 30 entries, drops each after 24 hours, never includes them in backups, and the Clear button on the Status page deletes them all. They never leave your phone.

**Status checks.** The Status page checks whether GestureMate's own permissions are still granted (for example notifications or Do Not Disturb access) and whether Android limits it in the background. It reads only GestureMate's own state, on the phone, and stores nothing about it.

If Android backup is on for your phone, Android may include your settings (not the recent-apps list or recent gestures) in your Google account backup so they're restored on a new phone. Places on this phone's screen (where you left the floating button and edge handles), the island's widgets, app shortcuts, whether the floating button is tucked away or hidden for now, and your agreement to keep the phone partly awake stay out of the backup, because they fit only this phone. GestureMate itself sends nothing anywhere.

If you install GestureMate from Google Play, it may ask Google Play to show the standard "rate this app" prompt after you've used it a while. That prompt is shown by Google Play; GestureMate doesn't send any data for it.

## Reporting a problem

The "Report a problem" button lets you either email the developer (parthparakhiya.dev@gmail.com) through your own email app, or open a public bug report on GitHub in your browser. Both are pre-filled with your phone model, Android version, GestureMate version, home-screen app and two GestureMate settings, so the problem can be reproduced. Nothing is sent unless you choose to send it, and you can edit or delete any of it first. Emails are used only to answer your report. GitHub reports are public, and GitHub's own privacy policy applies to them.

## Recording your gestures (testers)

GestureMate has a hidden page for people helping to test it (hold "Report a problem" in the More section at the bottom of the main screen to open it). Only while you follow its steps, GestureMate records your phone's motion sensor readings (accelerometer and gyroscope), labelled by step, together with your phone's make and model, Android version, GestureMate version and which low-power (wake-up) motion sensors it has. It does not record what is on your screen, what you type, your location or your apps. Leaving the page stops the recording. The screen stays on while a step runs; if you turn it off during a step, that step is still recorded to its end (GestureMate keeps the phone awake for it, at most 65 seconds), and nothing more after it. The recording is one file (a few megabytes) in GestureMate's private storage on your phone, is not included in backups, and is deleted when you start the next recording, when you tap Delete, or when you uninstall GestureMate. Nothing is sent unless you tap "Send recording": that opens your phone's share sheet, addressed to parthparakhiya.dev@gmail.com, and you choose the app and can read or cancel before anything leaves. GestureMate itself still has no internet access.

## Permissions

| Permission | Why |
|---|---|
| Accessibility Service | Detect home-screen and lock-screen taps, and lock the screen |
| Vibrate | Feedback vibrations when a gesture runs or is blocked (Home → Feedback can turn them off) |
| Notifications | Optional alert if Android turns GestureMate's service off |
| See launchable apps | List your apps in the optional exclusion pickers (status bar, island notifications) |
| Run at startup | Keeps that alert's periodic check scheduled after a reboot |
| Do Not Disturb access | Only for flip to silence and the Do Not Disturb and Silent actions, after you grant it |
| Modify system settings | Only for brightness slide and the auto-rotate and auto-brightness actions, after you grant it |
| View Wi-Fi connections | Only to show whether Wi-Fi is on in the shortcuts panel. It can't change Wi-Fi or see networks you connect to |
| View network connections | Only for the island's optional Wi-Fi and VPN alerts (connected or not; no network names) |
| Notification access | Optional, granted in Android settings: the island's music, calls, timers, navigation, live updates and notification previews |
| Nearby devices | Optional, asked for only when you turn on the island's Bluetooth devices alert: device names and battery |
| High-rate sensors | Back tap needs the motion sensor read quickly to tell a tap from a bump |
| Prevent the phone from sleeping | When any motion gesture is noticed with the screen off: holds the phone partly awake for a few seconds, so its action can finish. And, after asking, while the screen is off for "Screen off too" on a phone without wake-up motion sensors (see above), at most 90 minutes a day. On the testers' recording page: during one step, at most 65 seconds, so the step is recorded even if you turn the screen off |
| Advanced Protection status | Only reads whether Android's Advanced Protection is on, to explain why GestureMate's service is off |

GestureMate does not request internet, location, contacts, storage, camera or microphone access. The flashlight action and the island's flashlight brightness use Android's torch API, which needs no camera permission. The camera action opens your camera app; GestureMate itself never uses the camera.

## Children

GestureMate is not directed at children and collects no data from anyone.

## Changes

If this policy changes, the updated version will be published at this same address, with a new date.

## Contact

For questions about this policy, email parthparakhiya.dev@gmail.com.
