# Stage 8 design: island stack, movable edge handles, chop that works, floating button, two actions

Date: 2026-12-16. Branch `stage8`, from `main` at c46934f.

## Why

The owner's Stage 8 request:

1. The roadmap row for Stage 8 (`2026-12-12-next-level-design.md` row 8): floating button redesign (idle fade, menu, auto-hide), a shade pull that follows the finger, "Previous app" and "App shortcut" actions, standby battery measurement for flip.
2. **Island widgets "just like the attached image":** several cards stacked under the camera. The image shows media, stopwatch, recording and charging cards, one above another.
3. **Edge handles moved directly on screen, any time,** "similar to how I can place the floating button anywhere", without opening the app.
4. **Chop "most of the time doesn't work on the lock screen or when the phone is off".**
5. **An option for another, better app icon.** Three concepts were drawn. On seeing them the owner said "leave the icon as it is for now", so the icon is out of this stage.
6. "Everything you suggested": this includes the Stage 7 deferred minors.

The owner handed over every how-it-is-built decision ("take decisions on your own and make sure the output is the best") and asked for side agents and parallel work. Five research agents read the code and the platform. Their findings are the basis for the calls below.

## Goals

- Opening the island shows every running live card and the user's widgets as one stack of full-width cards, like the image.
- Up to 4 home-screen widgets in the island, which can be reordered.
- Touch and hold an edge handle, then drag it along the edge. It works anywhere, any time the handle is showing.
- Chop works on the lit lock screen as reliably as on the home screen. With "Screen off too" on, it works with the screen off, including on phones without a wake-up motion sensor, such as the owner's Pixel 11 Pro XL.
- Floating button polish: a calmer fade, tuck into the edge, a button menu, sit above the keyboard, and TalkBack support.
- New actions: "Previous app" and "App shortcut".
- A written, scripted overnight battery method for flip and screen-off motion. No batterystats reset.

## Non-goals

- **A shade pull that follows the finger.** It is not possible for a third-party app: while a finger is down on Gestura's window, Android cancels any injected touch on the first real move (`MotionEventInjector.cancelAnyPendingInjectedEvents`), and the touch can't be handed to SystemUI. The shade keeps opening once the pull starts, as now. The roadmap row is closed with this reason.
- Edge handles on the top or bottom edge. The top blocks the notification pull, and apps can't exclude the bottom home gesture.
- Moving a handle to the other side. Actions are stored per side, so a moved handle would silently take the other side's actions.
- Other apps' modern (pinned) shortcuts. Only the home-screen app may run those (`hasShortcutHostPermission`).
- Any app icon change. The owner deferred it after seeing the concepts; they are kept in `docs/icon-concepts/` (`concept_2`, "Swipe G", was the pick).

## Anti-goals (a failure even if it works)

- A battery cost the user didn't choose. Every mode that keeps the processor awake is opt-in, and its text says it costs battery.
- Any existing gesture getting worse: edge swipes, slides, double taps, SWIPE_IN_HOLD, the back gesture, chop on the home screen.
- A dead end: today "Screen off too" is greyed out on the owner's phone ("Your phone can't run this gesture with the screen off"), so the owner had no way to get screen-off chop at all.
- Logging notification text, contact names or phone numbers.

## Constraints

- minSdk 31, targetSdk 37. Kotlin, Jetpack Compose, one accessibility service.
- New strings in all 7 locales: values, de, es, fr, hi, ja, pt-rBR.
- Device-specific state (positions, widget ids, shortcut intents) goes in `Prefs.device`, which is not backed up.
- The gate (`testDebugUnitTest lintDebug assembleDebug`) passes per task. The emulator suite (`tools/emulator-test.sh 37.2`) runs once at the end, plus phone checks the owner runs.
- No GPL code. Expressive Island was studied for ideas only.

## Approaches considered

**Island stack**
- (a) Widgets only: several widgets stacked, live cards unchanged (one at a time, swipe sideways).
- (b) One stack: when opened, the island shows every ranked live card, then the widgets.
- (c) A separate widget panel, outside the island.

Chosen: **(b)**, delivered in two tasks (widgets first, then live cards joining the stack). It is what the image shows; (a) gives only half of it, and (c) isn't "in the island".

**Moving edge handles**
- (a) Touch and hold, then drag.
- (b) A visible grip tab on each handle.
- (c) Double-tap then drag.

Chosen: **(a)**. (b) adds visual clutter and a target that conflicts with swipes. (c) collides with the edge double-tap gesture. A still long-press is unused today: it is passed through as a tap.

**Chop with the screen off and no wake-up accelerometer**
- (a) Significant-motion sensor as a low-power pre-filter.
- (b) Partial wake lock while the screen is off.
- (c) Partial wake lock, released after the phone has been still for 15 minutes and taken again on significant motion.

Chosen: **(c)**. (a) alone doesn't work: significant motion fires once and seconds late. (b) keeps the processor awake all night on a nightstand. (c) costs battery only while the phone is being carried or used.

## Design

### 1. Chop that works on the lock screen and with the screen off

**Root causes (from the code):**
- Every screen on/off calls `MotionHub.register()`. Screen on and screen off use different `Sensor` objects (`accel` vs `accelWake`), so the "unchanged" check never short-cuts. `register()` unregisters everything and calls `resetDetectors()`, which wipes the chop state and the gravity filter. The filter needs about 0.5 s to settle again.
  - A first flick that lights the screen, or a chop made just after pressing power, is lost.
  - `ACTION_SCREEN_ON` also arrives hundreds of ms after the display is lit.
- On the owner's phone, `getDefaultSensor(TYPE_ACCELEROMETER, true)` is null. So `canRunScreenOff` is false, the "Screen off too" switch is greyed out, and nothing listens with the screen off. Twist (`gyroWake`) and flip (`accelWake`) are the same: flip only works with the screen on there.
- With the switch on (on other phones), screen-off chop runs at 50 Hz. The detector was tuned at 100 Hz, and short peaks are undersampled.
- The app holds no wake lock. Detection, the proximity check and the action can be split across suspend cycles.

**Changes:**
1. **Re-registering keeps detector state.**
   - `register()` stops calling `unregisterListener(this)` for everything. It unregisters only the sensors that leave the set and registers the ones that enter it.
   - `resetDetectors()` runs only when a sensor *type* (accelerometer, gyroscope, proximity) starts after being absent. A swap between the wake-up and normal sensor of the same type, or a rate change, keeps all state.
   - Pure helper `MotionHub.typesStarting(old: Set<RegKey>, new: Set<RegKey>): Set<Int>`, unit-tested. `RegKey(type, wakeUp, rateUs, latencyUs)`.
2. **React to the display, not just the broadcast.**
   - A `DisplayManager.DisplayListener` on the default display calls `motion.update()` when `Display.state` changes between ON and anything else.
   - The broadcasts stay as a fallback. Both are idempotent because `register()` short-cuts on equal sets.
3. **Screen-off chop at the tuned rate.** `SCREEN_OFF_RATE_US` becomes 10,000 (100 Hz); latency stays 100 ms.
4. **A short wake lock for the action.** On `fire()` of any motion gesture while the screen is off, take a timed `PARTIAL_WAKE_LOCK` ("gestura:motion", 3 s), released when the action has run. Detection, the pocket check and the action then run without suspending. This adds the `WAKE_LOCK` permission (normal, install-time).
5. **"Awake mode" for phones without wake-up motion sensors.**
   - When "Screen off too" is on for chop or twist and the matching wake-up sensor is missing, `MotionHub` holds a `PARTIAL_WAKE_LOCK` ("gestura:screen-off") while the screen is off. It registers the normal sensors at the screen-on rates. Flip rides along: while the lock is held, flip uses the normal accelerometer too.
   - **Stillness release:** a pure `StillnessTracker`, fed accelerometer magnitude, reports "still" once the magnitude has stayed within 0.35 m/s² of the phone's own resting value for 15 minutes. The resting value is the mean magnitude over the first 2 s of a quiet stretch, re-seeded whenever the deviation is exceeded, and must lie within 1.5 m/s² of standard gravity (so free fall or a vehicle isn't rest). Measuring against fixed gravity was rejected in Stage 8 review: ordinary accelerometer offset of a few tenths would keep some phones, or one orientation, "moving" all night. Then:
     - the lock is released and the motion sensors are unregistered;
     - a one-shot `TYPE_SIGNIFICANT_MOTION` trigger (a wake-up sensor on the owner's phone) is armed;
     - when it fires, or when the screen turns on, the lock and the sensors come back.
     - If the phone has no significant-motion sensor, stillness release is off and the lock is held whenever the screen is off.
     - **The known limit:** significant motion is meant for walking, so picking the phone up off a table may not trigger it. After 15 minutes lying still, a screen-off chop then needs the screen turned on once (or a walk) first. The setting text says so.
     - A second switch under it, **"Also while it lies still"** (default off), turns stillness release off for users who accept the overnight cost.
   - **Fresh opt-in:** the existing `chop_screen_off` / `twist_screen_off` values are backed up and could already be true. Awake mode also needs a new device-only key `motion_awake_ok`, set only when the user turns the switch on and confirms a dialog ("This keeps your phone partly awake while the screen is off. It uses noticeably more battery."). Without it, a phone without wake-up sensors behaves as today.
   - **Settings text (the switch is no longer greyed out):**
     - With wake-up sensors: "Screen off too — Works with the screen off. Uses a little more battery."
     - Awake mode: "Screen off too — Keeps the phone partly awake while the screen is off and you're carrying it, so this uses noticeably more battery. Measured cost is in Battery use below."
     - After the owner's overnight measurement, the wording adds the figure.
6. **Diagnostics, debug builds only** (`MotionHub.log {}`, which is gated on `BuildConfig.DEBUG`):
   - each register: sensor name, wakeUp, `fifoMaxEventCount`, rate, latency, screen state, and whether state was kept;
   - for each chop burst that ends without firing, why: knock / weak / tainted / gap, with peak/threshold and activeMs;
   - each `onMotion` gate result: call, lock screen, too soon, pocket (raw proximity), timed out;
   - wake lock taken / released, stillness reached, significant motion fired.
7. **TooSoonGuard uses `elapsedRealtime`**, not `uptimeMillis`, so a suspend doesn't stretch its window. `inCall()` keeps its current meaning (any non-normal audio mode); this is noted, not changed.

### 2. Edge handles moved by touch and hold

- **Lift.** On DOWN, `EdgeHandles` posts a `lift` runnable after `max(ViewConfiguration.getLongPressTimeout(), 500)` ms, next to the existing `hold` runnable. It is cancelled by:
  - movement beyond `scaledTouchSlop` from DOWN, in any direction;
  - a second pointer, UP, or CANCEL;
  - the "Lock handle position" switch being on.
  Every existing gesture therefore runs exactly as today, because each one needs movement first. A still touch is not a back gesture, so the system back gesture isn't affected.
- **Lifted state:**
  - Haptic `DRAG_START` on API 34+, `LONG_PRESS` below, gated on `Prefs.vibrates`.
  - The edge bubble hides (`onEdgeRelease`).
  - This one handle switches to the editing look: the existing `drawEditing` and the `Drag.MOVE` branch of `adjust()`, 44 dp wide.
  - Movement uses `rawY`. Length stays fixed. Horizontal movement is ignored, except as cancel.
  - A `SEGMENT_TICK` haptic plays at the top and bottom limits, and once when the handle passes its starting spot (a 12 dp detent).
- **Drop:**
  - Moved less than 8 dp: nothing changes, and no tap is sent.
  - Otherwise the position is saved through the existing `onEdgeAdjusted` (device prefs) with a `GESTURE_END` haptic.
  - A lifted touch never produces a tap, a pass-through or an action.
- **Cancel:**
  - dragging more than 96 dp inward snaps back with a `REJECT` haptic;
  - ACTION_CANCEL also reverts;
  - screen-off mid-drag reverts.
- **The pure logic lives in `EdgeLift`** (new file), unit-tested:
  - `EdgeLift.decide(downMs, nowMs, dx, dy, slopPx, pointers, locked, timeoutMs): Boolean` says whether to lift;
  - `EdgeLift.drop(startPermille, movedPx, inwardPx, ...)` returns `Keep | Save(permille) | Revert`.
- **Settings:**
  - "Lock handle position" switch in the Edge page's Sides section (default off), searchable;
  - "Adjust on screen" stays for length;
  - `edge_adjust_button_sub` and the how-to text gain "Touch and hold a handle to move it."
- **TalkBack:** handles are hidden from TalkBack, so the Position sliders stay the TalkBack path. No change.

### 3. Island: a stack of cards

**Task A: several widgets.**
- **Storage:** `ISLAND_WIDGETS` is an ordered list of `id:pkg` in device prefs, with at most 4 entries. The old `ISLAND_WIDGET_ID` / `ISLAND_WIDGET_PKG` keys migrate once into a one-item list and are deleted. Pure `WidgetList` (parse / encode / add / remove / move / migrate) is unit-tested. `DEVICE_KEYS` and the backup check in `gesture-checks.sh` are updated.
- **Hosting:** `IslandWidget` keeps a map of id → `AppWidgetHostView` under the one existing `HOST_ID`. Uninstall handling and `updateAppWidgetSize` run per id. It listens while the screen is on, as now.
- **Setup:** `IslandWidgetSetup` tracks one in-flight id per add flow. "Add widget" is disabled at 4, with the text "Up to 4 widgets".
- **Island page:** a "Widgets" list replaces the single row. Each row shows the widget label and app name, with Move up, Move down and Remove buttons (these are also the TalkBack path), plus "Add widget".
- **Card height:** each widget card's height comes from the provider's `minHeight` / `targetCellHeight`, clamped to 96–232 dp. Each card gets its own `HitTargets.Forward("widget:<id>")`.

**Task B: one stack.**
- **When the user opens the island** (tap or swipe down on the pill, exactly the existing EXPAND moves), the expanded island shows, top to bottom:
  1. every running live activity in the code's `IslandPriority` order (`IslandModel.kt:8`: call, timer, navigation, torch, live updates, media, …). Charging joins the stack whenever the phone is charging, even though the pill keeps hiding it behind other activities (`IslandState.kt:204-207` is unchanged for the pill);
  2. then the widgets, except on the lock screen, where widgets stay hidden as today.
- **The stack opens only by user action.** Nothing opens the island on its own today (`IslandController.kt:275, 490`), and that stays so. Alerts and peeks are unchanged: an alert showing when the user expands keeps today's behaviour (OPEN_ALERT / the alert card), and the stack is shown only when no alert is up.
- **With one live activity and no widgets, the stack is today's single expanded card**, pixel for pixel. The stack mode starts at two items.
- **Layout:**
  - cards are full width with 8 dp gaps; each live card keeps today's look (`ExpandedContent`, `MediaCard`, `ClockCard`, `ChargingCard`);
  - the first card's top joins the camera band, as today's single card does;
  - the draw window grows to fit, up to 75% of the screen height, and scrolls beyond that (lazy column; host views are created only for widgets in view).
- **Touches while the stack is open: the drawing window takes them, as widget mode does today** (`IslandOverlay.kt:134-149`, generalised from "widget open" to "stack open"). The touch window stays for the band only. In the stack:
  - tap on a live card opens its app (today's OPEN_MAIN for that activity); its buttons (play/pause, skip, stopwatch pause/flag/stop…) are real Compose buttons;
  - touches on a widget card go to the widget, as today;
  - no sideways moves inside the stack: media is skipped with its buttons;
  - vertical drag scrolls the list when it can scroll. An upward drag that the list can't consume (content fits, or already scrolled to the end) closes the stack once it passes 48 dp (nested-scroll post-scroll);
  - tap outside the stack, or Back, closes it;
  - after 6 s without a touch it closes, as today, with the timer restarting on any touch or scroll inside the stack.
- **The pill:** sideways swipes on the collapsed pill still pick which activity the pill shows. Page dots are not shown in the stack.
- **TalkBack:** while the stack is open the drawing window is exposed to TalkBack (as widget mode is today). Each card is a node labelled "<card name>, 2 of 5", buttons keep their labels, and the lazy column provides scroll actions. Hover routing to widgets stays. A "Close" action is on the stack node.
- **The state model:** `IslandState.expand` gains `stack: Boolean`. The UI gets `Mode.Stack(cards: List<StackCard>)` with `StackCard = Live(LiveDetail, key) | Widget(id)`. Pure `IslandState.stackCards(ranked, charging, widgets, lockScreen)` is unit-tested, including charging joining and widgets hidden on the lock screen.

### 4. Floating button

- **Fade:** after 3 s idle, fade over 1 s to the chosen idle opacity (default 45%, unchanged). Never below 20%. No fade while TalkBack touch exploration is on.
- **Tuck:** releasing a drag with more than half of the button past the screen edge tucks it: only 40% stays visible, at the edge. A tap untucks it and does not run the tap action; a drag works as normal. The tucked state is saved with the position (device prefs).
- **Button menu:**
  - A new bubble-only action, "Button menu", is the default for long-press. The long-press default changes from None to Button menu; users who stored another long-press action keep theirs.
  - The menu is a small Material 3 list in its own overlay window, placed beside the button on the screen side. Items:
    - Hide for 1 hour
    - Hide in this app
    - Move to other side
    - Button settings
  - It closes on an outside touch, Back, or after `getRecommendedTimeoutMillis(8000)`.
- **Hide for 1 hour:** saves a time in device prefs. The Floating button page shows "Hidden until 14:30" with "Show now".
- **Hide in this app:** adds the current app to a button-only exclusion list (backed-up prefs, the same format as the existing exclusions). The Floating button page lists these apps with Remove buttons.
- **Keyboard:** the existing "Hide when the keyboard is open" switch becomes a choice between "Hide" (as now) and "Move above it". "Move above it" places the button above the `TYPE_INPUT_METHOD` window's top while the keyboard is open, then returns it.
- **TalkBack:** custom actions Open menu, Move to other side and Hide for 1 hour on the button node.
- **Pure logic, unit-tested:** `BubbleTuck.shouldTuck(xPx, sizePx, screenW, side)`, `BubbleHide.hiddenNow(untilMs, nowMs, pkg, hiddenApps)`, `BubbleKeyboard.y(buttonY, sizePx, imeTop, marginPx)`.

### 5. Previous app action

- `TapAction.PREVIOUS_APP` (Group.SYSTEM).
- `RecentApps` tracks the `previous` package in memory, never saved, **only while Previous app is assigned** to some gesture, button slot or panel/tile item. `previous` is the last different, launchable, non-launcher, non-Gestura app. The in-app disclosure line about app history (`strings_gestures.xml:264`, all 7 locales) gains "or while Previous app is assigned to a gesture".
- **Run:**
  - On a verified Launcher3 launcher (`LauncherGuard.VERIFIED_LAUNCHER3`): `GLOBAL_ACTION_RECENTS`, then a second `GLOBAL_ACTION_RECENTS` when the launcher's window-state event arrives (timeout 600 ms). Launcher3 then opens the previous task exactly.
  - Otherwise, or if the event doesn't arrive: launch `previous` through `LaunchActivity` with its launch intent.
  - Nothing to switch to: the failure haptic plus the HUD text "No previous app".
- `PRIVACY.md`: the previous app is held in memory only.

### 6. App shortcut action

- `TapAction.APP_SHORTCUT`. The gesture's own pref stores just `APP_SHORTCUT`; the shortcut itself is stored in device prefs under `app_shortcut_<slot key>` (the gesture pref key, e.g. `edge_left_SWIPE_IN`) as `{name, intentUri, iconPng(base64, 96 px)}`. One shortcut per gesture.
- Offered for gestures and the floating button only, not panel tiles or Quick Settings tiles (they have no slot) in this stage.
- After a restore on another phone the choice is backed up but the shortcut isn't: the action row reads "App shortcut — set up again", and running it gives the failure haptic plus the HUD text "Shortcut not set up on this phone".
- **Picker:**
  - lists activities answering `ACTION_CREATE_SHORTCUT` (a new `<queries>` entry), with app icon and label;
  - launches the chosen one for a result from `MainActivity`;
  - accepts only results carrying `EXTRA_SHORTCUT_INTENT`. Otherwise it shows "This app's shortcuts only work on the home screen."
- **Safety on store and launch:**
  - `toUri(URI_INTENT_SCHEME)`, parsed back without `URI_ALLOW_UNSAFE`;
  - selector cleared, `FLAG_GRANT_*` stripped;
  - rejected if it resolves to Gestura's own package;
  - `ACTION_CALL` rewritten to `ACTION_DIAL`, so no CALL_PHONE permission;
  - launched through `LaunchActivity` with `NEW_TASK`.
  - Pure `ShortcutIntent.sanitize(intent, ownPackage): Intent?` is unit-tested.
- **Phone survey (plan step):** list the phone's `CREATE_SHORTCUT` activities and record which ones return the legacy extra. The picker shows all of them, and refusal is handled per result.
- `PRIVACY.md`: shortcut intents can contain a phone number or an address. They stay on the device and are not backed up.

### 7. Standby battery measurement

- New `tools/standby-drain.sh snapshot <label>` saves, to `battery-runs/<date>-<label>/`:
  - `dumpsys batterystats --checkin`
  - `dumpsys batterystats --charged com.gestura.app`
  - charge counter
  - `dumpsys sensorservice`
  - `dumpsys power | grep -i wake`
- `tools/standby-drain.sh compare <A> <B>` prints:
  - screen-off hours;
  - µAh per hour from the charge counter;
  - Gestura's CPU ms, sensor time and wake locks per hour.
- It never resets batterystats. It works over wireless debugging, so the phone isn't charging.
- `battery-runs/` is git-ignored.
- `docs/battery.md` holds the procedure: two nights each for flip-only, chop screen-off on (awake mode), and everything off; the same place and Wi-Fi.
- The rule: under 1 mAh/h difference ships as is; above that, raise `FLIP_LATENCY_US` or tighten stillness. Results update `docs/battery.md`, the settings text, and memory.

### 8. Stage 7 deferred minors

1. The HUD's y position is computed when it shows, not when it's prepared.
2. An island window added while the panel is open is re-added below the panel's z-order (the panel is re-attached last).
3. A double or triple tap mapped to the panel prepares the panel on the pref change, not at the next screen-on.
4. `TooSoonGuard` claims its slot atomically (one swing can't fire two gestures).
5. Status rows get a `stateDescription` (OK / Needs attention).
6. Recent gestures show the day ("Yesterday 21:14") when it isn't today.
7. `QS_TILE_PREFERENCES` opens the app for every Gestura tile; the Lock tile's long-press opening the app is intended and documented, so no code change.
8. `PRIVACY.md` says "Home → Feedback".
9. Home's Quick check card uses the dark tertiary container in dark mode.

## Left to the builder

- Exact composable structure, animation curves, and string wording beyond what is quoted here, in the app's existing voice.
- File split within each area, following existing patterns.
- The exact `HitTargets` refactor for multiple widget cards.

## Risks

- **Awake-mode battery.** Unknown until measured. Stillness release bounds the overnight cost. Phone measurement is required before the Play text quotes a number.
- **Wake locks in deep Doze** may be ignored for the accessibility service. Deep Doze needs stillness, and stillness release already lets go of the lock then.
- **Edge-lift false positives:** a resting thumb. The 8 dp no-move rule and the lock switch cover this. Timing is tuned on one person (see memory); recheck with a second person.
- **Widget memory:** up to about 15 MB of bitmaps per widget, in the service's process. The cap of 4 and lazy creation bound this.
- **The island stack is the largest state change in this stage.** It is its own task with its own emulator checks.

## Testing

- **Unit tests (JVM):** `typesStarting`, `StillnessTracker`, `EdgeLift`, `WidgetList`, `stackCards`, `BubbleTuck`, `BubbleHide`, `BubbleKeyboard`, `ShortcutIntent.sanitize`, previous-app tracking, TooSoonGuard atomic claim, and recent-gesture day labels.
- **Emulator checks** in `tools/gesture-checks.sh`:
  - lifting and moving a handle with a held touch (`input motionevent DOWN`, sleep, MOVE, UP), with the position pref changed;
  - a quick swipe still runs its action;
  - lock switch;
  - two widgets in the stack (two grantbind widgets);
  - live card + widget stack order;
  - Previous app on the emulator's Launcher3;
  - button menu items;
  - tuck;
  - register keeps state across a screen-off/on (debug log "kept state").
- **Phone checks** the owner runs:
  - chop on the lock screen just after pressing power;
  - chop with the screen off in awake mode;
  - the overnight drain runs;
  - lifting handles with a thumb;
  - two real widgets;
  - Previous app;
  - a contact direct-dial shortcut.
