# Standby battery method

Goal: find out whether GestureMate's screen-off motion detection costs measurable battery overnight, using `tools/standby-drain.sh`. The tool only reads. It never resets or toggles batterystats, so the phone's own history stays intact.

## Setup

- Use wireless debugging (Developer options, Wireless debugging, then `adb pair` and `adb connect`). A USB cable charges the phone and ruins the measurement.
- If more than one device is known to adb, set `ANDROID_SERIAL` to the wireless one.
- Unplug the phone, charge it to the same level before every night (for example 80%+), and leave it in the same place on the same Wi-Fi each night.
- Leave other apps, accounts and settings alone between nights.

## Each night

1. Evening, before bed: `bash tools/standby-drain.sh snapshot evening-<mode>`
2. Leave the phone alone, screen off, for 6 to 8 hours or more.
3. Morning: `bash tools/standby-drain.sh snapshot morning-<mode>`
4. `bash tools/standby-drain.sh compare battery-runs/<evening dir> battery-runs/<morning dir>`

Snapshots land in `battery-runs/<yyyy-mm-dd-HHMM>-<label>/` (git-ignored).

## Modes (two nights each if possible)

| Mode | Setup |
|------|-------|
| flip-only | Only flip-to-silence is on; chop and all other gestures off |
| chop screen-off | Chop with screen-off detection in awake mode, stillness at the default |
| everything off | All GestureMate gestures off (baseline) |

Awake mode (the "chop screen-off" row, on phones without wake-up motion sensors) is capped at 90 minutes a day and is released while the phone is in a pocket (proximity covered for 10 seconds, on phones with a wake-up proximity sensor). Once the cap is reached, screen-off detection pauses until local midnight. So a night with the phone on a bedside table can hold the awake lock for at most 90 minutes of the night, and a phone in a pocket holds it less. To measure the worst case, run the chop screen-off night with the phone lying out in the open, and expect the drain to stop once the cap is reached. Compare against the baseline per hour as usual, and expect Wake ms/h to level off at the cap.

## What compare prints

Elapsed hours; charge counter drop in uAh and uAh/h (from `dumpsys battery`); GestureMate CPU ms/h, wake lock count and ms per hour, and sensor ms/h from the batterystats checkin lines for GestureMate's uid. A field the phone did not report shows `n/a`.

The charge counter is the main number. The per-hour GestureMate lines explain where any difference comes from.

## Shipping rule

Compare each mode's uAh/h to the "everything off" baseline (use the average of the two nights).

- Under 1 mAh/h (1000 uAh/h) difference: ship as is.
- Otherwise: raise `FLIP_LATENCY_US` in `MotionHub.kt` and/or tighten the stillness requirement, then repeat the nights.

## Results

| Date | Mode | Night | Hours | Drop uAh | uAh/h | CPU ms/h | Wake locks/h | Wake ms/h | Sensor ms/h | Notes |
|------|------|-------|-------|----------|-------|----------|--------------|-----------|-------------|-------|
|      |      |       |       |          |       |          |              |           |             |       |
