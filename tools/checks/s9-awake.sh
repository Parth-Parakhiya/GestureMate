#!/bin/bash
# Release prep: awake mode's daily budget (90 minutes of its lock a day) and pocket release.
# Sourced by tools/gesture-checks.sh, which provides A, pref, on, off, result, glog, clear_log, far
# and near; awake_locks comes from checks/s8-motion.sh, sourced before this file.

s9_sleep() { A shell input keyevent KEYCODE_SLEEP; sleep "${1:-2}"; }
s9_wake()  { A shell input keyevent KEYCODE_WAKEUP; sleep 1.5; }
s9_ons()   { glog | grep -c "awake lock on"; }

s9_awake() {
  # The emulator, like the owner's Pixel, has no wake-up accelerometer: chop with "Screen off too"
  # runs in awake mode once agreed to (see s8_motion).
  on chop_on
  on chop_screen_off
  on debug_awake_ok
  far
  s9_wake

  # Today's 90 minutes are spent: the screen goes off and no lock is taken.
  pref debug_awake_budget_ms --ei value 5400000
  clear_log
  s9_sleep 2
  P=$(awake_locks)
  result "awake mode takes no lock once today's 90 minutes are spent" \
    "$([ "$(s9_ons)" = 0 ] && glog | grep -q "awake mode paused" && [ "$P" = 0 ] && echo ok)" \
    "$(glog | grep -E "awake (lock|mode)" | tail -2 | tr '\n' ' ') | $P lock lines"
  s9_wake

  # A fresh budget: the lock is taken again.
  pref debug_awake_budget_ms --ei value 0
  clear_log
  s9_sleep 2
  P=$(awake_locks)
  result "awake mode holds its lock when today's budget isn't spent" \
    "$(glog | grep -q "awake lock on" && [ "$P" -ge 1 ] && echo ok)" \
    "$(glog | grep "awake lock" | tail -2 | tr '\n' ' ') | $P lock lines"
  s9_wake

  # The budget runs out while the lock is held: it goes then, with the screen still off.
  pref debug_awake_budget_ms --ei value 5397000 # 3 s left
  clear_log
  s9_sleep 6
  P=$(awake_locks)
  result "awake mode lets go the moment the budget runs out" \
    "$(glog | grep -q "awake lock on" && glog | grep -q "awake lock off budget" && [ "$P" = 0 ] && echo ok)" \
    "$(glog | grep -E "awake (lock|budget)" | tail -3 | tr '\n' ' ') | $P lock lines"
  s9_wake

  # Pocket release, on a wake-up proximity sensor (without one there's none: skip).
  pref debug_awake_budget_ms --ei value 0
  far
  clear_log
  s9_sleep 2
  if glog | grep -q "pocket watch on"; then
    # Covered for 10 s with the screen off: the lock goes; uncovered: it's taken again.
    near; sleep 12
    P=$(awake_locks)
    result "awake mode lets go after 10 s in a pocket" \
      "$(glog | grep -q "awake lock off pocket" && [ "$P" = 0 ] && echo ok)" \
      "$(glog | grep -E "awake lock|pocket" | tail -3 | tr '\n' ' ') | $P lock lines"
    far; sleep 2
    P=$(awake_locks)
    result "awake mode takes its lock again out of the pocket" \
      "$([ "$(s9_ons)" = 2 ] && [ "$P" -ge 1 ] && echo ok)" \
      "$(glog | grep -E "awake lock|pocket" | tail -3 | tr '\n' ' ') | $P lock lines"
    s9_wake

    # Already covered as the screen goes off: no lock at all until it's uncovered.
    near
    clear_log
    s9_sleep 3
    P=$(awake_locks)
    result "awake mode takes no lock when the screen goes off in a pocket" \
      "$([ "$(s9_ons)" = 0 ] && [ "$P" = 0 ] && echo ok)" \
      "$(glog | grep -E "awake lock|pocket" | tail -3 | tr '\n' ' ') | $P lock lines"
    far; sleep 2
    P=$(awake_locks)
    result "awake mode takes its lock once uncovered" \
      "$(glog | grep -q "awake lock on" && [ "$P" -ge 1 ] && echo ok)" \
      "$(glog | grep -E "awake lock|pocket" | tail -3 | tr '\n' ' ') | $P lock lines"
  else
    echo "SKIP  pocket release: no wake-up proximity sensor here"
  fi

  far
  s9_wake
  pref debug_awake_budget_ms
  pref debug_awake_ok
  pref chop_screen_off
  pref chop_on
}
