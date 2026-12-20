# Play release preparation — design

Date: 2026-12-19. Branch: `release-prep`. Owner decisions from the conversation are marked **(owner)**; everything else is my call and marked **(call)**.

## Why

Gestura is feature-complete (Stages 5–8). The next step is Google Play. Three facts shape it:

1. The owner's developer account is personal and newer than 13 Nov 2023 **(owner)**, so production access needs a closed test: ≥12 testers opted in for 14 days in a row. That closed test is also the first time other people and phones use the motion gestures, which were tuned on one person.
2. Since 1 Mar 2026 Play may demote an app, or show a battery warning on its listing, when >5% of user days hold >2 h of non-exempt partial wake locks. Awake mode (screen-off chop/twist on phones without wake-up motion sensors, such as the owner's Pixel 11 Pro XL) holds `gestura:screen-off` while the phone moves and only lets go after 15 minutes of stillness, so a commute or a walk can exceed 2 h.
3. The release build (R8 with optimisation, resource shrinking) has never been tested.

## Goals

- Awake mode stays well under 2 h of wake lock a day on any usage pattern.
- Closed testers can send motion recordings, labelled by gesture, without Gestura gaining internet access.
- The shipped release build is proven to work.
- Store listing and screenshots are ready in all 7 app languages.

## Non-goals

- New icon: ship the current one **(owner)**.
- Tuning the detectors: that happens after recordings arrive.
- Uploading anything to Play Console, or accepting any terms: the owner does that.

## Anti-goals

- Gestura must not gain the INTERNET permission or send anything on its own.
- No change in behaviour for phones with wake-up sensors (they never use awake mode).
- Recording must never run an action (no flashlight going on mid-recording).

## 1. Awake mode: pocket release + daily budget (owner chose both)

**Pocket release.** While the awake lock is held with the screen off, and the phone has a *wake-up* proximity sensor (`getDefaultSensor(TYPE_PROXIMITY, true)`), Gestura listens to it. Covered continuously for 10 s **(call)** → let go of the lock and stop the normal sensors, keeping only the wake-up proximity sensor registered. Uncovered → take the lock again and restart the sensors. Without a wake-up proximity sensor there is no pocket release (budget only). Pocket time doesn't count against the budget.

**Daily budget.** Time the `gestura:screen-off` lock is held counts against **90 minutes per local calendar day** **(owner: 90 min; call: calendar day, resetting at local midnight)**. Accounting is stored in the device-only prefs file (not backed up), persisted when the lock is released and every 5 minutes while it's held **(call)**. When the budget is used up the lock is let go and awake mode counts as OFF for the rest of the day (a phone with wake-up sensors is unaffected). The next `update()` after midnight starts a fresh day; no alarm is set **(call)**.

The user sees it in two places **(call)**:
- On the Chop and Twist pages, under "Screen off too", while the budget is spent: "Paused until tomorrow: screen-off detection kept the phone awake for 90 minutes today, the daily limit that saves battery."
- The Status page's recent-gestures area isn't the place; no extra Status check (it isn't something the user can fix).

The 15-minute stillness release stays as it is.

Pure logic goes in a new `AwakeBudget.kt` (day key, used ms, `remaining`, `exhausted`) and `pocketRelease(...)` decisions next to `awakeDecision` so both are JVM-testable.

## 2. Tester recordings (owner: opt-in, hidden)

**Entry:** a long press on the "Report a problem" row (More section, at the bottom of the main Home page; the app has no Settings page) opens a new page, "Record your gestures" **(call)**. Testers are told about it in the tester instructions; everyone else never sees it.

**Guided session (call):** the page walks through segments, each with an instruction and a countdown; the user taps Start for each:
1. Chop twice, 5 times, with a pause between (30 s)
2. Twist, 5 times (30 s)
3. Tap the back of the phone twice, 5 times (30 s)
4. Shake, 5 times (30 s)
5. Normal handling: pick the phone up, walk, put it in a pocket and take it out (60 s)

Segments can be skipped. Every sensor row carries the segment name, so the traces arrive labelled.

**Recording:** accelerometer and gyroscope at the fastest rate, written to `files/recordings/gestura-<yyyyMMdd-HHmm>.csv` in the existing `sensors.csv` row format plus a header (phone make/model, Android version, Gestura version, whether wake-up accelerometer/gyroscope exist) and the segment label. While recording, no motion gesture runs an action; the page shows a live "noticed: chop" line when a detector fires, so the tester can see what Gestura made of it. Rows are written only while a segment runs; between segments the recording stays open (no actions) as an unwritten pause. The screen stays on while the session is open, and each segment holds a timed `gestura:recording` partial wake lock (its seconds + 5 s), so a segment still records to its end if the tester turns the screen off. Recording stops when the page is left (back, or Home/another app with the screen on), the last segment ends, or a segment ends while the page is out of sight. Rows reach the file whole, one write per second. One file at a time; older recordings are deleted when a new one starts.

**Sending:** "Send recording" opens the share sheet (`ACTION_SEND`, `text/csv` through a `FileProvider`) addressed to parthparakhiya.dev@gmail.com with subject "Gestura gesture recording". "Delete" removes it. Nothing leaves the phone unless the tester sends it.

The debug-only `debug_record_sensors` pref keeps working for the emulator checks.

**Privacy:** PRIVACY.md gets a paragraph: what's recorded (motion sensor values and the phone model, only while the page records), where it's kept, deleted on the next recording or with Delete, sent only by the user. PLAY_STORE.md data safety stays "no data collected" (user-initiated sharing to an email app isn't collection by the developer through the app), with a note.

## 3. Release build verification

- `-Pminify` switch on the debug build (done) runs the emulator suite with R8 shrinking.
- A smoke test on the real release APK (signed, optimised): install on the Android 17 emulator, enable the service, open every top-level page and each gesture page, run double-tap-to-lock, the shortcuts panel and an edge swipe, and check logcat for crashes. Scripted as `tools/release-smoke.sh` **(call)** so it can be rerun before every upload.

## 4. Store listing and screenshots

- Translated listings in `store/listings/<locale>/{title,short_description,full_description}.txt` for de, es, fr, hi, ja, pt-BR plus en-US (Play's locale codes: `de-DE`, `es-ES`, `fr-FR`, `hi-IN`, `ja-JP`, `pt-BR`, `en-US`). Limits: title 30, short 80, full 4000 characters, checked by a unit-free script `tools/check_listings.py`. Translations follow the app's own strings for feature names. Hindi and Japanese flagged for a native check.
- Screenshots: 8 shots per language **(call)** — double tap, home, motion gestures, island stack, shortcuts panel, floating button menu, edge handles, privacy — captured on the emulator by `tools/capture_screenshots.sh <locale>` using the per-app locale and debug prefs, then framed by `tools/store_screenshots.py` with captions per language.

## 5. Docs

- PLAY_STORE.md: closed-test steps and a ready-to-send tester invitation (how to join, what to try, how to send a recording); the wake-lock vitals note (done); declaration updated (done).
- PRIVACY.md: recording paragraph; awake-mode paragraph mentions the daily limit and pocket release.
- README.md: one line on the daily limit.

## Left to the builder

Exact layouts of the recording page, string wording beyond the copy above, and how MotionHub shares its "recording" state with the page (a `StateFlow` next to `GestureLab.testing` is the suggestion).
