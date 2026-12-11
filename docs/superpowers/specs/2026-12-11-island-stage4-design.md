# Gestura Island — stage 4: left-for-later, then "the best possible level"

_2026-12-11 · status: owner handed over the design ("take all the creative freedom you want…
I want the best possible results"); builds on `2026-12-09-dynamic-island-design.md`._

## Intent

The owner has used stages 1–3 on their phone: "it looks good, but can be way better". They
asked for:

1. First, finish everything that stage 3 left for later.
2. Then make the island much better, starting with what they noticed:
   - **Cards that do more.** For example, a Maps card with the next turn, or a card that
     sets the flashlight's brightness.
   - **A pill that always fits.** Today, an app's or a notification's pill can run past the
     screen edge, or just look unbalanced.
   - **Swiping between activities.** Swiping left or right on the pill moves between the
     things that are running.
   - "Additions and improvements like that." The owner left the rest to the builder.

Success: every visible state looks deliberate and balanced on a Pixel, the island is
something you use rather than just look at, and nothing regresses. The emulator suite stays
green and every new behaviour has unit or emulator coverage.

## Anti-goals (unchanged from the main spec, plus)

- A pill that ever leaves the screen, covers the camera with text, or changes width every
  second.
- A swipe that does something different from what the finger suggests, or that fires by
  accident while the user is dragging a slider.
- New dangerous permissions, network access, or logging notification text.
- Features that only work on the emulator. Anything we can't see on the emulator (a real
  flash, Maps) has to degrade quietly rather than break.

## Part A — left for later (from stage 3's deferred list)

| # | Item | Decision |
|---|---|---|
| A1 | Cast volume isn't routed to the island | Volume keys and the level control the session that is playing. A remote session (Cast) with adjustable volume gets `MediaController.adjustVolume` / `setVolumeTo`, and the island shows "Cast volume". Otherwise, as now, media volume. Pure chooser `volumeTarget(...)`. |
| A2 | Widget contents can't be reached by TalkBack | Hover events (TalkBack's touch exploration) on the touch window are forwarded to the widget's view, like touches are, so TalkBack focuses the widget's own views and activates them. The touch window stops describing itself as one node while a widget card is open. |
| A3 | Cached app icons and labels go stale after an app update | While the island is on, a receiver for package replaced, changed or removed drops that package's cached icon and label, and re-syncs the widget. |
| A4 | The corner-camera pill is only unit-tested | Add a second test AVD without a built-in cutout, and turn on the "corner" cutout emulation overlay. The emulator checks assert the floating, centred pill. |
| A5 | The reply fill-in path isn't exercised | The debug hook builds a real `Notification.Action` with a `RemoteInput` and a PendingIntent back to the debug receiver, and runs it through the same `actions()` and `sendReply()` code. The receiver logs what `RemoteInput.getResultsFromIntent` returns. The emulator check asserts that. The keyboard's own send key is also checked on the emulator, by tapping the IME action key. |
| A6 | Fit-to-camera offsets restored onto a different phone | Store the device codename (`Build.DEVICE`) with the offsets. On a different device the offsets read as 0 (pure `fitFor(saved, savedDevice, device)`). |
| A7 | The widget host keeps listening while the screen is off | `stopListening` when the screen goes off, `startListening` when it comes on. |
| A8 | A removed widget's id stays allocated | Save the provider's package with the widget. On sync, if no widget info comes back and that package is no longer installed, delete the id and clear the setting. A transient null during an app update keeps the choice. |
| A9 | A held volume key keeps ramping into an island that can't show it | Each ramp step re-checks: if the island can't show the level (a card opened), the step uses Android's own volume panel (`FLAG_SHOW_UI`). |

## Part B — stage 4 improvements

### B1. A pill that always fits

- **Balanced around the camera.** Both sides of the compact pill get the same width, the
  larger of what the leading and trailing content want. That width is clamped between the
  slot width and a side budget:
  `side ≤ min((maxWidth − gap)/2, centerX − gap/2 − edge, screenW − centerX − gap/2 − edge)`.
  The camera always sits in the middle of the gap, and the pill never crosses the edge
  margin (12 dp).
- **Text truncates inside its side.** A leading title and trailing words get the side
  budget minus the icon and padding, and end with an ellipsis. Clocks, bars and levels
  have fixed widths.
- **Short forms first.** Android 16+ notifications carry `getShortCriticalText()`, the text
  apps write for status chips: "5 min", "250 m", "Arriving". When it's present, it is the
  compact trailing text. Peeks show the sender on the leading side and the start of the
  message on the trailing side, both truncated. The full text is on the card.
- **Width stays steady.** A ticking clock is measured with zeroed digits, as now.
  Truncated text uses the full side budget, so updates don't make the pill breathe.
- Pure, unit-tested `pillLayout(...)` returns the left edge, the side width and the text
  widths.

### B2. Swipe between activities

- Swipe left or right on the compact pill when two or more activities are running: the next
  or previous one takes the pill. The order is the island's ranking, and it wraps. The
  user's choice is pinned until that activity ends, or a new, more important one (an
  incoming call) arrives.
- The content follows the finger as it drags, with rubber-band resistance. Past the swipe
  threshold there is one haptic tick. On release, the old content slides out in the swipe's
  direction and the new one slides in from the other side, while the pill springs to its
  new width.
- Small page dots under the pill show where you are, while dragging and for 1.5 s after a
  switch. Then they fade.
- The detached circle shows the activity a left swipe would bring. Tapping it still swaps.
- On an open card, a sideways swipe moves between activity cards the same way. A drag that
  starts on a slider or button belongs to that control, never to the swipe.
- What a sideways swipe does:
  - A showing alert or peek is cleared, as now.
  - With 2+ activities, it moves to the next or previous one.
  - With a single music activity, it skips to the next or previous track (with a haptic
    tick).
  - Otherwise nothing.
- TalkBack: "Next activity" and "Previous activity" accessibility actions on the island when
  there are 2+.

### B3. Flashlight activity

- While the flashlight is on (from anywhere: Gestura, Quick Settings, another app), it is a
  live activity. It ranks below navigation and above Live Updates.
- **Compact:** a warm-yellow flashlight icon. On the right, its brightness as a % (when the
  flash supports levels) or "On".
- **Card:** a big draggable brightness slider (Expressive thick track, sun icons, live
  percent). Dragging sets `turnOnTorchWithStrengthLevel` live (Android 13+, when
  `FLASH_INFO_STRENGTH_MAXIMUM_LEVEL` > 1). Beside it is a round "Turn off" button. Without
  strength support, the card shows the state and the off button only.
- It replaces the "Flashlight on" alert (the activity says it). "Flashlight off" still shows
  briefly.
- Setting: "Flashlight" under Live activities, on by default. It needs no notification
  access.
- A `TorchControl` interface (real `CameraManager`, or a fake from the debug receiver) keeps
  it testable on the emulator, which has no flash.

### B4. Navigation that reads like a navigation app

- `navInfo(title, text, subText, shortText)` → distance, instruction, arrival time and time
  left. It is pure and unit-tested with metric and imperial distances ("250 m", "1.2 km",
  "0.3 mi", "500 ft"), 12- and 24-hour times, "12 min" and "1 hr 5 min", and separators
  ("·", "-", "•").
- Sources, in order:
  1. Short critical text (Android 16 Live Updates; Maps uses them for its chip).
  2. The notification's title and text.
  3. Maps' custom view. Its RemoteViews are applied in Gestura's process, and the
     TextViews are read by resource entry name (`nav_title`, `nav_description`, `nav_time`,
     with `title`/`text` fallbacks). This is our own code, from what is publicly known about
     Maps' layout. It is guarded and runs at most once a second per notification.
- The turn arrow is the large icon, or the custom view's icon image.
- **Compact:** the arrow on the left, the distance on the right (accent colour).
- **Card:** the arrow at 56 dp, the distance as a headline, the instruction (2 lines), an
  "Arrive 10:42 · 12 min" line, and the notification's buttons (Exit navigation).

### B5. A richer music card

- A volume slider row. It controls media volume, or the Cast session's volume (A1), live as
  it is dragged.
- The app's own custom buttons (`PlaybackState.customActions`: like, shuffle, repeat…), up
  to two, drawn with the app's icons beside the transport controls.
- "Playing on <device>" under the artist when the output isn't the phone's speaker
  (`AudioManager.getAudioDevicesForAttributes`, guarded).

### B6. A volume card

- Tapping the volume level pill (B4 of stage 3) opens a card with sliders for:
  - Media (or Cast)
  - Ring
  - Alarm
- It also has a ringer chip (Ring → Vibrate → Silent), done the way Android allows: a
  change that needs Do Not Disturb access quietly does nothing.
- While this card is open, the volume keys step the card's media slider instead of opening
  Android's panel.

### B7. Clocks, calls and feel

- **Timer, stopwatch and recorder card:** big ticking digits (display size), the name, and
  the notification's buttons, laid out like Android's own Clock live update.
- **Call card:** the caller photo is larger, and the elapsed time is a headline.
- **Press feel:** the pill squeezes slightly (to 96%) while a finger is on it and springs
  back on release.

### Settings

- One new switch, "Flashlight", under Live activities (on by default).
- Everything else rides on existing switches: Navigation, Music, Volume in the island,
  Widget.
- Strings go into all 7 languages through the generator, as before.

## Approaches considered

- **Symmetric vs. asymmetric pill (B1).** An asymmetric pill wastes no width but looks lopsided
  around a centred camera, and its centre jumps as the content changes. Symmetric chosen:
  it reads as one object, like Apple's compact island. The cost is a little empty space
  beside a small icon.
- **Swipe meaning (B2).** "Always skip tracks" (the original spec) was rejected: with two
  activities, the user expects a swipe to move between them, which is what the owner asked
  for. "Always switch activities" was also rejected: with only music, a swipe that did
  nothing would waste the gesture. The rule above uses the gesture for whatever is there.
- **Maps data (B4).** Only short critical text is the cleanest, but older Maps versions don't
  set it. Only RemoteViews is fragile. A layered approach was chosen, with the custom view
  as the last resort.
- **Flashlight as an alert vs. an activity (B3).** An alert can't hold a slider for long. An
  activity matches how the torch behaves: it stays on until you turn it off.

## Left to the builder

- Exact sizes and springs, tuned on the emulator screenshots and then on the phone.
- How the dots and the drag-follow look, within the rules above.
- Which emulator checks prove each item (each item gets at least one).
