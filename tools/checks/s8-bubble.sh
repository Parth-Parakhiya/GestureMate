#!/bin/bash
# Stage 8, floating button: tuck into the edge, untuck on a tap, move above the keyboard.
# Sourced by tools/gesture-checks.sh after its helpers (A, M, pref, on, off, glog, clear_log,
# frames, bubble, result, ui_tap, home, W, H), then s8_bubble is called.
s8_bubble() {
  on bubble_on; pref bubble_keyboard --es value hide; home; sleep 1
  read -r BL BT BR BB < <(bubble | head -1)
  if [ -z "${BL:-}" ]; then
    result "s8 floating button shows" no "no window"; off bubble_on; return
  fi
  local size=$((BR - BL)) BX=$(((BL + BR) / 2)) BY=$(((BT + BB) / 2))

  # Drag it so its left edge is 40 px past the left edge: more than half of it is out, so it tucks.
  clear_log
  M DOWN $BX $BY; M MOVE $((BX - 100)) $BY; M MOVE $((W / 4)) $BY; M MOVE $((-40 + size / 2)) $BY; M UP $((-40 + size / 2)) $BY; sleep 1.5
  read -r TL TT TR TB < <(bubble | head -1)
  [[ "$(glog | grep -c 'bubble tuck')" -ge 1 && -n "${TL:-}" && "$TL" -lt 0 ]] && r=ok || r=no
  result "s8 button tucks into the edge, 40% showing" $r "frame ${TL:-?},${TT:-?} ${TR:-?},${TB:-?} | $(glog | grep 'bubble tuck' | tail -1)"

  # A tap brings it back out and does not run the tap action.
  clear_log
  A shell input tap $((TR / 2)) $(((TT + TB) / 2)); sleep 1.5
  read -r UL UT UR UB < <(bubble | head -1)
  [[ "$(glog | grep -c 'bubble untuck')" -ge 1 && "${UL:-0}" -ge 0 && "$(glog | grep -c 'action ')" -eq 0 ]] && r=ok || r=no
  result "s8 tap untucks the button without running its action" $r "left ${UL:-?} | $(glog | grep 'bubble' | tail -1)"

  # With "above": a focused text field raises the keyboard and the button stays above it.
  pref bubble_keyboard --es value above
  clear_log
  A shell am start -n com.gestura.app/.MainActivity >/dev/null; sleep 2
  ui_tap "Search" ; sleep 2
  [[ "$(glog | grep -c 'bubble above keyboard')" -ge 1 ]] && r=ok || r=no
  result "s8 button moves above the keyboard" $r "$(glog | grep 'bubble above keyboard' | tail -1)"

  # Restore.
  A shell input keyevent KEYCODE_BACK; home
  off bubble_on; pref bubble_keyboard; pref bubble_tucked; pref bubble_side; pref bubble_y
}
