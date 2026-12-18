#!/bin/bash
# Stage 8, actions: Previous app. Sourced by tools/gesture-checks.sh after its helpers (A, pref, on, off,
# glog, clear_log, bubble, result, home, top_activity), then s8_actions is called.
s8_actions() {
  local BL BT BR BB BX BY T r
  on bubble_on; pref bubble_keyboard --es value hide
  pref bubble_double_action --es value PREVIOUS_APP

  # Settings, then Gestura, then a double tap on the button: back to Settings.
  A shell am start -a android.settings.SETTINGS >/dev/null; sleep 2
  A shell am start -n com.gestura.app/.MainActivity >/dev/null; sleep 2
  read -r BL BT BR BB < <(bubble | head -1)
  if [ -z "${BL:-}" ]; then
    result "s8 previous app: button shows" no "no window"
  else
    BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
    clear_log
    A shell input tap $BX $BY; A shell input tap $BX $BY; sleep 2.5
    T=$(top_activity)
    [[ "$T" == com.android.settings* ]] && r=ok || r=no
    result "s8 previous app: double tap goes back to Settings" $r "top=$T | $(glog | grep 'action ' | tail -1)"
  fi

  # Restore.
  pref bubble_double_action; pref bubble_keyboard; pref bubble_on
  home; sleep 1
}
