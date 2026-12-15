# Gestura Stage 7 "Feedback and reliability": design

Date: 2026-12-15. Branch: `gestures`. Roadmap: `2026-12-12-next-level-design.md` (Stage 7 row).

## Intent

Every gesture should be easy to trust in daily use:
- you always know whether it worked;
- it doesn't fire when you didn't mean it to;
- when something is broken, Gestura says what and offers the fix.

The owner approved the design below as proposed ("sounds right, write it up"). Everything in it is the owner's approved scope. Lines marked *(my call)* are details I settled that the owner didn't discuss.

Success means the following:
- After any gesture you can tell, without looking at the screen, whether it ran, was blocked, or did nothing.
- A missing permission is found by Gestura before the user finds it by a gesture failing.
- Accidental triggers are visible after the fact, and the most common kind (one movement firing twice) can't happen.
- Pausing every gesture takes one tap from Quick Settings.

## What exists today

- **Message pill** (`Hud.kt`): shown by about a dozen toggle actions (Do Not Disturb, rotation, ringer, keep awake, brightness and others) and by "Needs access". When the island is on, the message goes into the island instead (`routeHud`).
- **Vibration** (`GesturaService.buzz`): predefined click and double-click effects in a few places. The edge handles use Android's gesture-threshold haptics, the panel uses toggle haptics, and settings switches use Compose toggle haptics. Home has a "Vibration" switch (`Prefs.KEY_HAPTICS`).
- **Quick Settings tile** (`GesturaTile`): locks the phone. It is always shown as inactive, and opens Gestura when the service is off.
- **Watchdog** (`Watchdog.kt`): a notification when the service is off or stopped, or Advanced Protection blocks it. Nothing checks the other permissions.
- **"Try it" card** (`TryItCard`, `GestureLab`): on the motion gestures' pages (chop, twist, back tap, shake, flip, wave). While the page is open, the gesture is detected and shown instead of running.
- **Guards**: motion gestures are ignored during a call, in a pocket (proximity covered, with Pocket protection on), and on the lock screen unless allowed.
- **Panel icons**: the shortcuts panel loads each recent app's icon while drawing (`ShortcutsPanel.kt`, `remember { InstalledApps.icon(...) }`), on the main thread.

## Approaches

1. **One feedback layer over the existing pieces. Picked.** Keep the message pill, the island routing, the tile, the watchdog and the Try it card. Put one "feedback" decision in front of every action: which vibration, whether a message shows, what gets recorded. Add a status page, a pause tile and a recent-gestures list. This builds on what already works, and every gesture gets the same rules.
2. **An ongoing "Gestura" notification with pause and status.** Rejected:
   - it needs the notifications permission;
   - it puts a permanent notification in the shade;
   - Quick Settings already holds the same controls without either cost.
3. **Turn the existing lock tile into an on/paused tile.** Rejected: it changes what a tile people already use does. A second tile adds the new control and leaves the old one alone.

## The design

### 1. One feedback language

Every action run by a gesture ends in exactly one outcome, and each outcome has one vibration and a message rule.

| Outcome | Vibration | Message |
|---|---|---|
| **Done**, result visible (lock, home, back, recents, open app, camera, screenshot, panel, notifications, Quick Settings) | short click (none for Lock: the screen going off is the feedback) | none |
| **Turned on** (a toggle action switched something on) | Android's "toggle on" | as today, e.g. "Do Not Disturb on" |
| **Turned off** | Android's "toggle off" | as today |
| **Done, result not visible** (media play/pause, next, previous, mute) | short click | new: "Next track", "Previous track"; "Paused" / "Playing" only when the real playback state is known (see below) *(my call: these happen with the screen off or another app on top)* |
| **Blocked** (needs access, during a call, on the lock screen when not allowed) | Android's "reject" | "Needs access" as today; the others only when the screen is on, e.g. "Not during a call" |
| **Swallowed** (in a pocket; too soon after the last motion gesture, see 3) | none | none: only recorded in Recent gestures |
| **Nothing to do** (gesture set to Nothing) | none | none |

Rules:
- **Never vibrate in a pocket.** A gesture blocked because the proximity sensor is covered gives no vibration and no message. It is only recorded (see 3).
- **Too soon is silent too.** The too-soon guard swallows the second detection of one movement; a reject buzz right after the action's click would make one movement feel like two *(my call, from the builder check)*.
- **Play/pause state.** Play/pause sends one toggle key, so Gestura doesn't know which way it went. When notification access is granted (the island's media tracking), the message reads the session's new state: "Paused" or "Playing". Without it, play/pause gets the click only, no message: a wrong "Paused" is worse than none *(my call)*.
- **Panel picks.** Actions picked in the shortcuts panel go through the same feedback rules (a toggle tile keeps its own tile haptic and doesn't vibrate twice). They are not recorded in Recent gestures: a tap on a panel tile is a deliberate touch, and the list is for spotting accidental triggers *(my call)*.
- **Feedback setting.** The Home "Vibration" switch becomes a "Feedback" choice: "Vibration and messages" (default), "Vibration only", "Off". "Needs access" always shows, whatever the choice, because otherwise the gesture looks broken *(my call)*.
- **The island.** Messages keep going into the island when it's on, exactly as today.
- **Haptics.** Use Android's own haptic constants (toggle on/off, reject, confirm) on API 34+, through a view Gestura already has on screen (the HUD or an overlay window). Below 34, or with no view, use predefined vibration effects (click, double-click, heavy click) *(my call)*. Respect the phone's own touch-feedback setting where the system does this for view haptics.
- **Existing exceptions stay:**
  - the edge handles' arm and disarm haptics while dragging;
  - flip-to-silence's own vibration mode;
  - the panel's tile haptics.
  These are feedback during a gesture, not after an action.

### 2. Status page with Fix buttons

- **Where:** tapping Home's status card opens a new "Status" page. When something needs attention, the card itself says so: "2 things need attention" (pluralised), in the warning style the card already uses for "Gestura is off".
- **Rows:** one per thing Gestura depends on, each showing a green check or a problem with a **Fix** button. A row appears only when a feature the user has turned on needs it, so nothing nags about unused features:

| Row | Shown when | Problem when | Fix opens |
|---|---|---|---|
| Accessibility service | always | off, stopped, or blocked by Advanced Protection | the same targets as Home's card today |
| Notifications | always | the notifications permission is denied | app notification settings (so the watchdog can warn) |
| Notification access | island on with media or message alerts, or reply on | the island listener isn't enabled | notification access settings |
| Do Not Disturb access | any gesture or panel item set to a Do Not Disturb, silent or ringer action, or flip-to-silence on | access not granted | DND access settings |
| Modify system settings | slide for brightness on, or any auto-rotate, brightness or keep-awake action chosen for a gesture or in the panel | `Settings.System.canWrite` false | the app's write-settings page |
| Battery | always | the app is background-restricted (`ActivityManager.isBackgroundRestricted`) | the app's battery page (app details) *(my call: not "ignore battery optimizations", which Play restricts and an accessibility service doesn't need)* |

- "Chosen" means set for any gesture slot or shown in the shortcuts panel (when the panel is reachable), so a "Needs access" from any path always has its row on the Status page *(my call, from the builder check)*.
- The page re-checks every time it comes back on screen (after a Fix). It also says plainly when all is well: "Everything is working".
- "Needs access" from a gesture also offers the Fix: tapping its message opens the Status page *(my call; the island message can't be tapped while it's a passing alert, so this applies to the plain pill only)*.

### 3. Recent gestures

- A list on the Status page: the last 30 gesture events. Each event has:
  - the time;
  - the gesture (e.g. "Chop chop");
  - the action, or what blocked it (e.g. "Flashlight", "Blocked: in a pocket", "Blocked: too soon", "Needs access").
- **Kept only on this phone:** in the device-only prefs file that is never backed up (`Prefs.device`, or a sibling file also excluded from backup). Events older than 24 hours are dropped *(my call)*.
- **Never recorded:** notification text, screen content, or what the user typed. The app name for "Open app" is recorded, because the user picked it.
- A "Clear" button empties it.
- **Too-soon guard:** after a motion gesture runs an action, motion gestures are ignored for 1.5 s, recorded as "Blocked: too soon". This stops one movement firing twice. Flip and put-away are exempt; they are states, not taps. The value is tunable on the real phone *(my call: 1.5 s, starting point)*.
- The guard applies to motion gestures only. Double-tap, volume double press and edge swipes are deliberate touches and keep their current timing.

### 4. Pause tile

- A second Quick Settings tile, "Gestura", next to the existing "Lock" tile (which stays exactly as it is).
- **States:**
  - **On:** active. Subtitle "On".
  - **Paused:** inactive. Subtitle "Paused".
  - **Service off:** inactive, subtitle "Off". A tap opens Gestura, as the lock tile does today. (Not "unavailable": Quick Settings ignores taps on an unavailable tile.)
- **Tap:** pauses or resumes.
- **Long-press:** opens Gestura (`ACTION_QS_TILE_PREFERENCES`).
- **While paused:**
  - every gesture is ignored: motion, double-tap, status-bar tap, brightness slide, edge handles, volume double press, floating button;
  - edge handles and the floating button are hidden;
  - the island keeps running (it shows things, it isn't a gesture).
  - Volume keys behave like Android's.
- Pause lasts until resumed, survives restarts, and is device-only (not backed up).
- Home's status card shows "Paused" with a Resume button, so a forgotten pause is found.
- Home's existing "Paused" state (every gesture switched off, `status_paused_title`) is renamed "All gestures are off", so the two never share a word *(my call)*. The card shows the first that applies:
  1. Gestura is off, stopped, or blocked (as today);
  2. Paused (the tile or the Status page switch);
  3. N things need attention;
  4. All gestures are off;
  5. Ready (as today).
- Pause is also a switch at the top of the Status page *(my call: reachable without Quick Settings, which TalkBack users may find harder)*.

### 5. Speed

- **Panel icons off the main thread.**
  - Recent-app icons load in the background into a small in-memory cache, keyed by package and size and limited to what the panel shows.
  - A same-size placeholder holds the place, so the panel doesn't jump.
  - The cache clears when an app is updated or removed, using the package broadcasts the island widget already listens to.
- **Windows ready before first use.**
  - The shortcuts panel window and the message pill window are built shortly after the service starts, while the phone is idle, and kept hidden.
  - This is the same pattern the edge bubble uses ("build the swipe bubble ahead of the first swipe").
  - Built only for features that are on. Released when the feature is turned off and in `onTrimMemory` at a background level *(my call)*.
- **Measure.** The debug build logs the time from a gesture to its window's first frame, before and after this change. This gives the owner a number, not a feeling.

### 6. Try it for more gestures

- **Double-tap.** The Double-tap page gets a Try it card. Double-tapping the card's area uses the same detector and the same "Tap speed" setting as the real gesture. It says "Got it" or "Too slow: tap a little faster" when the two taps were a little further apart than allowed (up to 1.5× the limit) *(my call)*.
- **Volume keys.** The volume page gets a Try it card. While it's on screen, pressing a volume key twice shows "Got it: volume up twice" instead of running the action. A single press still changes the volume, as today.
- Edge gestures and the brightness slide get no card: their own bubble and slider already show what they do as you move.

## Non-goals

- Floating button redesign (Stage 8).
- New gestures or new actions.
- Changing what any existing gesture or action does, beyond the feedback and the too-soon guard.
- Any network use, analytics or crash reporting.

## Anti-goals

- Vibrating in a pocket or bag.
- Slower gestures. Feedback runs after the action starts, never before it.
- Noticeably more battery or memory. Ready-built windows only for features that are on, released under memory pressure.
- Recording notification text, screen content or anything typed.
- Nagging about permissions for features the user doesn't use.
- A black band over the status bar (standing rule).
- Anything TalkBack users could do before but can't after. Messages stay announced as they are now; the Status page and tiles are fully labelled.

## Constraints

- minSdk 31, targetSdk 37, Kotlin and Compose as the app uses today. No new dependencies.
- All new text is in the 7 locales (en, de, es, fr, hi, ja, pt-BR).
- New stored values follow the backup split from Stage 6b:
  - pause and recent gestures are device-only;
  - the feedback choice is a preference and is backed up.
- Existing users' "Vibration" off becomes "Feedback: Off"; on becomes "Vibration and messages". Migrated once.
- No GPL code. Competitor apps may be studied, never copied.
- Privacy policy and Play listing updated:
  - the recent-gestures list (what it stores, that it stays on the phone, 24 h);
  - the Status page's checks.

## Testing

- **Unit tests:**
  - the outcome-to-feedback mapping (each row of the table in 1, including "never in a pocket" and "Needs access always shows");
  - the too-soon guard (timing, exemptions);
  - the recent-gestures list (limit, 24 h drop, clear, no forbidden fields);
  - which Status rows show for which settings;
  - tile state from service and pause state;
  - the Vibration → Feedback migration.
- **Emulator checks** (added to `tools/gesture-checks.sh`):
  - the pause tile pauses and resumes, and a paused double-tap doesn't lock;
  - the Status page lists a missing permission and its Fix opens the right screen;
  - a media action shows its message;
  - a chop twice in a row runs once and records "too soon";
  - the Double-tap and volume Try it cards;
  - the panel opens without main-thread icon loading (logged).
- **Screenshots:** the Status page, Home's attention card, Home's paused card, the new Try it cards and the tile, in light and dark and at font scale 1.0 and 2.0.
- **On the owner's phone:**
  - vibration feel for each outcome;
  - the 1.5 s too-soon value;
  - first-open speed of the panel.

## Left to the builder

- How the feedback layer is wired into `ActionRunner` and the gesture paths: one function or a small class, as long as every path goes through it.
- The exact layout of the Status page within the Stage 6 page style (segmented groups, `LargeFlexibleTopAppBar`).
- How ready-built windows are scheduled after service start.
- The tile icons (in the style of `ic_tile_lock`).
- Whether recent gestures live in `Prefs.device` or a sibling device-only file.
