#!/bin/bash
# Stage 8 motion checks. Sourced by tools/gesture-checks.sh, which provides A, pref, on, off,
# result, glog and clear_log.

s8_motion() {
  # Screen off and on again: the accelerometer swaps between its screen-off and screen-on
  # registration, and the chop detector must keep its state across that (no "reset 1").
  # The emulator has no wake-up accelerometer, so with chop_screen_off alone the screen-off set
  # is empty and the screen-on registration logs "reset 1". Awake mode keeps the accelerometer
  # on with the screen off there.
  on chop_on
  on chop_screen_off
  # needs Task 2: on debug_awake_ok (awake mode, so the emulator's screen-off set isn't empty)
  clear_log
  A shell input keyevent KEYCODE_SLEEP; sleep 1; A shell input keyevent KEYCODE_WAKEUP; sleep 1.5
  result "Chop keeps its state across screen off/on" "$(glog | grep -q "kept state\|reset" && glog | grep "sensors:" | tail -1 | grep -q "kept state" && echo ok)" "$(glog | grep "sensors:" | tail -2 | tr '\n' ' ')"
  # needs Task 2: off debug_awake_ok
  pref chop_screen_off
  pref chop_on
}
