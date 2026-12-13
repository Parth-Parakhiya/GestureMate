# Gestura Stage 6 "Feels like Pixel": design

Date: 2026-12-12. Branch: `gestures`. Roadmap: `2026-12-12-next-level-design.md` (Stage 6 row).

## Intent

The owner wants Gestura to feel like part of the phone's own Settings, not a separate app. Their words: "take the whole app to the next level", "make it feel part of the phone's OS and UI", "take creative liberty". For Stage 6 they chose **restyle and reorganize**:
- the Pixel Settings look;
- a home page grouped into sections, with search;
- the island on its own page, with its alerts grouped.

Success means the following:
- Someone moving between Pixel Settings and Gestura sees the same shapes, motion and patterns.
- Any setting can be found in two taps or one search.
- Nothing the user had set is lost on upgrade.
- Gestura is usable with TalkBack and at the largest font size.

## Approaches

1. **Restyle only.** Same pages and order, with the new look. This is the least work, but Gestura stays a long list.
2. **Restyle and reorganize. Picked by the owner.**
   - Use the new look.
   - Group the home page like Pixel Settings and put search on top.
   - Give the island its own page, with its 16 alert switches split into groups.
   - Feature pages keep their content.
3. **Rewrite on the Navigation library.** Same result as 2, with a new dependency and a rewrite of every screen's wiring. Rejected: it adds risk for no visible gain, and the app's own small screen stack can grow instead (builder's call, see below).

## Delivery: two releases

- **6a, look and navigation:** items 1 to 7 below.
- **6b, trust and accessibility:** items 8 to 12 below.

Each half ships on its own: green gate, green emulator suite, installed on the phone.

## 6a. Look and navigation

1. **Pixel theme.**
   - Use Material 3 Expressive with the phone's dynamic colour and expressive motion.
   - Needs Compose Material3 1.5.0 or later. Raise the version above the BOM if needed.
   - Use the system font. No bundled font (my call: smaller app, and the phone's own font is what "part of the OS" means).
2. **One settings kit.** These rows are restyled in one place, so every page changes together: `Section`, `SwitchRow`, `PickerRow`, `ActionRow`, `PrefSwitch`, `PrefSlider`, `OptionsRow`, `Segmented`. The new look:
   - Rows in grouped, rounded containers, like Android 16 Settings (segmented list items).
   - Switches show ✓ / ✕ in the thumb, with on/off haptics.
   - A large header that shrinks as the page scrolls.
   - Sliders with ticks on stepped values.
   - Section titles in the accent colour.
3. **Home, reorganized.** From top to bottom:
   - The status card.
   - A search bar.
   - An **island card** with a small live preview of the pill, its switch, and "Island settings".
   - **Taps & touch:** Double tap, Edges, Floating button, Brightness slide, Panel.
   - **Motion:** Chop, Twist, Back tap, Shake, Flip, Put away, Wave.
   - **Buttons:** Volume keys.
   - **Protection & more:** Pocket protection, Excluded apps, Privacy, About.

   Every row shows its state ("On · Flashlight", "Off").
4. **Island page.** Its own page with the pill preview at the top, then these groups:
   - **Live activities:** media, calls, timers, navigation, live updates, flashlight, music timeout, keep charging.
   - **Notifications:** peeks, all apps, reply, peek apps.
   - **Alerts:** four groups, each a row with its count (for example "4 of 5 on") that opens a small page:
     - Battery & power: charging, low battery, USB.
     - Connections: headphones, airplane mode, Wi-Fi, VPN.
     - Sound & display: ringer, Do Not Disturb, rotation, brightness, dark theme, flashlight, volume in the island.
     - Gestura: unlock, actions.
   - **Widget.**
   - **Behaviour:** lock screen, collapse.
   - **Look:** size, fit to camera.

   Every existing setting keeps its stored key, so nothing changes on upgrade.
5. **Settings search.**
   - The search bar opens Android's full-screen search.
   - Results come from a fixed index of every setting: title, extra keywords, and where it lives. It is built from string resources, so it works in all 7 languages.
   - Picking a result opens its page, scrolls to the row and highlights it briefly.
6. **Moving gesture previews.**
   - Each gesture's "How it works" card gets a small looping line drawing of a phone doing the gesture: chop, twist, tap the back, shake, flip, and so on.
   - It is drawn in code, with no new library.
   - When the phone's animations are off, it shows a still frame.
7. **Predictive back.**
   - Turn it on for the app.
   - Back previews the page underneath with the standard Material shrink, on every page and the island sub-pages.
   - The setup screen's step-back (Stage 5) keeps working.

## 6b. Trust and accessibility

8. **Trust-first setup.**
   - The accessibility disclosure becomes its own full screen, kept Play-compliant: an affirmative Agree, and the app stays usable after Decline.
   - It lists what Gestura reads and what it never does: no screen text, no keystrokes, no network, no sharing. "Your data stays on this phone" is its own row.
   - On a sideloaded install, a short "Allow restricted settings" guide (App info → ⋮).
   - If Android 17 Advanced Protection turned the service off, say so plainly instead of "stopped".
9. **One-tap enable.** Everywhere the app sends you to turn the service on, open Gestura's own accessibility page directly, falling back to the general list. That means setup, the "stopped" card and the watchdog notification.
10. **Large text and TalkBack.**
    - At font scales up to 200%, no clipped text in settings. Segmented buttons wrap or stack.
    - The island pill caps its text scaling the way the status bar does, so the pill keeps its height around the camera.
    - TalkBack:
      - section titles are headings;
      - each row is read as one item with its role and state;
      - sliders say their value;
      - the pill preview has a description.
11. **Exclusions polish.**
    - Excluded apps are pinned to the top.
    - Search shows a "No apps match" state.
    - The page says exclusion also hides the edge handles, floating button and island in those apps.
12. **Backups skip phone-specific values.**
    - These move to a separate preferences file that backup and device transfer leave out: widget id, edge handle positions, floating button position and height.
    - Existing values are migrated once on upgrade.

## Non-goals

- New gestures or actions.
- The action HUD and the haptic language: that is Stage 7.
- Floating button redesign: that is Stage 8.
- Changing what any existing setting does.

## Anti-goals

- Colours or shapes that ignore the phone's theme.
- Any setting lost or reset on upgrade.
- A slower home page. Previews and search must not delay the first frame.
- Anything TalkBack users could do before but can't after.
- A black band over the status bar (standing rule).

## Testing

Unit tests:
- Every search index entry points at a row that exists.
- The island alert groups cover every alert setting exactly once.
- The backup split migrates each moved key once and leaves the others alone.

Emulator suite:
- Stays green.
- New checks:
  - predictive back is turned on;
  - search finds a setting and opens it highlighted;
  - the island pill keeps its height at font scale 2.0;
  - the settings pages show no clipped text at 2.0 (uiautomator bounds).

Screenshots of each new page are shown to the owner after 6a and after 6b.

## Left to the builder

- The exact drawings for the previews.
- Icons for the new groups.
- Keyword lists for search.
- Whether the island alert groups are sub-pages or expanding rows. Prefer sub-pages if the page passes one screen.
- How the app's own screen stack grows to hold the island sub-pages and search, with predictive back on each.
