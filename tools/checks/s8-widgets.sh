# Stage 8, several island widgets. Sourced by gesture-checks.sh; uses its A, pref, ibr and result.
# Needs a debug build and `appwidget grantbind`. The providers can be swapped for others on the image.
W1=${S8_WIDGET_1:-com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider}
W2=${S8_WIDGET_2:-com.google.android.calendar/com.android.calendar.widget.CalendarAppWidgetProvider}

s8_widget_entries() { A shell run-as com.gesturemate.app cat shared_prefs/gesturemate_device.xml 2>/dev/null | tr -d '\r' | grep -oE 'name="island_widgets">[^<]*' | sed 's/.*>//'; }

s8_widgets() {
  A shell appwidget grantbind --package com.gesturemate.app
  pref island_widgets
  ibr --es island_widget "$W1"
  ibr --es island_widget "$W2"
  local E N ID
  E=$(s8_widget_entries); N=$(grep -o ':' <<< "$E" | grep -c .)
  [[ "$N" = 2 ]] && r=ok || r=no
  result "two widgets bound: island_widgets has two entries" $r "island_widgets=$E"
  ID=${E%%:*}
  ibr --es key debug_widget_remove --ei value "$ID"
  E=$(s8_widget_entries); N=$(grep -o ':' <<< "$E" | grep -c .)
  [[ "$N" = 1 && "$E" != "$ID:"* ]] && r=ok || r=no
  result "removing one widget leaves the other" $r "island_widgets=$E"
  pref island_widgets
}
