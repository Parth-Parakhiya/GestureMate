# Gestura — edges and the shortcuts panel, "part of the phone"

_2026-12-12 · status: the owner handed over the design ("just dive in, start with the
shortcuts panel and edge handles"); first of the whole-app stages that follow the island._

## Intent

The owner liked the island ("looks awesome") and asked for the rest of the app to reach the
same level, "so basically the whole app overall… make it feel part of the phone's OS and
UI". This stage covers the two parts they named first:

- **The shortcuts panel.** Today it is a card over a full-screen dimmed/blurred backdrop.
  They're fine with that, and want **an option for it to be "just a strip in the edge like
  Samsung has"**.
- **The edge handles**, and the swipe feedback that comes with them.

Plus one fix the owner reported: **the volume card "isn't working"** on the phone. The cause:
"Volume in the island" is off by default, so the level pill that opens the card never
shows.

Success: on a Pixel, a swipe from the edge feels like Android's own back gesture; the panel,
in either style, looks like system UI (Quick Settings, the shade), not an app's pop-up; and
nothing regresses. Unit tests cover every new rule and the emulator suite stays green.

## Anti-goals

- An edge that fights Android's back gesture, or opens by accident from a grip or a palm.
- A strip that's bulky (Samsung users complained about wide, 3-column panels) or a handle
  that swallows touches outside its own thin area.
- Haptics on every touch. The phone buzzes only when letting go would now do something
  different (Android's back-arrow rule).
- Controls that disappear before TalkBack users can reach them (Samsung's gear fades after
  3 s; ours doesn't).
- New permissions, network access, or copied code from other apps (study only).

## Research this builds on

Two research notes, in our own words with sources (kept out of the repo): Samsung Edge
Panels and One Hand Operation+, eleven other edge/sidebar products, AOSP's back-arrow
(`BackPanelController`, `EdgePanelParams`) and predictive-back motion, and Material 3
Expressive motion/shape/haptics. Values used below come from those notes.

## Approaches considered

1. **Two panel styles over one shared model (chosen).** The panel's contents (toggles,
   recents, shortcuts), their live state and their actions stay as they are. Two layouts
   render them: the card (today's, polished) and a new edge strip. Settings choose one.
2. A separate "edge panels" feature with its own item list. Rejected: two lists to curate,
   and the owner asked for a style option, not a second feature.
3. A strip that is only its own small window, so touches outside reach the app beneath.
   Rejected: a tap meant to close the strip would also press whatever is under it. Like
   Samsung, a tap outside the strip only closes it. The window is full-screen and
   transparent: no dim and no blur. The strip itself casts a shadow.

## Part A — the edge strip panel (new)

- **Setting.** Shortcuts panel → *Style*: **Card** (default, today's) or **Edge strip**.
  The strip has *Columns*: 1 or 2 (default 2). Card-only options (card columns, blur) show
  only for the card.
- **Look.** A rounded column (28 dp corners) on `surfaceContainer`, with a soft shadow. It
  sits 8 dp from the edge it was opened from, centred on the thumb's height, kept inside
  the status and navigation bars, at most 80 % of the screen height. The contents scroll
  when they don't fit.
- **Width.** Each column is 72 dp. The strip is `columns × 72 + 16` dp wide: 88 dp for 1
  column, 160 dp for 2.
- **Contents, top to bottom.**
  - Toggles as round 52 dp buttons: filled `primary` when on, `surfaceContainerHighest`
    when off.
  - Recent apps, when that row is on. At most `columns × 2`, so recents never push
    shortcuts away.
  - Shortcuts (apps and actions).
  - Thin dividers between the sections.
  - At the bottom, an always-visible *Edit* button (opens the panel settings).
  - Labels under the icons follow the existing *Labels* switch: one line, with an ellipsis.
- **Opened from the middle.** When the panel opens without a side (the floating button,
  or a gesture that isn't on an edge), the strip uses the right edge.
- **Motion.** It slides in from its edge with the expressive *spatial default* spring
  (stiffness 380, damping 0.8). Its alpha uses the *effects default* spring (1600, 1.0).
  It closes by sliding back out (*spatial fast*: 800, 0.6, shorter).
- **Dismissal.** Any of these close it:
  - a tap anywhere outside the strip (the tap goes no further);
  - Back;
  - running a shortcut;
  - **dragging the strip back toward its edge.** It follows the finger, eased (decelerate).
    Releasing past 30 % of its width, or with a fling toward the edge, closes it.
    Otherwise it springs back.
- **TalkBack.** The strip is a list. Each item reads its label and its state (on/off), and
  the edit button is a normal button. Nothing fades away.

## Part B — the card, polished

- **Motion.** Same springs as the strip. The card grows out of its edge (scale from 0.85 to
  1 with the spatial default spring, alpha with the effects spring). It closes with the
  fast spatial spring.
- **Toggle tiles.** Quick Settings large tiles:
  - The shape stays a rounded rectangle and squeezes slightly while pressed (scale 0.96),
    with a spring back.
  - Colours animate with the effects spring.
- **Haptics on toggles.** `TOGGLE_ON` / `TOGGLE_OFF` on Android 14+, `CLOCK_TICK` before
  that. They follow the app's haptics switch.

## Part C — both styles

- **Long-press a toggle to open its settings,** as in Quick Settings:
  | Toggle | Opens |
  |---|---|
  | Wi-Fi | Wi-Fi settings |
  | Bluetooth | Bluetooth settings |
  | Internet | Wi-Fi settings |
  | Location | Location settings |
  | Do Not Disturb | DND settings |
  | Ring/Vibrate, Silent | Sound settings |
  | Auto-rotate, Auto-brightness | Display settings |
  | Battery Saver | Battery saver settings |
  | Flashlight, Stay awake | nothing (long-press does the same as a tap) |

  The mapping is a pure function, `longPressSettings(action): String?`, that returns an
  intent action string.
- **Volume.** The Volume action, from the panel or any gesture, opens the island's volume
  card when the island can show it. Otherwise it opens Android's volume panel, as now.

## Part D — the edge handles feel like Android's back gesture

- **Arm and disarm (hysteresis).** A swipe *arms* when it has gone 40 dp in, as today, with
  no more than 2.5× vertical drift. It *disarms* if the finger comes back 32 dp toward the
  edge from its furthest point, and re-arms after 32 dp outward again (and past 40 dp).
  On release, **only an armed swipe runs**; its direction is read as today. A pure class,
  `EdgePull`, holds this.
- **Haptics.**
  - `GESTURE_THRESHOLD_ACTIVATE` when the swipe arms.
  - `GESTURE_THRESHOLD_DEACTIVATE` when it disarms.
  - On Android 14+ these come from the handle view, so they respect the system's touch
    feedback setting. Before 14, the existing tick plays on arm only.
  - No buzz on touch, release or cancel.
- **The bubble** (the shape that follows the swipe) becomes the Pixel back arrow's shape
  family, carrying the action's icon:
  - It shows nothing for the first 16 dp, so taps never flash.
  - Then it grows from a sliver into a tab: about 0 → 52 × 46 dp, 16 dp corners on the
    edge side and 20 dp on the far side.
  - When armed, it becomes a 48 dp circle with a quick, bouncy pop of the icon. Its fill
    goes from `surfaceContainerHighest` to `primary`.
  - Pulled further, it stretches to about 60 dp wide.
  - If disarmed, it shrinks back to the tab.
  - It tracks the finger's height rigidly, at least 64 dp from the top. Each property has
    its own spring.
  - On running, it scales to 0.85 and fades.
- **The handle itself** keeps its three looks (hidden, subtle, visible) and its width. While
  armed, it takes the accent colour.

## Part E — volume card fix

- "Volume in the island" becomes **on by default**. Someone who never touched the switch
  gets the island volume; anyone who turned it off keeps it off.
- The volume card is also reachable from the Volume action (Part C), not only from the
  short-lived level pill.

## Testing

- **Unit tests.**
  - `EdgePull`: arm, disarm, re-arm, release, drift.
  - Strip geometry: width per column count, vertical placement and clamping, the recents
    cap.
  - `longPressSettings`.
  - The panel style setting's default and parsing.
  - The volume default.
  - The Volume action's routing (a pure chooser).
- **Emulator checks** (added to `tools/gesture-checks.sh`):
  - The strip style opens as a narrow column on the swiped edge (its bounds from
    uiautomator: width ≤ 200 dp, against the edge).
  - A tap outside closes it without reaching the app.
  - A toggle flips in the strip.
  - Long-press Wi-Fi opens Wi-Fi settings.
  - Swiping in and then back 32 dp runs nothing.
  - The card style still opens and works.
  - With default settings, a volume key shows the island level.
- **Phone.** Install, and the owner tries both styles and the handles.

## Left to the builder

Exact composable structure, how the drag-to-close is wired (Compose `draggable` with an
`Animatable`), and the illustrations on the style picker. They should be simple drawings,
in the style of the existing `Illustrations.kt`.
