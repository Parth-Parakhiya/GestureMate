# Stage 8, the island stack. Sourced by gesture-checks.sh after its island section; uses its A, ibr,
# itouch, glog, clear_log, home, dp and result. Needs a debug build and `appwidget grantbind`.
SW=${S8_WIDGET_1:-com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider}

s8_stack() {
  A shell appwidget grantbind --package com.gestura.app
  pref island_widgets
  home; clear_log
  ibr --ez island_media true; ibr --ez island_timer true; ibr --es island_widget "$SW"; sleep 1.5
  local PL PT PR PB L
  read -r PL PT PR PB < <(itouch)
  if [ -z "${PL:-}" ]; then
    result "tapping the island opens the stack" no "no touch window"
  else
    A shell input tap $(((PL + PR) / 2)) $(((PT + PB) / 2)); sleep 1.5
    L=$(glog)
    [[ "$L" == *"stack open n=3"* ]] && r=ok || r=no
    result "tapping the island opens the stack" $r "$(grep -E 'stack (open|order)' <<< "$L" | tail -2 | tr '\n' ' ')"

    # Top to bottom: the song's card above the widget's. The open stack holds focus, so the dump
    # reads its window; if this image's uiautomator still can't see it, the logged order stands in.
    A shell uiautomator dump /sdcard/stack.xml >/dev/null 2>&1
    local X MY WY
    X=$(A shell cat /sdcard/stack.xml 2>/dev/null | tr -d '\r')
    MY=$(grep -oE 'content-desc="Test song[^"]*"[^>]*bounds="\[[0-9]+,[0-9]+\]' <<< "$X" | head -1 | grep -oE '[0-9]+\]$' | tr -d ']')
    WY=$(grep -oE 'content-desc="Widget, [^"]*"[^>]*bounds="\[[0-9]+,[0-9]+\]' <<< "$X" | head -1 | grep -oE '[0-9]+\]$' | tr -d ']')
    if [[ -n "$MY" && -n "$WY" ]]; then
      [[ $MY -lt $WY ]] && r=ok || r=no
      result "the stack shows the song above the widget" $r "song y=$MY, widget y=$WY (uiautomator)"
    else
      local O
      O=$(glog | grep "stack order" | tail -1 | sed 's/.*stack order //')
      [[ "$O" == *MEDIA*WIDGET* ]] && r=ok || r=no
      result "the stack shows the song above the widget" $r "order '$O' (logged; uiautomator saw no stack)"
    fi
    A shell rm -f /sdcard/stack.xml

    # An upward swipe from the stack's bottom: once it can't scroll any further, it closes.
    local BY i
    BY=$(( PT + $(dp 260) ))
    for i in 1 2 3; do
      A shell input swipe $(((PL + PR) / 2)) $BY $(((PL + PR) / 2)) $((BY - $(dp 160))) 250; sleep 1
      glog | grep -q "stack close drag" && break
    done
    L=$(glog)
    [[ "$L" == *"stack close drag"* ]] && r=ok || r=no
    result "an upward swipe the stack can't scroll closes it" $r "$(grep 'stack close' <<< "$L" | tail -1)"
  fi
  ibr --ez island_media false; ibr --ez island_timer false
  pref island_widgets
  home
}
