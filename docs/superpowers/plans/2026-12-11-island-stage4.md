# Island stage 4 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Finish stage 3's deferred items. Then make the island's pill always fit, let a sideways swipe move between activities, and add interactive cards: flashlight, navigation, music, volume, clocks.

**Architecture:** Same shape as stages 1–3:
- Pure, unit-tested logic: layout math, the state arbiter, parsers and choosers.
- Thin Android adapters: IslandSources, IslandEvents, VolumeKeys and the new TorchActivity.
- Compose UI: `IslandUi.kt` and a new `IslandCards.kt`, with touch handled through `HitTargets`.

The debug receiver gets fakes for what the emulator lacks (flash, Maps).

**Tech Stack:** Kotlin, Jetpack Compose (Material 3 Expressive), AccessibilityService overlays, NotificationListenerService, CameraManager, AudioManager / MediaController.

**Spec:** `docs/superpowers/specs/2026-12-11-island-stage4-design.md`. The parent spec is `docs/superpowers/specs/2026-12-09-dynamic-island-design.md`.

## Global Constraints

- minSdk 31, compileSdk 37 / targetSdk 37. Guard every API ≥ 32 call with `Build.VERSION.SDK_INT`.
- No new dangerous permissions and no INTERNET. Never log notification text; debug logs carry keys and package names only.
- Commits by `170645070+Parth-Parakhiya@users.noreply.github.com`, with no Claude attribution lines. Never commit `signing/` or the XAPK. Push only when told.
- No code, resources or assets from Expressive Island/Cutout (GPL) or GMapsParser (LGPL). Learning from them is fine.
- Strings go into all 7 languages through `island_strings.py` + `island_strings_more.py` (scratchpad tools).
- Build gate: `JAVA_HOME="/c/Program Files/Android/Android Studio1/jbr" ./gradlew -q testDebugUnitTest lintDebug assembleDebug` exits 0.
- New features ride on existing switches, except the new "Flashlight" live-activity switch (on by default).

## Review Focus

1. A pill with very long text in both slots (a 200-character sender and message) must stay inside the screen, with the camera centred in its gap.
2. A sideways drag that starts on a slider or button (volume level, seek bar, flashlight slider) must never switch activities.
3. A swipe while an alert shows clears the alert and never switches activities underneath it.
4. On a phone without flash strength levels (max level 1), the flashlight card shows on/off only and never calls the strength API.
5. A Maps notification with an unexpected layout (missing views, a RemoteViews that throws on apply) degrades to the title and text, with no crash and no log of its text.

---

### Task 1: Widget and cache hygiene (A3, A7, A8)

**Files:** `IslandWidget.kt`, `IslandWidgetSetup.kt`, `PrintCache.kt`, `IslandSources.kt`, `IslandController.kt`, `GesturePrefs.kt`. Tests: `PrintCacheTest`, new `WidgetGoneTest`.

**Interfaces:**
- Produces `PrintCache.removeIf(pred: (K) -> Boolean)`.
- Produces `fun widgetGone(infoMissing: Boolean, providerInstalled: Boolean?): Boolean`. True only when the info is missing and the provider is known not to be installed.
- Produces `IslandWidget.listen(on: Boolean)`.
- Produces `IslandSources.packageChanged(pkg: String)`.
- New pref `ISLAND_WIDGET_PKG` (string, default "").

- [ ] Tests first: `removeIfDropsMatchingKeys`; `widgetGone`: (true, false) → true, (true, true) → false, (true, null) → false, (false, false) → false. Watch them fail.
- [ ] Implement:
  - The controller's `screenOff`/`screenOn` call `widget.listen(false/true)`.
  - The controller registers a package receiver (`ACTION_PACKAGE_REPLACED`, `ACTION_PACKAGE_CHANGED`, `ACTION_PACKAGE_REMOVED` with `dataScheme("package")`) while the island is on. It calls `sources.packageChanged(pkg)` and `syncWidget()`.
  - `IslandWidget.sync` deletes the id and clears both prefs when `widgetGone`.
  - `IslandWidgetSetup.save` stores the provider package.
- [ ] Run the build gate and commit: "Island: widget sleeps with the screen, forgets removed widgets, refreshes icons after app updates".

### Task 2: Fit offsets belong to the phone (A6)

**Files:** `IslandGeometry.kt` (or `IslandMath.kt`), `GesturePrefs.kt`, the fit settings UI's write path. Test: `FitForTest`.

**Interfaces:** Produces `fun fitFor(saved: Fit, savedDevice: String?, device: String): Fit`. It returns `saved` when `savedDevice == device`, or when `savedDevice` is null and the saved fit is all zero. Otherwise `Fit(0,0,0)`. Pref `ISLAND_FIT_DEVICE`.

Ruling: a null device with a non-zero fit means stage 1–3 settings written on this phone before the field existed. Keep it, because the first stage 4 run writes the device. If that's wrong, a restored phone that never touched Fit keeps the old nudges once.

- [ ] Write the tests (same device, other device, null with non-zero → kept). Implement, writing `ISLAND_FIT_DEVICE` whenever a fit pref is written, and backfilling it on first read. Run the gate and commit.

### Task 3: Volume follows what's playing (A1, A9)

**Files:** `VolumeKeys.kt`, `IslandController.kt`, `MediaTracker.kt`. Test: `VolumeTargetTest`.

**Interfaces:**
- Produces `enum VolumeKind { LOCAL, REMOTE }`.
- Produces `fun volumeKind(playbackType: Int?, volumeControl: Int?): VolumeKind`. REMOTE only for `PLAYBACK_TYPE_REMOTE` with control ≠ `VOLUME_CONTROL_FIXED`.
- Produces `MediaTracker.remoteVolume(): RemoteVolume?`, with `class RemoteVolume(val current: Int, val max: Int, val adjust: (Int) -> Unit, val set: (Int) -> Unit)`.
- Produces `IslandController.volumeStep(up: Boolean)`, which VolumeKeys calls instead of `adjustStreamVolume` directly.
- The ramp asks `islandReady()` each step. When false it calls `adjustStreamVolume(…, FLAG_SHOW_UI)`.
- String `island_volume_cast` ("Cast volume %1$d%%").

- [ ] Tests first for `volumeKind`. Implement. Run the gate and commit.

### Task 4: TalkBack in the widget, and the real reply path (A2, A5)

**Files:** `IslandOverlay.kt`, `IslandUi.kt` (WidgetCard), `IslandSources.kt`, `debug/DebugPrefsReceiver.kt`, `tools/gesture-checks.sh`.

**Interfaces:**
- `HitTargets.Forward` also receives hover events. TouchView's `onHoverEvent` forwards to the Forward target under the pointer, then returns true.
- `TouchView.describe` gives no content description while `widgetOpen`.
- Produces `IslandSources.debugPeek(notification: Notification, key: String)` (debug builds call it). It builds a peek from a Notification object through the normal `peek()` / `actions()` path.
- The debug hook `island_reply_peek` now builds a `Notification` whose Reply action carries a `RemoteInput("reply")` and a PendingIntent (FLAG_MUTABLE) to `DebugPrefsReceiver` with action `com.gestura.app.DEBUG_REPLY`. The receiver logs `debug reply received: <text length> chars` from `RemoteInput.getResultsFromIntent`. Length only, never the text.
- `island_reply` is turned on in the check.

- [ ] Change the emulator check to:
  - assert `debug reply received: 8 chars` for "see you" + "!";
  - add the keyboard send-key check (tap the IME action key position from the screenshot study, or `input keyevent KEYCODE_ENTER` if the field is single-line).
- [ ] Hover forwarding is checked by injecting hover events with `input mouse` onto the widget card. Ruling if the emulator can't inject them: covered by code review only.
- [ ] Run the gate and commit.

### Task 5: Corner camera on an emulator (A4)

**Files:** `tools/emulator-test.sh` (an optional second AVD), `tools/gesture-checks.sh`.

- [ ] Create AVD `tapnap_corner` (device `pixel_3a`, image android-37.2 google_apis_ps16k).
- [ ] Enable `com.android.internal.display.cutout.emulation.corner`.
- [ ] Add a `CORNER=1` mode to the checks that asserts:
  - the idle island draws nothing;
  - an alert's touch frame is centred on the screen (|centre − W/2| ≤ 2 px).
- [ ] Ruling if the overlay doesn't apply on this image: keep the unit tests and say so.
- [ ] Commit.

### Task 6: The pill always fits (B1)

**Files:** new `PillLayout.kt`, `IslandUi.kt`, `LiveParser.kt` (`NotifSnapshot.shortText`), `IslandListener.kt`, `IslandSources.kt`. Tests: `PillLayoutTest`, `LiveParserTest`.

**Interfaces:**
```kotlin
data class PillSides(val left: Int, val side: Int, val width: Int)
fun pillSides(leadWant: Int, trailWant: Int, gap: Int, slot: Int, centerX: Int, screenW: Int, maxWidth: Int, edge: Int): PillSides
```
- `side = clamp(max(leadWant, trailWant), slot, budget)`, where `budget = min((maxWidth − gap)/2, centerX − gap/2 − edge, screenW − centerX − gap/2 − edge)`, floored at slot. Also `left = centerX − gap/2 − side` and `width = 2·side + gap`.
- `NotifSnapshot` gains `shortText: String?` (API 36+ `getShortCriticalText()`).
- `IslandContent` gains `short: String?`. When it is set, a live activity's compact trailing shows `short`.

Tests:
- `longTextStaysOnScreen`: lead = trail = 5000 → left ≥ edge, left + width ≤ screenW − edge, and the camera is centred: `left + side + gap/2 == centerX`.
- `smallContentUsesSlot`.
- `balancedTakesLarger`.
- `offCentreCameraUsesNearerEdge`.
- `parseLive` keeps `shortText`.

- [ ] Write the tests, implement, and change `IslandUi` to use `pillSides`, passing the text width budget to the Text composables (`widthIn(max=…)`, ellipsis).
- [ ] Add an emulator check: a peek with a 200-character title and text has a touch frame inside [0, W] and is symmetric about the camera within 2 px.
- [ ] Commit.

### Task 7: Swipe between activities (B2)

**Files:** `IslandState.kt`, `IslandGesture.kt`, `IslandController.kt`, `IslandOverlay.kt`, `IslandUi.kt`, `IslandModel.kt` (`LiveDetail.Media.skip`). Tests: `IslandStateTest`, `IslandGestureTest`.

**Interfaces:**
- `IslandState.cycle(step: Int)`: with ranked activities r (size n ≥ 2), pin `r[(indexOf(main) + step).mod(n)]`. No-op for n < 2. `View` gains `count: Int` and `index: Int`.
- `IslandMove` gains NEXT, PREVIOUS, SKIP_NEXT and SKIP_PREVIOUS. Swipes:
  - alert showing → CLEAR;
  - count ≥ 2 → SWIPE_LEFT = NEXT, SWIPE_RIGHT = PREVIOUS;
  - single main with Media → SKIP_NEXT or SKIP_PREVIOUS;
  - else NONE.
- `IslandInput.dragX: Float` is the live horizontal drag, set by TouchView when there's no target and |dx| > |dy| after the slop. It returns to 0 on up or cancel. `IslandInput.switchDir: Int` (−1/0/1) is the last switch's direction, so the content slides the right way.
- TalkBack actions "Next activity" and "Previous activity" (strings `island_next`, `island_previous`).

Tests:
- `cycleWrapsBothWays`;
- `cycleNoopWithOne`;
- `newHigherPriorityBeatsCycledPin`;
- the swipe table above.

- [ ] Write the tests and implement. Add an emulator check: debug timer + debug media → swipe left on the pill → logcat `island SWIPE_LEFT -> NEXT` and the pill's leading content changes, seen through the controller's debug log line `island main <key>`.
- [ ] Commit.

### Task 8: Flashlight activity (B3)

**Files:** new `TorchActivity.kt`, `IslandEvents.kt`, `IslandModel.kt` (`LiveDetail.Torch(level: Float?, set: ((Float) -> Unit)?, off: () -> Unit)`, `IslandPriority.TORCH`), `IslandCards.kt`/`IslandUi.kt`, `GesturePrefs.kt` (`ISLAND_LIVE_TORCH` on), settings screen, debug receiver. Test: `TorchMathTest`.

**Interfaces:**
- `interface TorchControl { val maxLevel: Int; fun level(): Int?; fun setLevel(level: Int); fun off() }`.
- `fun torchLevel(fraction: Float, max: Int): Int` returns a value in 1..max.
- `fun torchFraction(level: Int, max: Int): Float`.
- Debug hook `--ez island_torch true|false` (fake control, max 5).
- Strings `island_live_torch`, `island_live_torch_sub`, `island_torch_turn_off`, `island_torch_level` ("%1$d%%").

Tests: `torchLevel(0f,5)=1`, `torchLevel(1f,5)=5`, `torchLevel(0.5f,5)=3`, and the reverse mapping.

- [ ] Implement. With the activity on, `IslandEvents` stops posting the "Flashlight on" alert.
- [ ] Add an emulator check: `island_torch true` → pill shows → tap → card → drag the slider → log `debug torch level 5` → tap off → pill gone.
- [ ] Commit.

### Task 9: Navigation card (B4)

**Files:** new `NavParser.kt`, new `NavViews.kt` (RemoteViews reader), `IslandSources.kt`, `IslandModel.kt` (`LiveDetail.Navigation(image, distance, instruction, arrive, left)`), cards, debug receiver. Test: `NavParserTest`.

**Interfaces:**
- `data class NavInfo(val distance: String?, val instruction: String?, val arrive: String?, val left: String?)`.
- `fun navInfo(title: String?, text: String?, subText: String?, shortText: String?): NavInfo`.
- `NavViews.read(context, notification, pkg): NavTexts?`, returning texts by entry name. Applies the content view in a detached FrameLayout. Wrapped in runCatching. Rate-limited to once a second per key, and cached.
- Debug hook `--es island_nav "250 m|Turn left onto Main St|Arrive 10:42 · 12 min"` posts an ongoing navigation-category notification from Gestura (title, text, subText, large icon arrow).

Tests: the strings listed in the spec (metric, imperial, times, separators, missing parts).

- [ ] Implement. Add an emulator check: nav compact shows → tap → card height > the compact one.
- [ ] Commit.

### Task 10: Music card: volume, custom buttons, output (B5)

**Files:** `MediaTracker.kt`, `IslandModel.kt` (`IslandAction.image: ImageBitmap?`; `LiveDetail.Media.volume: VolumeLevel?`; `LiveDetail.Media.output: String?`), `IslandCards.kt`, `CardMath.kt` (media body height). Test: `CardMathTest` (heights).

**Interfaces:** `class VolumeLevel(val fraction: Float, val remote: Boolean, val set: (Float) -> Unit)`. `MAX_CARD_BODY_DP` becomes 232.

- [ ] Implement. Add an emulator check: debug media → card → drag the volume row → `media volume` changes (`cmd media_session volume --stream 3 --get` or dumpsys audio).
- [ ] Commit.

### Task 11: Volume card (B6)

**Files:** `IslandController.kt` (the volume alert becomes expandable; `volumeReady` true while the volume card is open), `IslandCards.kt` (VolumeCard), `IslandModel.kt` (`LiveDetail.Volume` gains `streams: List<StreamLevel>`, `ringer: Ringer?`). Test: `VolumeRouteTest` additions (ready while the volume card is open).

- [ ] Implement. Add an emulator check: a volume key press → tap the pill → card with 3 sliders → drag ring → `dumpsys audio` ring index changes.
- [ ] Commit.

### Task 12: Clock and call cards, press feel (B7)

**Files:** `IslandCards.kt`, `IslandUi.kt`, `IslandOverlay.kt` (`IslandInput.held: Boolean`).

- [ ] Implement. Check the visuals with emulator screenshots: timer card, call card (debug), and the press squeeze.
- [ ] Commit.

### Task 13: Strings, docs, suite, phone

- [ ] Generate the 7-language strings, then update PRIVACY.md / PLAY_STORE.md (flashlight, navigation reading).
- [ ] Run the full suite: `ANDROID_HOME=… tools/emulator-test.sh 37.2`, plus the corner AVD.
- [ ] Run the final whole-branch review with a fresh reviewer agent (the owner allowed side agents).
- [ ] Fix what it finds, then install on the phone when it's connected.
