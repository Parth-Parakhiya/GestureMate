# Edges and Shortcuts Panel Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Edge swipes that feel like Android's back gesture; a shortcuts panel that looks like
system UI in two styles: today's card, polished, and a new Samsung-style edge strip. Also, the
volume card on by default.

**Architecture:**
- The panel keeps one content model (toggles, recents, shortcuts) and gets a second layout.
  Pure geometry lives in `PanelLayout.kt`, and the strip's UI in `PanelStrip.kt`. Both
  layouts share helpers in `ShortcutsPanel.kt`.
- Edge arming moves into a pure `EdgePull` class that `EdgeHandles` drives.
- The swipe bubble gets a pure shape function `bubbleShape(...)`, which `EdgeBubble` draws.

**Tech Stack:** Kotlin 2.5, Jetpack Compose (BOM 2026.12.00, material3 1.5.0), JUnit 4 unit
tests, the bash emulator suite (`tools/emulator-test.sh` → `tools/gesture-checks.sh`).

**Spec:** `docs/superpowers/specs/2026-12-12-edges-panel-design.md`

## Global Constraints

- minSdk 31, targetSdk 37. Haptic constants from API 34 are guarded with
  `Build.VERSION.SDK_INT >= 34`.
- No new permissions, no network, never log notification text. No code copied from other
  apps.
- Every user-visible string is in all 7 locales: `''`, `-de`, `-es`, `-fr`, `-hi`, `-ja`,
  `-pt-rBR`. New strings go in `strings_panel.xml`, written by a generator in
  `scratchpad/tools/panel_strings.py`.
- Springs:
  - spatial default `spring(dampingRatio = 0.8f, stiffness = 380f)`;
  - spatial fast `spring(0.6f, 800f)`;
  - effects default `spring(1f, 1600f)`;
  - effects fast `spring(1f, 3800f)`.
- Haptics follow `Prefs.haptics(context)`.
- Commits:
  - use `git -c user.email=170645070+Parth-Parakhiya@users.noreply.github.com commit`;
  - no attribution lines;
  - never commit `signing/`;
  - no push.
- Build gate: `JAVA_HOME="/c/Program Files/Android/Android Studio1/jbr" ./gradlew -q
  testDebugUnitTest lintDebug assembleDebug`.

## Review Focus

1. A panel opened with no side (the floating button, a motion gesture) in strip style should
   open on the right edge, not crash or centre. Pinned by `PanelLayoutTest.noSideUsesTheRightEdge`.
2. A thumb at the very top or bottom of the screen should keep the strip inside the bars,
   even when its content is taller than the screen. Pinned by
   `PanelLayoutTest.stripStaysBetweenTheBars`.
3. A swipe that arms, wobbles back 20 dp (less than 32), and releases should still run.
   Pinned by `EdgePullTest.smallWobbleStaysArmed`.
4. An empty panel (no items, recents off) in strip style should show the empty note and
   the edit button, not a zero-height strip. Pinned by `PanelLayoutTest.emptyStripStillHasRoom`.
5. The panel style or columns setting changed while the panel is open should apply at the
   next open, and the panel should not crash. Covered because `open()` reads the settings
   each time. The emulator check toggles the style between two opens.

---

### Task 1: Edge swipes arm and disarm like Android's back gesture

**Files:**
- Create: `app/src/main/java/com/gestura/app/EdgePull.kt`
- Modify: `app/src/main/java/com/gestura/app/EdgeHandles.kt` (onTouchEvent MOVE/UP, onDraw
  accent while armed)
- Modify: `app/src/main/java/com/gestura/app/GesturaService.kt` (`onEdgeThreshold`, plus
  the new `onEdgeDisarmed`)
- Test: `app/src/test/java/com/gestura/app/EdgePullTest.kt`

**Interfaces:**
- Produces:
  - `class EdgePull(threshold: Float, hysteresis: Float)` with:
    - `fun move(inward: Float, dy: Float): Change`. `enum class Change { NONE, ARMED,
      DISARMED }` is nested in `EdgePull`.
    - `val armed: Boolean`
    - `fun reset()`
  - Arming needs `inward >= threshold && abs(dy) <= inward * 2.5f`.
  - Disarming happens when `inward <= peak - hysteresis` (`peak` is the furthest inward
    since it last armed). It also happens when the drift rule fails.
  - Re-arming needs `inward >= trough + hysteresis && inward >= threshold` (`trough` is
    the least inward since it disarmed).
- Produces: `EdgeHandles.Listener.onEdgeDisarmed()`.
- `EdgeHandles` passes `threshold = 40 dp` and `hysteresis = 32 dp`. On `ACTION_UP`, a
  swipe-in only runs if `pull.armed`. When armed, the move is classified with
  `EdgeGesture.classify(max(inward, minSwipe), dy, …)`. Slides along the edge and taps keep
  today's classification.

- [ ] **Step 1: Write the failing tests** in `EdgePullTest` (threshold 40, hysteresis 32):
  - `armsAtTheThreshold`:
    - `move(39f, 0f) == NONE`, not armed;
    - `move(40f, 0f) == ARMED`.
  - `pullingBack32FromThePeakDisarms`:
    - move 40, then 90 (stays armed);
    - `move(58f, 0f) == DISARMED`.
  - `smallWobbleStaysArmed`: 40 → 90 → `move(70f,0f) == NONE`, and still armed.
  - `reArmsAfter32Outward`:
    - 40 → 90 → 58 (disarmed) → 50 (trough 50) → `move(81f,0f) == NONE`;
    - then `move(82f,0f) == ARMED`.
  - `tooMuchDriftNeverArms`: `move(50f, 130f) == NONE`, since 130 > 2.5 × 50.
  - `driftAfterArmingDisarms`: 40 → `move(45f, 120f) == DISARMED`.
  - `resetClears`: after arming, `reset()`, then `armed == false`.
- [ ] **Step 2: Run** `./gradlew -q testDebugUnitTest --tests '*EdgePullTest*'`.
  Expected: compile FAIL (EdgePull missing).
- [ ] **Step 3: Implement `EdgePull`** with the rules above.
- [ ] **Step 4: Run the test.** Expected: PASS, 7/7.
- [ ] **Step 5: Wire it into `EdgeHandles`.**
  - Replace `crossed` with the pull.
  - On ARMED, call `listener.onEdgeThreshold()` and `performHapticFeedback(GESTURE_THRESHOLD_ACTIVATE)`
    on API 34+ if `Prefs.haptics`.
  - On DISARMED, call `listener.onEdgeDisarmed()` and the DEACTIVATE haptic on 34+.
  - The service's `onEdgeThreshold` buzzes the old tick only below API 34.
  - Hold timing stays tied to `armed`.
  - `onEdgeDrag` reports `pull = inward / minSwipe` as today, plus `armed`. Change the
    signature to `onEdgeDrag(side, y, pull, move, armed: Boolean)`.
  - Draw the handle in the accent colour while armed.
- [ ] **Step 6: Gate.** Expected: PASS.
- [ ] **Step 7: Emulator check**, added after "edge swipe in goes back":
  - Swipe in 120 dp, then back to 60 dp, then UP (`input motionevent`).
  - Assert the log has no `edge RIGHT SWIPE_IN` and the focus is unchanged.
  - Result name: "a swipe pulled back toward the edge runs nothing".
  - Run the edge block with `scratchpad/run.sh`. Expected: PASS, and the earlier edge
    checks still PASS.
- [ ] **Step 8: Commit** — "Edges: a swipe arms and disarms like Android's back gesture".

### Task 2: The swipe bubble takes the back arrow's shape

**Files:**
- Modify: `app/src/main/java/com/gestura/app/EdgeBubble.kt`
- Create: `app/src/main/java/com/gestura/app/BubbleShape.kt`
- Test: `app/src/test/java/com/gestura/app/BubbleShapeTest.kt`

**Interfaces:**
- Consumes: `onEdgeDrag(..., armed)` from Task 1.
- Produces:
  - `data class BubbleSize(val widthDp: Float, val heightDp: Float, val edgeRadiusDp: Float,
    val farRadiusDp: Float)`
  - `fun bubbleShape(travelDp: Float, armed: Boolean): BubbleSize?`
  - `travelDp` is how far the finger has come in. The function returns null under 16 dp.
  - Not armed: the width grows linearly from 0 at 16 dp to 52 at 56 dp (capped). Height is
    46, edge radius 16, far radius 20.
  - Armed: a circle, 48 × 48 with radius 24. Past 88 dp of travel, the width stretches
    linearly to 60 at 160 dp (capped), and the radii stay 24.

- [ ] **Step 1: Failing tests:**
  - `nothingBeforeSixteenDp`: `bubbleShape(15f, false) == null`.
  - `tabGrowsBeforeArming`:
    - `bubbleShape(36f,false)!!.widthDp == 26f`;
    - at 56 → 52;
    - at 80 → 52.
  - `armedIsACircle`: `bubbleShape(60f,true) == BubbleSize(48f,48f,24f,24f)`.
  - `armedStretches`:
    - `bubbleShape(124f,true)!!.widthDp == 54f`;
    - at 200 → 60.
- [ ] **Step 2: Run.** Expected: compile FAIL.
- [ ] **Step 3: Implement `bubbleShape`.**
- [ ] **Step 4: Run.** Expected: PASS, 4/4.
- [ ] **Step 5: Redraw the bubble** with a rounded rect that has different corner radii on
  the edge side and the far side (`Path` + `addRoundRect` with per-corner radii). Its size
  comes from `bubbleShape`, and each dimension is animated with its own spring:
  - width: `spring(0.65f, 450f)` before arming, `spring(0.75f, 850f)` once armed;
  - height and radii: `spring(0.8f, 380f)`;
  - fill: `spring(1f, 1600f)`;
  - icon scale pops on arming with `spring(0.29f, 1500f)`, from 0.6 to 1.

  Placement:
  - The bubble sits 14 dp from the edge once armed and hugs the edge before that.
  - The y position follows the finger directly (no spring), clamped to at least 64 dp from
    the top.
  - When fired, it scales to 0.85 and fades out over 120 ms.
- [ ] **Step 6: Gate**, then take emulator screenshots of the bubble at 30 dp, 60 dp and
  130 dp (a held `motionevent` MOVE) to confirm the three shapes. Expected: tab, circle,
  stretched circle.
- [ ] **Step 7: Commit** — "Edges: the swipe bubble grows like Android's back arrow".

### Task 3: Panel style setting and the strip's geometry

**Files:**
- Modify: `app/src/main/java/com/gestura/app/GesturePrefs.kt`. Add
  `enum class PanelStyle { CARD, STRIP }`, the key `PANEL_STYLE = "panel_style"`,
  `fun panelStyle(context): PanelStyle` (default CARD, unknown values read as CARD), and
  `PANEL_STRIP_COLUMNS = "panel_strip_columns"` (default 2, clamped to 1..2).
- Create: `app/src/main/java/com/gestura/app/PanelLayout.kt`
- Modify: `app/src/main/java/com/gestura/app/GesturesScreen.kt` (`PanelOptions`)
- Modify: `app/src/main/java/com/gestura/app/Illustrations.kt` (two small drawings:
  `PanelCardArt`, `PanelStripArt`)
- Create: `scratchpad/tools/panel_strings.py` → `app/src/main/res/values*/strings_panel.xml`
- Test: `app/src/test/java/com/gestura/app/PanelLayoutTest.kt`, plus `PrefsTest` additions

**Interfaces:**
- Produces, in `PanelLayout.kt`:
  - `const val STRIP_COLUMN_DP = 72`, `STRIP_PAD_DP = 16`, `STRIP_EDGE_GAP_DP = 8`,
    `STRIP_MAX_HEIGHT = 0.8f`.
  - `fun stripWidthDp(columns: Int): Int` returns `columns.coerceIn(1,2) * 72 + 16`.
  - `fun stripSide(side: Side?): Side` returns `side ?: Side.RIGHT`.
  - `fun stripTop(thumbY: Float?, height: Float, screenH: Float, top: Float, bottom: Float):
    Float`. It centres on `thumbY` (the middle of the screen if null) and clamps to
    `[top, screenH - bottom - height]`. When the content is taller than that range, it
    returns `top`.
  - `fun stripMaxHeight(screenH: Float, top: Float, bottom: Float): Float` returns
    `min(screenH * 0.8f, screenH - top - bottom)`.
  - `fun stripRecents(recents: List<String>, columns: Int): List<String>` returns
    `recents.take(columns * 2)`.
  - `const val STRIP_MIN_HEIGHT_DP = 120` (the empty strip still fits the note and the edit
    button).
- Strings (new; full wording in the generator):
  - `panel_style` "Style";
  - `panel_style_card` "Card";
  - `panel_style_strip` "Edge strip";
  - `panel_strip_columns` "Columns in the strip";
  - `panel_style_card_sub` "Opens over a dimmed screen";
  - `panel_style_strip_sub` "A slim column on the edge";
  - `panel_close` "Close".

- [ ] **Step 1: Failing tests** in `PanelLayoutTest`:
  - `stripWidthPerColumns`: widths for 1, 2, 3 and 0 are 88, 160, 160 and 88.
  - `noSideUsesTheRightEdge`: `stripSide(null) == Side.RIGHT`, `stripSide(Side.LEFT) == LEFT`.
  - `stripCentresOnTheThumb`: `stripTop(1000f, 400f, 2400f, 100f, 100f) == 800f`.
  - `stripStaysBetweenTheBars`:
    - `stripTop(50f, 400f, 2400f, 100f, 100f) == 100f`;
    - `stripTop(2390f, 400f, 2400f, 100f, 100f) == 1900f`;
    - `stripTop(1000f, 2600f, 2400f, 100f, 100f) == 100f`.
  - `emptyStripStillHasRoom`: `STRIP_MIN_HEIGHT_DP >= 120`, and `stripMaxHeight(2400f,100f,100f)`
    is 1920f.
  - `recentsCappedByColumns`: 12 recents with 2 columns gives 4; with 1 column, 2.

  In `PrefsTest`: `panelStyleDefaultsToCard` (and `"bogus"` reads as CARD), and
  `stripColumnsDefaultTwo`.
- [ ] **Step 2: Run.** Expected: compile FAIL.
- [ ] **Step 3: Implement** the prefs and `PanelLayout.kt`.
- [ ] **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Settings UI.** In `PanelOptions`, put a "Style" section first:
  - two selectable cards side by side, each with its drawing, title and sub line,
    `Role.RadioButton`;
  - when the style is STRIP, a 1–2 "Columns in the strip" slider;
  - the existing card columns and blur rows show only for CARD.

  Then generate the strings in 7 languages.
- [ ] **Step 6: Gate.** Expected: PASS, with no lint MissingTranslation.
- [ ] **Step 7: Commit** — "Panel: a style setting and the edge strip's geometry".

### Task 4: The edge strip panel

**Files:**
- Create: `app/src/main/java/com/gestura/app/PanelStrip.kt`. It holds the composable
  `PanelStrip(...)` and a pure `stripDismiss(offsetPx: Float, widthPx: Float, velocity:
  Float): Boolean`.
- Modify: `app/src/main/java/com/gestura/app/ShortcutsPanel.kt`:
  - `open()` branches on `GesturePrefs.panelStyle`;
  - the window stays full screen, but there is no scrim, no blur and no scrim click in
    strip style. A transparent full-screen `Box` closes the strip on tap;
  - the shared toggle-state polling moves into a reusable `rememberToggleStates(toggles)`.
- Test: `app/src/test/java/com/gestura/app/PanelStripTest.kt`

**Interfaces:**
- Consumes: Task 3's `stripWidthDp`, `stripSide`, `stripTop`, `stripMaxHeight`,
  `stripRecents`, `STRIP_*`.
- Produces:
  - `fun stripDismiss(offsetPx: Float, widthPx: Float, velocity: Float): Boolean`. It
    returns true when `offsetPx >= 0.3f * widthPx` or `velocity >= 1000f`, where offset and
    velocity are measured toward the edge.
  - The strip's root has `testTag("panel_strip")` and `semantics { testTagsAsResourceId = true }`,
    so uiautomator sees `resource-id="panel_strip"`.

- [ ] **Step 1: Failing tests:**
  - `dismissPastThirtyPercent`: `stripDismiss(48f, 160f, 0f)` is true; `stripDismiss(47f, 160f, 0f)`
    is false.
  - `flingDismisses`: `stripDismiss(5f, 160f, 1200f)` is true.
  - `flingAwayFromTheEdgeDoesNot`: `stripDismiss(5f, 160f, -1500f)` is false.
- [ ] **Step 2: Run.** Expected: compile FAIL.
- [ ] **Step 3: Implement `stripDismiss`**, then the `PanelStrip` composable as the spec
  describes:
  - 28 dp corners, `surfaceContainer`, `shadowElevation` 6 dp;
  - round 52 dp toggles (the same `onToggle`/`pick` paths as the card);
  - recents via `stripRecents`, then shortcuts, with `HorizontalDivider`s between sections;
  - an Edit button at the bottom;
  - labels per `PANEL_LABELS`;
  - vertical scroll inside `stripMaxHeight`.

  Motion: it slides in from `stripSide` with spatial default and alpha with effects
  default. Closing slides out with spatial fast. `ShortcutsPanel.close()`'s removal delay
  stays at 220 ms.

  Drag toward the edge: a `draggable` on the horizontal axis feeds an `Animatable` offset
  (eased by a decelerate curve), and on stop `stripDismiss` decides between closing and a
  spring back. TalkBack: each item is a button or switch with its label and state.
- [ ] **Step 4: Run.** Expected: PASS. Then the gate. Expected: PASS.
- [ ] **Step 5: Emulator checks**, a new block after the panel checks:
  - Set `panel_style` to STRIP and open the panel with swipe-and-hold. Then assert:
    - uiautomator finds `panel_strip`;
    - its width is ≤ `dp 200`;
    - its right edge is within `dp 12` of W;
    - its left edge is > W/2.
  - Tap a toggle in the strip (Do Not Disturb, from `cmd notification`) and check that DND
    flipped. Then turn DND back off.
  - Tap outside at (W/4, H/2) in Settings. Check that the strip is gone, the focus is
    unchanged, and no new click reached Settings (the focus window stays the same).
  - Set the style back to CARD and open again. Check that the card still opens
    (`fullscreen` = 1, and no `panel_strip`).
  - Run the block. Expected: all PASS.
- [ ] **Step 6: Screenshots** of the strip on the left and right, with 1 and 2 columns, in
  light and dark. Fix anything that looks off.
- [ ] **Step 7: Commit** — "Panel: an edge strip style, like a slim system panel".

### Task 5: The card polished, and long-press opens settings (both styles)

**Files:**
- Create: `app/src/main/java/com/gestura/app/PanelTiles.kt`. It holds the pure
  `longPressSettings(action: TapAction): String?` and the toggle haptic helper.
- Modify: `app/src/main/java/com/gestura/app/ShortcutsPanel.kt`:
  - card springs;
  - press squeeze, scale 0.96 (`collectIsPressedAsState`, effects spring);
  - `combinedClickable` with `onLongClick`;
  - toggle haptics.
- Modify: `app/src/main/java/com/gestura/app/PanelStrip.kt` (the same long-press and
  haptics).
- Test: `app/src/test/java/com/gestura/app/PanelTilesTest.kt`

**Interfaces:**
- Produces:
  - `fun longPressSettings(action: TapAction): String?`, which returns the
    `android.provider.Settings` action strings:
    - WIFI → `ACTION_WIFI_SETTINGS`
    - BLUETOOTH → `ACTION_BLUETOOTH_SETTINGS`
    - INTERNET → `ACTION_WIFI_SETTINGS`
    - LOCATION → `ACTION_LOCATION_SOURCE_SETTINGS`
    - DO_NOT_DISTURB → `"android.settings.ZEN_MODE_SETTINGS"`
    - RING_VIBRATE and SILENT → `ACTION_SOUND_SETTINGS`
    - AUTO_ROTATE and AUTO_BRIGHTNESS → `ACTION_DISPLAY_SETTINGS`
    - BATTERY_SAVER → `ACTION_BATTERY_SAVER_SETTINGS`
    - everything else → null
  - `fun toggleHaptic(on: Boolean, sdk: Int): Int`, which returns
    `HapticFeedbackConstants.TOGGLE_ON`/`TOGGLE_OFF` when `sdk >= 34`, otherwise
    `CLOCK_TICK`.
- A long-press with a non-null result closes the panel and starts that settings activity.
  A null result does the same as a tap.

- [ ] **Step 1: Failing tests:**
  - `wifiOpensWifiSettings`;
  - `dndOpensZenSettings` (`== "android.settings.ZEN_MODE_SETTINGS"`);
  - `flashlightHasNone` (null);
  - `everyStatefulToggleIsMapped`: every `TapAction` with `isToggle || opensControls`,
    except FLASHLIGHT, KEEP_AWAKE and MUTE_MEDIA, has a non-null mapping;
  - `toggleHapticByApi`: 34 → TOGGLE_ON/TOGGLE_OFF, 33 → CLOCK_TICK.
- [ ] **Step 2: Run.** Expected: compile FAIL.
- [ ] **Step 3: Implement**, then wire into the card and strip tiles. Card motion: grow
  with scale 0.85 → 1 on spatial default, alpha on effects default, and exit on spatial
  fast.
- [ ] **Step 4: Run, then gate.** Expected: PASS.
- [ ] **Step 5: Emulator check** "long-press Wi-Fi in the panel opens Wi-Fi settings":
  - Open the card, long-press the Wi-Fi tile at its uiautomator bounds (`input swipe x y x y
    700`).
  - Expect the focus to contain `WifiSettings` or `wifi`. Then go home.
- [ ] **Step 6: Commit** — "Panel: Quick Settings tiles — press, haptics, long-press for
  settings".

### Task 6: The volume card is on by default and the Volume action opens it

**Files:**
- Modify: `app/src/main/java/com/gestura/app/GesturePrefs.kt` (add `ISLAND_VOLUME` to
  `defaultOn`)
- Modify: `app/src/main/java/com/gestura/app/ActionRunner.kt` (`VOLUME_PANEL`)
- Modify: `app/src/main/java/com/gestura/app/island/VolumeCard.kt` (pure chooser)
- Modify: `app/src/main/java/com/gestura/app/island/IslandController.kt` (a public
  `openVolumeCard(): Boolean`)
- Test: `app/src/test/java/com/gestura/app/island/VolumeCardTest.kt` and `PrefsTest`

**Interfaces:**
- Produces:
  - `fun volumeActionOpensIslandCard(islandReady: Boolean): Boolean` returns `islandReady`.
    It's a named rule; the test documents the routing.
  - `IslandController.openVolumeCard(): Boolean` calls `showVolume()` and expands the card
    when `volumeReady()`. It returns whether it did.
  - `ActionRunner` VOLUME_PANEL tries `island?.openVolumeCard()` first, and falls back to
    `FLAG_SHOW_UI`.

- [ ] **Step 1: Failing tests:**
  - `islandVolumeOnByDefault`: `GesturePrefs.defaultOn(ISLAND_VOLUME)` is true.
  - `volumeActionUsesTheIslandWhenItCan`: true and false cases.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, then gate.** Expected: PASS.
- [ ] **Step 5: Emulator check** "the Volume action opens the island's volume card":
  - With the island on, set the triple-tap or an edge slot to VOLUME_PANEL via `pref` and
    run it with `debug_fire`, or an edge swipe.
  - Assert the touch frame height is > `dp 150` (the card). Then restore.
- [ ] **Step 6: Commit** — "Island: volume in the island is on by default; the Volume action
  opens its card".

### Task 7: Docs, full suite, review, phone

- [ ] Update `PLAY_STORE.md` (panel styles, long-press to settings) and `PRIVACY.md`, only
  if anything about data changed. Expected: nothing changed for privacy, and say so in the
  ledger.
- [ ] Gate, then the full suite `tools/emulator-test.sh 37.2`. Expected: all PASS.
- [ ] Final review (fresh reviewer, most capable model), the fix pass, the ledger, and an
  install on the phone if it's connected.
