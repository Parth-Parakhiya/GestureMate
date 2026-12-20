#!/bin/bash
# Stage 8 motion checks. Sourced by tools/gesture-checks.sh, which provides A, pref, on, off,
# result, glog, clear_log, far, torch_on and torch_off.

# GestureMate's awake-mode lock among the wake locks held now (not the past ones in the wake lock log).
awake_locks() { A shell dumpsys power | tr -d '\r' | awk '/Wake Locks: size=/{f=1; next} f && /^[[:space:]]*$/{f=0} f' | grep -c "gesturemate:screen-off"; }

s8_motion() {
  # Screen off and on again: the accelerometer swaps between its screen-off and screen-on
  # registration, and the chop detector must keep its state across that (no "reset 1").
  # The emulator has no wake-up accelerometer, so with chop_screen_off alone the screen-off set
  # is empty and the screen-on registration logs "reset 1". Awake mode keeps the accelerometer
  # on with the screen off there.
  on chop_on
  on chop_screen_off
  on debug_awake_ok # awake mode, as if agreed to in its dialog: the emulator's screen-off set isn't empty
  clear_log
  A shell input keyevent KEYCODE_SLEEP; sleep 1; A shell input keyevent KEYCODE_WAKEUP; sleep 1.5
  result "Chop keeps its state across screen off/on" "$(glog | grep -q "kept state\|reset" && glog | grep "sensors:" | tail -1 | grep -q "kept state" && echo ok)" "$(glog | grep "sensors:" | tail -2 | tr '\n' ' ')"

  # Awake mode: the emulator, like the owner's Pixel, has no wake-up accelerometer. With the
  # screen off GestureMate holds its own lock, and a chop then runs its action.
  pref chop_action --es value FLASHLIGHT
  far; torch_off
  clear_log
  A shell input keyevent KEYCODE_SLEEP; sleep 2
  P=$(awake_locks)
  result "awake mode holds its lock with the screen off" "$(glog | grep -q "awake lock on" && [ "$P" -ge 1 ] && echo ok)" "$(glog | grep "awake lock" | tail -2 | tr '\n' ' ') | $P lock lines"
  clear_log; pref debug_fire --es value CHOP; sleep 2
  result "a chop with the screen off runs the flashlight" "$(torch_on && echo ok)" "$(glog | grep -E "action|blocked" | tail -1)"
  clear_log
  A shell input keyevent KEYCODE_WAKEUP; sleep 1.5
  P=$(awake_locks)
  result "awake mode lets go of its lock when the screen turns on" "$(glog | grep -q "awake lock off screen on" && [ "$P" = 0 ] && echo ok)" "$(glog | grep "awake lock" | tail -2 | tr '\n' ' ') | $P lock lines"
  torch_off

  pref debug_awake_ok
  pref chop_action
  pref chop_screen_off
  pref chop_on
}
