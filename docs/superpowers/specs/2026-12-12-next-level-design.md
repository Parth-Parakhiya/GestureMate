# Gestura "next level": roadmap and Stage 5 design

Date: 2026-12-12. Branch: `gestures`. Owner's words: "take the whole app to the next level … make it feel part of the phone's OS and UI", "take creative liberty", "make it the best without any mistakes".

Inputs:
- The owner's six requests of 2026-12-12 and their answers.
- Three research reports: competitor apps; Pixel / Material 3 Expressive settings, HUD and onboarding; island compact presentation and status-bar duplication.
- A read-only audit of the whole app, which found 11 bugs/risks and 10 upgrades.

## Decisions already made by the owner

- **Edge strip:** it keeps its full-screen outside layer "for now". A tap outside closes it and goes no further.
- **Island and the status bar:** the island stops repeating what the status bar shows. **No black band** over the status bar, ever. Auto-hiding the status bar is impossible for a non-root app on Android 11+, so it is not offered.
- **Volume keys:** **double press replaces hold.**
  - Holding a key is Android's fast volume again.
  - A single press stays instant.
  - A quick second press undoes that step and runs the action.
- **Volume in the island:** stays as it is. Its existing switch (Island → Alerts → "Volume in the island") is the way back to Android's panel.
- **The rest of the app:** settings screens, gesture feedback, floating button, action HUD, and other improvements from research, all in scope.

## Roadmap (four stages, each shippable on its own)

| Stage | Theme | Contents |
|---|---|---|
| **5** (this design) | Owner's requests + safety | compact island pill, no repeats, volume double press, lock-screen safety and the other audit bugs |
| 6 | Feels like Pixel | settings redesign (M3 Expressive), island hero page with grouped alerts, settings search, live gesture previews, predictive back, one-tap enable, trust-first onboarding, large-font and TalkBack fixes, Exclusions polish, backup exclusions |
| 7 | Feedback and reliability | action HUD with a system haptic language, pre-built overlay windows, icon loading off the main thread, health check with a "Fix" button, Quick Settings tile with state and pause, gates against accidental triggers, a live test area |
| 8 (done, see `2026-12-16-stage8-design.md`) | Floating button and more | floating button redesign (idle fade, menu, auto-hide), ~~shade pull that follows the finger~~ (not possible: Android cancels an injected gesture as soon as a real finger touches the screen), "Previous app" and "App shortcut" actions, standby battery measurement for flip (tool and method; the numbers need a phone run); added by the owner: several widgets and a card stack in the island, edge handles moved by touch and hold, chop that works with the screen off |

Stages 6-8 get their own short design before they start. This document designs Stage 5.

## Stage 5 design

### A. Compact notification pill (island)

Today a notification puts long text on both sides of the camera, and the pill reaches nearly edge to edge.

- **Leading side:** the app icon (20 dp), against the camera.
- **Trailing side:** one short label. In priority order:
  1. the notification's `shortCriticalText` or a countdown, if it has one;
  2. the sender's name for messaging-style notifications, but never when the notification is private or the phone is locked;
  3. otherwise the app's name.
  - For system carriers (`android`, `com.android.systemui`, `com.google.android.gms`), the app name says nothing ("Google Play services"). Those use the title's first words with possessives dropped: "Parth's soundcore Liberty 5 • Low battery" → "soundcore Liberty 5".
- **Width:**
  - Each side is at most 96 dp, and both sides use the same width.
  - The whole pill is at most the cutout plus 2 × 96 dp, and never more than 50% of the screen width.
  - A label under 7 characters always shows whole.
  - If less than half of a label fits, the trailing side shows nothing and the icon stands alone.
- **Title and body never show in the pill.** Tapping opens the card, which shows the full notification (title, text, actions, reply) as it does today.
- **Timing:** a new notification shows for 4 s and then collapses. An update to the same notification shows again only if its text changed.

### B. The island stops repeating the status bar

- **Charging stays as the ring and bolt, without "76%".** The expanded card keeps the percentage, adds the time to full where Android provides it (`BatteryManager.computeChargeTimeRemaining`), and keeps its current controls.
- **Plugging in or unplugging shows a short alert (about 2 s).** That alert may show the percentage once, because it marks a change.
- **Battery low, ringer and DND still alert only when they change**; nothing persistent. The builder checks this against the current code.
- **Unchanged:** media, timers, calls, recording, navigation, earbud and case battery, and gesture confirmations. The status bar doesn't show those.

### C. Volume key double press (replaces hold)

- **New slots** `volume_up_double_action` and `volume_down_double_action`. The defaults move over from hold: volume up → Flashlight, volume down → none. A one-time migration copies each user's existing hold choice to the double slot, then removes the hold settings and the hold timing slider.
- **Single press stays instant:**
  - With "Volume in the island" on, Gestura already takes the key and steps the volume itself, so behaviour doesn't change.
  - With it off, the key goes straight to Android. Its panel and step are untouched.
- **Exactly two (owner's choice, 2026-12-12):** quickly tapping a key to change the volume must never trigger the action.
  - A second press within 300 ms of the first is held back, not stepped.
  - If no third press comes within 300 ms of the second, Gestura undoes the first press's step and runs the action. The streams the first press moved go back to the levels they had before it, silently.
  - If a third press comes, the run was volume after all: the held second press and every further quick press step the volume as normal. No action runs, and the run doesn't count as a double press again until the key rests for 300 ms.
- **Holding a key** is never touched again; Android ramps the volume as usual.
- **Bypass:** in a call, while ringing, and in camera apps the double press does nothing. Camera apps use volume as the shutter.
- **Screen off:** an accessibility service doesn't get volume keys on Pixels without root or Shizuku. The setting says so plainly ("Works with the screen on").
- **Settings:** the "Hold a volume key" page becomes "Press a volume key twice", with the same per-key action pickers. Strings are updated in all 7 languages.

### D. Safety and correctness (audit)

1. **Lock screen.**
   - While locked, island notification actions, inline reply and the widget card first ask to unlock. They go through the keyguard dismiss prompt, the way the shade does for `isAuthenticationRequired` and remote input.
   - The widget card isn't offered while locked.
   - Island peeks follow the user's lock-screen notification settings: hide sensitive content, don't show notifications, and each channel's lock-screen visibility.
2. **The gesture tester runs only while its page is on screen.** It is tied to the RESUMED lifecycle state, not to the composable's lifetime. Leaving with Home must give back the real gesture and turn off the 400 Hz sampling.
3. **Flip to silence survives a restart.** The state it changed is saved and restored when the service reconnects, so DND or vibrate can't get stuck on.
4. **Brightness slide gives Adaptive brightness back.** It turns adaptive back on when the screen goes off, or when the slide's effect ends, if the user had it on before.
5. **Sliders save once,** when the finger lifts, not on every step. No state is written during composition.
6. **Status copy tells the truth.**
   - "On" names the gestures that are actually set.
   - "Paused" stops saying "below" and stops using a lock icon.
   - The accessibility-service description covers every feature. It matters for Play.
7. **The peek-apps row** explains why it can't open (access or peeks off) instead of silently doing nothing. Counts use plural strings.
8. **TalkBack:**
   - Action picker rows announce "selected".
   - The floating button has a real label and a custom action for its double-tap.
   - Onboarding announces "Step x of y", and Back goes to the previous step.

### Non-goals for Stage 5

- Any visual redesign of the settings screens (Stage 6).
- A new HUD (Stage 7).
- Any change to the strip's outside layer.

### Anti-goals

- A black band, or any cover over the status bar.
- Delaying a single volume press.
- Showing message text on the lock screen when the user's settings hide it.

### Testing

- JVM tests for every rule above:
  - the pill's label choice and widths;
  - the double-press timing (300 ms window, the third press, bypasses);
  - the migration;
  - the lock-screen rules;
  - flip restore;
  - slider saving.
- New emulator checks:
  - the pill's width stays within the cap with a long notification;
  - charging shows no percentage in the pill;
  - a volume double press turns on the flashlight and leaves the volume where it was;
  - holding a key still ramps the volume;
  - a notification action on the lock screen asks to unlock;
  - leaving the tester with Home brings back flip to silence.
- The full suite stays green. Then install on the phone for the owner to judge the feel.

### Left to the builder

Exact copy, icons, and where the double-press window lives in code. Report each such call in the ledger.
