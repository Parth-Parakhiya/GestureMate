#!/bin/bash
# Stage 8, floating button: tuck into the edge, untuck on a tap, move above the keyboard.
# Sourced by tools/gesture-checks.sh after its helpers (A, pref, on, off, glog, clear_log,
# frames, bubble, result, ui_tap, home, W, H), then s8_bubble is called.
s8_bubble() {
  on bubble_on; pref bubble_keyboard --es value hide; home; sleep 1
  read -r BL BT BR BB < <(bubble | head -1)
  if [ -z "${BL:-}" ]; then
    result "s8 floating button shows" no "no window"; off bubble_on; return
  fi
  local size=$((BR - BL)) BX=$(((BL + BR) / 2)) BY=$(((BT + BB) / 2))

  # Drag it so its left edge is size/2 + 10 px past the left edge: more than half of it is out, so it
  # tucks. Grab it near its right side so the finger itself stays on screen. One shell for the whole
  # drag: an adb round trip between the down and the first move takes about as long as the long-press
  # timeout (400 ms), and on a busy PC longer, so the button would open its menu instead.
  clear_log
  local GX=$((BL + size * 9 / 10)) TARGET=$((-(size / 2 + 10)))
  local ENDX=$((GX + TARGET - BL))
  A shell "input motionevent DOWN $GX $BY; input motionevent MOVE $((GX - 100)) $BY; input motionevent MOVE $((W / 4)) $BY;
    input motionevent MOVE $ENDX $BY; input motionevent UP $ENDX $BY"; sleep 1.5
  read -r TL TT TR TB < <(bubble | head -1)
  [[ "$(glog | grep -c 'bubble tuck')" -ge 1 && -n "${TL:-}" && "$TL" -lt 0 ]] && r=ok || r=no
  result "s8 button tucks into the edge, 40% showing" $r "frame ${TL:-?},${TT:-?} ${TR:-?},${TB:-?} | $(glog | grep 'bubble tuck' | tail -1)"

  # A tap brings it back out and does not run the tap action.
  clear_log
  A shell input tap $((TR / 2)) $(((TT + TB) / 2)); sleep 1.5
  read -r UL UT UR UB < <(bubble | head -1)
  [[ "$(glog | grep -c 'bubble untuck')" -ge 1 && "${UL:-0}" -ge 0 && "$(glog | grep -c 'action ')" -eq 0 ]] && r=ok || r=no
  result "s8 tap untucks the button without running its action" $r "left ${UL:-?} | $(glog | grep 'bubble' | tail -1)"

  # With "above": a focused text field raises the keyboard and the button stays above it. The button
  # is put low first (85% down), where the keyboard would cover it; at its default height it's clear.
  pref bubble_keyboard --es value above; pref bubble_y --ei value 850; sleep 1
  local KT0 KT1 KS=no
  read -r _ KT0 _ _ < <(bubble | head -1)
  clear_log
  # A fresh GestureMate (clear task): earlier checks leave it on other pages (the Status page has no search).
  A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 3
  ui_tap "Search settings" && KS=yes; sleep 2
  read -r _ KT1 _ _ < <(bubble | head -1)
  [[ "$(glog | grep -c 'bubble above keyboard')" -ge 1 && -n "${KT0:-}" && -n "${KT1:-}" && "$KT1" -lt "$KT0" ]] && r=ok || r=no
  result "s8 button moves above the keyboard" $r "search tapped $KS, top ${KT0:-?} -> ${KT1:-?} | $(glog | grep 'bubble above keyboard' | tail -1)"

  # Restore the keyboard test, then try the button's menu (long-press is its default action).
  A shell input keyevent KEYCODE_BACK; home
  pref bubble_keyboard; pref bubble_tucked; pref bubble_side; pref bubble_y; pref bubble_hidden_until; pref bubble_hidden_apps
  pref bubble_long_action
  sleep 1.5
  read -r BL BT BR BB < <(bubble | head -1)
  size=$((BR - BL)); BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
  # The menu is the touchable window more than twice the button's width, under 0.9 of the screen (uiautomator can't see overlays).
  # Not through bubble(), which keeps only windows narrower than a third of the screen; the full-screen panel is left out.
  menu_frame() { frames | awk -v s=$size -v w=$W '$3 - $1 > s * 2 && $3 - $1 < w * 0.9'; }
  # Row $1 (from 0) of the open menu: 8 dp around the card, 8 dp inside it, rows of 48 dp.
  menu_tap() {
    local ML MT MR MB
    read -r ML MT MR MB < <(menu_frame | head -1)
    [ -n "${ML:-}" ] && A shell input tap $(((ML + MR) / 2)) $((MT + $(dp $((16 + $1 * 48 + 24)))))
    sleep 1.5
  }
  clear_log; A shell input swipe $BX $BY $BX $BY 900; sleep 1.5
  read -r ML MT MR MB < <(menu_frame | head -1)
  [[ "$(glog | grep -c 'bubble menu open')" -ge 1 && -n "${ML:-}" ]] && r=ok || r=no
  result "s8 long-press opens the button menu" $r "menu ${ML:-?},${MT:-?} ${MR:-?},${MB:-?} | $(glog | grep 'bubble menu' | tail -1)"

  # On the home screen there is no "Hide in this app", so the rows are: hide for 1 hour, move, settings.
  local SIDE0=left; [ "$BL" -gt $((W / 2)) ] && SIDE0=right
  clear_log; menu_tap 1; sleep 1
  read -r NL NT NR NB < <(bubble | head -1)
  local SIDE1=left; [ "${NL:-0}" -gt $((W / 2)) ] && SIDE1=right
  [[ "$(glog | grep -c 'bubble menu move_side')" -ge 1 && "$SIDE0" != "$SIDE1" && -z "$(menu_frame)" ]] && r=ok || r=no
  result "s8 menu: move to other side" $r "$SIDE0 -> $SIDE1 | $(glog | grep 'bubble menu' | tail -1)"

  read -r BL BT BR BB < <(bubble | head -1)
  BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
  clear_log; A shell input swipe $BX $BY $BX $BY 900; sleep 1.5; menu_tap 0; sleep 1.5
  [[ "$(glog | grep -c 'bubble menu hide_hour')" -ge 1 && -z "$(bubble)" ]] && r=ok || r=no
  result "s8 menu: hide for 1 hour removes the button" $r "frames: $(bubble | wc -l) | $(glog | grep 'bubble menu' | tail -1)"

  pref bubble_hidden_until; sleep 2
  [ -n "$(bubble | head -1)" ] && r=ok || r=no
  result "s8 button returns when the hide is cleared" $r "frames: $(bubble | wc -l)"

  # Restore.
  off bubble_on; pref bubble_side; pref bubble_y; pref bubble_hidden_until; pref bubble_hidden_apps
}
