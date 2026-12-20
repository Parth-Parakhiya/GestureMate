#!/bin/bash
# Stage 8, actions: Previous app and App shortcut. Sourced by tools/gesture-checks.sh after its helpers (A, pref, on, off,
# glog, clear_log, bubble, result, home, top_activity), then s8_actions is called.
s8_actions() {
  local BL BT BR BB BX BY T r
  on bubble_on; pref bubble_keyboard --es value hide
  pref bubble_double_action --es value PREVIOUS_APP

  # Settings, then GestureMate, then a double tap on the button: back to Settings. Notifications are granted
  # first: on a fresh install GestureMate asks on launch, and Android hides overlays over that prompt.
  A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
  A shell am start -a android.settings.SETTINGS >/dev/null; sleep 2
  A shell am start -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 2
  read -r BL BT BR BB < <(bubble | head -1)
  if [ -z "${BL:-}" ]; then
    result "s8 previous app: button shows" no "no window"
  else
    BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
    clear_log
    A shell "input tap $BX $BY; input tap $BX $BY"; sleep 2.5   # one shell: two adb calls can be too slow for a double tap
    T=$(top_activity)
    [[ "$T" == com.android.settings* ]] && r=ok || r=no
    result "s8 previous app: double tap goes back to Settings" $r "top=$T | $(glog | grep 'action ' | tail -1)"
  fi

  # Restore.
  pref bubble_double_action; pref bubble_keyboard; pref bubble_on
  home; sleep 1

  # App shortcuts. Each is stored for the button's double tap through debug_shortcut, as the picker
  # would, and run from the home screen.
  local SLOT=bubble_double_action L RAN REFUSED C CS WHY
  RAN="action APP_SHORTCUT:$SLOT -> true"
  REFUSED="action APP_SHORTCUT:$SLOT -> false BLOCKED"
  # Stores $1 and double-taps the button: sets T (the top activity) and L (the log). False, with WHY
  # set, if the shortcut wasn't stored (then a refusal would prove nothing) or there's no button.
  shortcut_run() {
    T=""; L=""; WHY=""
    clear_log
    # Quoted again for the phone's shell, which would otherwise end the command at the URI's first ';'.
    pref debug_shortcut --es debug_shortcut "'$1'" --es slot $SLOT
    glog | grep -q "debug shortcut stored for $SLOT" || { WHY="shortcut not stored"; return 1; }
    home; sleep 1.5
    read -r BL BT BR BB < <(bubble | head -1)
    [ -n "${BL:-}" ] || { WHY="no button"; return 1; }
    BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
    clear_log
    A shell "input tap $BX $BY; input tap $BX $BY"; sleep 2.5   # one shell: two adb calls can be too slow for a double tap
    T=$(top_activity); L=$(glog)
  }
  on bubble_on; pref bubble_keyboard --es value hide
  pref bubble_double_action --es value APP_SHORTCUT:$SLOT

  # A plain stored intent opens Wi-Fi settings.
  if shortcut_run 'intent:#Intent;action=android.settings.WIFI_SETTINGS;end'; then
    [[ "$T" == com.android.settings* ]] && echo "$L" | grep -qF "$RAN" && r=ok || r=no
    result "s8 app shortcut: double tap opens the stored shortcut" $r "top=$T | $(echo "$L" | grep 'action ' | tail -1)"
  else
    result "s8 app shortcut: double tap opens the stored shortcut" no "$WHY"
  fi

  # A selector aimed at GestureMate's own unexported LaunchActivity: honoured, GestureMate itself would start
  # it (and it would finish at once, leaving the home screen). Cleared, Wi-Fi settings open.
  if shortcut_run 'intent:#Intent;action=android.settings.WIFI_SETTINGS;SEL;component=com.gesturemate.app/com.gesturemate.app.LaunchActivity;end'; then
    [[ "$T" == com.android.settings* ]] && echo "$L" | grep -qF "$RAN" && r=ok || r=no
    result "s8 app shortcut: a selector is cleared, not followed" $r "top=$T | $(echo "$L" | grep 'action ' | tail -1)"
  else
    result "s8 app shortcut: a selector is cleared, not followed" no "$WHY"
  fi

  # An unexported activity of another app: GestureMate must not start it under its own identity. It is
  # refused with the failure message, and nothing opens. First make sure it really is unexported.
  C=com.android.settings/.SubSettings
  if ! A shell cmd package resolve-activity -n $C 2>/dev/null | grep -q "exported=false"; then
    result "s8 app shortcut: an unexported target is refused" no "precondition: $C isn't an unexported activity here"
  elif shortcut_run "intent:#Intent;component=$C;end"; then
    [[ "$T" != com.android.settings* ]] && echo "$L" | grep -qF "$REFUSED" && echo "$L" | grep -q "hud show hud" && r=ok || r=no
    result "s8 app shortcut: an unexported target is refused" $r "top=$T | $(echo "$L" | grep -E 'action |hud show' | tail -2 | tr '\n' ' ')"
  else
    result "s8 app shortcut: an unexported target is refused" no "$WHY"
  fi

  # A direct call becomes the dialer with the number in it: the user presses call, GestureMate never does.
  if shortcut_run 'intent:tel:123#Intent;action=android.intent.action.CALL;end'; then
    CS=$(A shell dumpsys telephony.registry | tr -d '\r' | grep -m1 -oE "mCallState=[0-9]+")
    [[ "$T" == *dialer* ]] && [ "$CS" = "mCallState=0" ] && echo "$L" | grep -qF "$RAN" && r=ok || r=no
    result "s8 app shortcut: a call shortcut opens the dialer, no call" $r "top=$T | $CS | $(echo "$L" | grep 'action ' | tail -1)"
    [ "$CS" = "mCallState=0" ] || { A shell input keyevent KEYCODE_ENDCALL; sleep 1; }
  else
    result "s8 app shortcut: a call shortcut opens the dialer, no call" no "$WHY"
  fi

  # Restore.
  pref bubble_double_action; pref app_shortcut_bubble_double_action; pref bubble_keyboard; pref bubble_on
  home; sleep 1
}
