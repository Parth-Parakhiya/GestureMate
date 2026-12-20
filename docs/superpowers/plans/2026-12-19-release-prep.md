# Play Release Preparation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Gestura ready for a Play closed test: awake mode capped (pocket release + 90-minute daily budget), an opt-in recorder for testers, a proven release build, and store listings/screenshots in 7 languages.

**Architecture:** Pure, JVM-testable decisions (`AwakeBudget.kt`, `pocketRelease`, `RecordingSession.kt`) wired into the existing `MotionHub`; a new Compose page for recording; shell/Python tools for the release smoke test, listings and screenshots.

**Tech Stack:** Kotlin, Jetpack Compose, Android SDK 31–37, JUnit 4 (no Robolectric), bash + adb, Python 3 + Pillow.

**Spec:** `docs/superpowers/specs/2026-12-19-release-prep-design.md`

## Global Constraints

- Repo `c:\Users\parth\Documents\Projects\TapNap`, branch `release-prep`. Gate: `JAVA_HOME="/c/Program Files/Android/Android Studio1/jbr" ./gradlew -q testDebugUnitTest lintDebug assembleDebug` must exit 0.
- Commit with `git -c user.email=170645070+Parth-Parakhiya@users.noreply.github.com commit`. **No Co-Authored-By or any Claude attribution in commits.** Never commit `signing/`, `*.xapk`, keystores.
- No INTERNET permission. Never log notification text. No GPL/LGPL code.
- minSdk 31, targetSdk 37. Every new user-visible string in 7 locales: `values`, `values-de`, `values-es`, `values-fr`, `values-hi`, `values-ja`, `values-pt-rBR`.
- Device-only prefs (not backed up) go through `Prefs.isDeviceKey` (`DEVICE_KEYS` in `Prefs.kt`).
- Tests are plain JUnit 4 on pure functions; Android classes stay thin.
- Emulator checks live in `tools/checks/*.sh`, are sourced from `tools/gesture-checks.sh`, and put back any system setting they change. Don't edit `tools/gesture-checks.sh` while a suite runs.
- Budget: 90 minutes (5,400,000 ms) of `gestura:screen-off` hold per local calendar day. Pocket: covered for 10,000 ms continuously. Persist every 5 minutes (300,000 ms) while held.
- Recorder: email parthparakhiya.dev@gmail.com, subject "Gestura gesture recording", files under `files/recordings/`, name `gestura-<yyyyMMdd-HHmm>.csv`, MIME `text/csv`.
- Play listing limits: title 30, short description 80, full description 4000 characters.

## Review Focus

1. Budget runs out while the lock is held mid-walk: the lock must be released at that moment, not at the next screen event.
2. Midnight passes while awake mode is paused: the next screen-off after midnight must hold the lock again (day key compares local dates, not elapsed time; timezone change counts as a new day only if the local date changed).
3. Proximity covered at the moment the screen goes off (phone already in pocket): no lock taken at all, until uncovered.
4. Recording page closed mid-segment, app killed, or service off: recording stops, file is still valid CSV, no action ever runs while recording.
5. Share sheet with no email app installed: the user sees a message, nothing crashes.

---

### Task 1: AwakeBudget and pocket decisions (pure)

**Files:** Create `app/src/main/java/com/gestura/app/AwakeBudget.kt`; modify `MotionHub.kt` (pure `awakeDecision` area only); tests `app/src/test/java/com/gestura/app/AwakeBudgetTest.kt`, extend the existing awake-decision test file.

**Interfaces — produces:**
- `data class AwakeBudget(val day: String, val usedMs: Long)` with `fun on(today: String): AwakeBudget` (fresh when `day != today`), `fun plus(ms: Long): AwakeBudget`, `val exhausted: Boolean` (`usedMs >= LIMIT_MS`), `val remainingMs: Long` (never negative), `companion const val LIMIT_MS = 5_400_000L`.
- `fun dayKey(date: java.time.LocalDate): String` → ISO `yyyy-MM-dd`.
- `awakeDecision(...)` gains `budgetExhausted: Boolean` and `pocketed: Boolean`; when either is true `holdLock = false` and `watchStill = false`. Add `val watchPocket: Boolean` to `AwakeDecision`: true when awake mode is wanted (screen off, a gesture in AWAKE) and not exhausted — regardless of pocketed — so the proximity listener stays on to notice the phone coming out.
- `class PocketTimer(val coverMs: Long = 10_000L)` with `fun onProximity(tMs: Long, near: Boolean): Boolean` returning "pocketed" (near continuously ≥ coverMs; far → false immediately) and `fun reset()`.

- [ ] Step 1: Write failing tests: fresh day resets `usedMs`; `plus` accumulates; exhausted at exactly 5,400,000; `remainingMs` floors at 0; `dayKey(LocalDate.of(2026,12,19)) == "2026-12-19"`; `awakeDecision` with `budgetExhausted=true` → no lock, `watchPocket=false`; with `pocketed=true` → no lock, `watchPocket=true`; `PocketTimer`: near at 0 and 9,999 → false, at 10,000 → true; far at any time → false and restarts the clock; near→far→near restarts.
- [ ] Step 2: Run `./gradlew -q testDebugUnitTest` — expect compile failure / FAIL.
- [ ] Step 3: Implement.
- [ ] Step 4: Run gate — PASS.
- [ ] Step 5: Commit "Awake mode: daily budget and pocket decisions".

### Task 2: Wire budget and pocket release into MotionHub, show the pause

**Files:** modify `MotionHub.kt`, `Prefs.kt` (device keys `awake_budget_day`, `awake_budget_ms`), the Chop/Twist gesture page where "Screen off too" is shown (find it via `CHOP_SCREEN_OFF` in the UI files), `strings.xml` ×7, `app/src/debug/.../DebugPrefsReceiver` (hook `debug_awake_budget_ms` to set used ms for today), `tools/checks/s9-awake.sh` + its line in `tools/gesture-checks.sh`.

**Interfaces — consumes:** Task 1. **Produces:** `Prefs.awakeBudget(context): AwakeBudget`, `Prefs.setAwakeBudget(context, AwakeBudget)`.

- [ ] Step 1: Accounting — record `heldSince` (elapsedRealtime) on acquire; on release and on a 300,000 ms repeating main-thread tick while held, add the elapsed span to today's budget and persist. When the add makes it exhausted, call `update()` so the lock goes now (Review Focus 1).
- [ ] Step 2: Pocket — when `watchPocket` and a wake-up proximity sensor exists, register it (`getDefaultSensor(TYPE_PROXIMITY, true)`); feed `PocketTimer`; pass `pocketed` into `awakeDecision`. When pocketed, unregister the normal sensors (keep the wake-up proximity); a far reading re-runs `update()`. When the screen turns off already covered, take no lock until uncovered (Review Focus 3). Don't disturb the existing screen-on proximity uses (wave, put-away pocket).
- [ ] Step 3: Page note — while `Prefs.awakeBudget(context).on(today).exhausted` and the gesture uses awake mode, show under "Screen off too": "Paused until tomorrow: screen-off detection kept the phone awake for 90 minutes today, the daily limit that saves battery." (7 locales).
- [ ] Step 4: Debug hook + `s9-awake.sh`: on the emulator, set used ms to 5,400,000 → screen off → assert (from the debug log line `awake lock`) that no awake lock is taken; set to 0 → screen off → lock taken; restore prefs and screen. Log lines are debug-only (`BuildConfig.DEBUG`).
- [ ] Step 5: Gate PASS; commit "Awake mode: release in a pocket, 90 minutes a day".

### Task 3: Recording session (pure) and the recorder in MotionHub

**Files:** create `app/src/main/java/com/gestura/app/RecordingSession.kt`; modify `MotionHub.kt` (recording path), `Feature.kt` (`GestureLab` gets `recording: StateFlow<String?>` = current segment name or null, with `startRecording(segment)`, `stopRecording()`); tests `RecordingSessionTest.kt`.

**Interfaces — produces:**
- `enum class Segment(val seconds: Int) { CHOP(30), TWIST(30), BACK_TAP(30), SHAKE(30), NORMAL(60) }`.
- `fun recordingFileName(at: java.time.LocalDateTime): String` → `gestura-20261219-1530.csv`.
- `fun recordingHeader(make: String, model: String, android: String, sdk: Int, version: String, wakeAccel: Boolean, wakeGyro: Boolean): String` — `#`-prefixed lines, ending with the column line `segment,type,t_ns,x,y,z`.
- `fun recordingRow(segment: Segment, type: Int, tNs: Long, x: Float, y: Float, z: Float): String` (Locale.ROOT numbers).
- MotionHub: when `GestureLab.recording.value != null`, register accelerometer and gyroscope at `SENSOR_DELAY_FASTEST` plus the normal detectors' needs, write rows to the open file, and route detections to `GestureLab.report(feature, hit=true, ...)` **instead of** `listener(g)` (no action runs — Anti-goal). The debug `debug_record_sensors` path keeps working.

- [ ] Step 1: Failing tests for file name, header (contains model and the column line), row formatting with `Locale.ROOT` under a German default locale, `Segment` durations.
- [ ] Step 2: FAIL. Step 3: implement. Step 4: gate PASS. Step 5: commit "Recorder: labelled sensor recordings for testers".

### Task 4: "Record your gestures" page, hidden entry, sharing

**Files:** create `app/src/main/java/com/gestura/app/RecordingPage.kt`; modify `Nav.kt`/`PagesHost.kt` (new page), the Settings row "Report a problem" (`more_feedback`) to add a long press, `AndroidManifest.xml` (`androidx.core.content.FileProvider` with `res/xml/recording_paths.xml` for `files/recordings/`; add the `androidx.core:core-ktx` dependency only if FileProvider isn't already on the classpath), `strings.xml` ×7, `PRIVACY.md`.

- [ ] Step 1: Page: intro (what's recorded, that nothing is sent unless they send it), the 5 segments as a list each with Start/Skip, a countdown and a live "noticed: <gesture>" line from `GestureLab.events` while recording; after the last segment, "Send recording" and "Delete". Leaving the page stops recording (Review Focus 4).
- [ ] Step 2: Send: `ACTION_SEND`, type `text/csv`, `EXTRA_EMAIL`, `EXTRA_SUBJECT`, `EXTRA_STREAM` with `FLAG_GRANT_READ_URI_PERMISSION`, wrapped in `Intent.createChooser`; `ActivityNotFoundException` → a snackbar/toast "No app can send this file" (Review Focus 5).
- [ ] Step 3: Long press on "Report a problem" opens the page; a plain tap still opens the email report.
- [ ] Step 4: PRIVACY.md paragraph per spec §2.
- [ ] Step 5: Emulator check in `tools/checks/s9-record.sh`: open the page via long press (uiautomator), start the CHOP segment, wait 3 s, stop by leaving, assert the file exists under `files/recordings/` with the header and >100 rows (run-as), and that no action ran (flashlight off). Register in `gesture-checks.sh`.
- [ ] Step 6: Gate PASS; commit "Record your gestures: a page for testers, reached by holding Report a problem".

### Task 5: Release smoke test

**Files:** create `tools/release-smoke.sh`.

- [ ] Step 1: Script: build `assembleRelease` if the APK is older than sources (or take a path), boot/attach the emulator given as `$1` serial, uninstall debug, install release, enable the service, dismiss keyguard, open MainActivity, walk Home → each gesture page → Settings → Status → Search via uiautomator text taps, double-tap on the home screen and check the screen turned off (`dumpsys power` `mWakefulness=Asleep`/`Dozing`), then grep logcat for `FATAL EXCEPTION.*com.gestura.app` and `ClassNotFoundException|NoSuchMethodError|NoSuchFieldError` in the app's pid. Print PASS/FAIL per step; reinstall the debug build at the end if one was installed.
- [ ] Step 2: Run it against the release APK; fix anything R8 broke with keep rules in `proguard-rules.pro` (each with a comment saying why).
- [ ] Step 3: Commit "Release smoke test".

### Task 6: Store listings in 7 languages

**Files:** create `store/listings/{en-US,de-DE,es-ES,fr-FR,hi-IN,ja-JP,pt-BR}/{title,short_description,full_description}.txt`, `tools/check_listings.py`; modify `PLAY_STORE.md` (point to them).

- [ ] Step 1: `en-US` = the current English texts in PLAY_STORE.md, verbatim. Title stays "Double Tap Screen Off & Lock" in English; translated titles are natural search phrases in each language, ≤30 characters.
- [ ] Step 2: Translate short and full descriptions using the app's own translated feature names (read `values-xx/strings.xml`). Trim where a language runs past 4000.
- [ ] Step 3: `check_listings.py` prints each file's character count (Python `len` on the text, stripped) and exits 1 if any exceeds its limit or a file is missing.
- [ ] Step 4: Commit "Store listings in 7 languages".

### Task 7: Screenshots in 7 languages

**Files:** create `tools/capture_screenshots.sh`; modify `tools/store_screenshots.py` (8 shots, captions per locale from a table, output `store/screenshots/<locale>/`).

- [ ] Step 1: Capture script: per locale, `cmd locale set-app-locales com.gestura.app --locales <tag>`, light theme, demo status bar (`settings put global sysui_demo_allowed 1` + demo mode broadcasts, restored after), set up each scene with debug prefs, screencap the 8 raw shots.
- [ ] Step 2: Captions translated per locale; framing as today.
- [ ] Step 3: Run for all 7 locales; eyeball one per locale.
- [ ] Step 4: Commit "Store screenshots in 7 languages".

### Task 8: Docs

**Files:** `PLAY_STORE.md`, `README.md`, `docs/battery.md`.

- [ ] Step 1: PLAY_STORE.md: closed-test steps (create the closed track, add testers by email list, share the opt-in link), a ready-to-send tester invitation (join link placeholder, what to try for 14 days, how to hold "Report a problem" and send a recording, how to report problems), and a pre-upload checklist (raise versionCode, `tools/release-smoke.sh`, `check_listings.py`).
- [ ] Step 2: README: one line on the daily limit and pocket release. battery.md: note that awake mode is capped at 90 min/day.
- [ ] Step 3: Commit "Release docs: closed test, tester invitation, checklist".
