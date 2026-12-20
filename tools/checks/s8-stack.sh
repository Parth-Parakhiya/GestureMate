# Stage 8, the island stack. Sourced by gesture-checks.sh; uses its A, pref, on, ibr, itouch, glog,
# clear_log, home, dp, H and result. Needs a debug build and `appwidget grantbind`. Turns on what it
# needs (the island, notification access, battery unplugged) and puts each back after.
SW=${S8_WIDGET_1:-com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider}

# Where a stack card's top is on screen, from the debug build's layout log ("stack card MEDIA top=812").
s8_card_top() { glog | grep -oE "stack card $1 top=-?[0-9]+" | tail -1 | grep -oE -- '-?[0-9]+$'; }

# Taps the pill (the touch window over it) and waits for the stack.
s8_open_stack() {
  local PL PT PR PB
  read -r PL PT PR PB < <(itouch)
  [ -z "${PL:-}" ] && return 1
  S8X=$(((PL + PR) / 2))
  A shell input tap $S8X $(((PT + PB) / 2)); sleep 1.5
}

s8_stack() {
  local LST=com.gesturemate.app/com.gesturemate.app.island.IslandListener LST_WAS
  LST_WAS=$(A shell settings get secure enabled_notification_listeners | grep -c "island.IslandListener")
  # The song and the timer reach the island as notifications, through its listener.
  A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
  A shell cmd notification allow_listener $LST
  # On AC power the island shows a charging activity too, which would be a fourth card.
  A shell dumpsys battery unplug
  # An open stack closes after 6 s without a touch; each adb round trip here takes a second or more,
  # so the checks below would race it. They are about closing by drag, tap and Back: the longest wait.
  pref island_collapse_s --ei value 60
  on island_on; sleep 2
  A shell appwidget grantbind --package com.gesturemate.app
  pref island_widgets
  home; clear_log
  ibr --ez island_media true; ibr --ez island_timer true; ibr --es island_widget "$SW"; sleep 1.5
  local L MY WY i r
  if ! s8_open_stack; then
    result "tapping the island opens the stack" no "no touch window"
  else
    L=$(glog)
    [[ "$L" == *"stack open n=3"* ]] && r=ok || r=no
    result "tapping the island opens the stack" $r "$(grep -E 'stack (open|order)' <<< "$L" | tail -2 | tr '\n' ' ')"

    # Layout, top to bottom: the song's card sits above the widget's. The card tops come from
    # the cards' own layout (logged by the debug build); no tops means no stack was laid out.
    MY=$(s8_card_top MEDIA); WY=$(s8_card_top WIDGET)
    [[ -n "$MY" && -n "$WY" && $MY -lt $WY ]] && r=ok || r=no
    result "the stack lays the song's card out above the widget's" $r "song top=${MY:-none}, widget top=${WY:-none}"

    # An upward swipe that starts on the song card's title row (no button, slider or widget there:
    # those take the touch themselves) and that the list can't scroll closes it. The first swipes
    # may only scroll the list to its end. The card top is re-read: scrolling moves it.
    for i in 1 2 3; do
      MY=$(s8_card_top MEDIA)
      [ -z "$MY" ] && break
      A shell input swipe $S8X $((MY + $(dp 44))) $S8X $((MY + $(dp 44) - $(dp 160))) 250; sleep 1
      glog | grep -q "stack close drag" && break
    done
    L=$(glog)
    [[ "$L" == *"stack close drag"* ]] && r=ok || r=no
    result "an upward swipe the stack can't scroll closes it" $r "$(grep 'stack close' <<< "$L" | tail -1)"

    # A tap well below the stack closes it, and goes on to what is underneath.
    clear_log
    if s8_open_stack; then
      # Below the lowest card, with room for a tall widget card: 90% of the screen can be inside a
      # three-card stack.
      local LOW TY
      LOW=$(glog | grep -oE 'stack card [A-Z_]+ top=-?[0-9]+' | grep -oE -- '-?[0-9]+$' | sort -n | tail -1)
      TY=$((H * 90 / 100)); [ -n "$LOW" ] && [ $((LOW + $(dp 240))) -gt $TY ] && TY=$((LOW + $(dp 240)))
      [ $TY -gt $((H - $(dp 8))) ] && TY=$((H - $(dp 8)))
      A shell input tap $S8X $TY; sleep 1
      L=$(glog)
      [[ "$L" == *"stack close outside"* ]] && r=ok || r=no
      result "a tap below the stack closes it" $r "$(grep -E 'stack (open|close)' <<< "$L" | tail -2 | tr '\n' ' ')"
    else
      result "a tap below the stack closes it" no "no touch window"
    fi

    # Back closes it.
    clear_log
    if s8_open_stack; then
      A shell input keyevent KEYCODE_BACK; sleep 1
      L=$(glog)
      [[ "$L" == *"stack close back"* ]] && r=ok || r=no
      result "Back closes the stack" $r "$(grep -E 'stack (open|close)' <<< "$L" | tail -2 | tr '\n' ' ')"
    else
      result "Back closes the stack" no "no touch window"
    fi
  fi
  ibr --ez island_media false; ibr --ez island_timer false
  pref island_widgets
  pref island_on; pref island_collapse_s
  [ "$LST_WAS" -ge 1 ] || A shell cmd notification disallow_listener $LST
  A shell dumpsys battery reset
  home
}
