#!/bin/bash
# Stage 9, tester recordings: the hidden "Record your gestures" page, reached by a long press on the
# "Report a problem" row in the More section at the bottom of the main (Home) page. Sourced by tools/gesture-checks.sh after its helpers (A, pref, on,
# result, glog, clear_log, ui, ui_has, ui_tap, home, torch_on, torch_off, far, CX, H), then s9_record
# is called.

# The centre of the first on-screen node with this exact text (scrolling down to find it): "x y".
s9_center() {
  local b x1 y1 x2 y2
  for _ in 1 2 3 4 5 6; do
    b=$(ui | tr '>' '\n' | grep -F "text=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
    if [ -n "$b" ]; then
      read -r x1 y1 x2 y2 <<<"$b"; echo "$(((x1 + x2) / 2)) $(((y1 + y2) / 2))"; return 0
    fi
    A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 35 / 100)) 300; sleep 1
  done
  return 1
}

# Recordings kept by the app, read through run-as (the debug build is debuggable).
s9_files() { A shell run-as com.gestura.app ls files/recordings 2>/dev/null | tr -d '\r' | grep '^gestura-.*\.csv$'; }
s9_rows() { A shell run-as com.gestura.app cat "files/recordings/$1" 2>/dev/null | tr -d '\r' | grep -vcE '^(#|segment,|$)'; }
# Deletes every recording; true when none is left. The command goes to the device as one string, so
# its own shell keeps '*.csv' for find (a glob on this side, or in "sh -c", was never expanded in the
# app's folder: old files survived). Then each listed file once more, in case find lacks -delete.
s9_clean() {
  local f
  A shell "run-as com.gestura.app find files/recordings -name '*.csv' -delete" >/dev/null 2>&1
  for f in $(s9_files); do A shell run-as com.gestura.app rm -f "files/recordings/$f" >/dev/null 2>&1; done
  [ -z "$(s9_files)" ]
}
# Polls the page for the running recording ("Recording… N seconds") for up to $1 seconds.
s9_wait_recording() {
  local end=$((SECONDS + $1))
  while :; do
    ui | grep -qF 'text="Recording…' && return 0
    [ $SECONDS -ge $end ] && return 1
    sleep 0.5
  done
}

s9_record() {
  local CLEAN=no
  s9_clean && CLEAN=yes
  result "s9 old recordings are deleted before the check" "$([ $CLEAN = yes ] && echo ok)" "still there: $(s9_files | tr '\n' ' ')"
  # A chop would turn the flashlight on if it ran its action: while recording it must not.
  on chop_on; pref chop_action --es value FLASHLIGHT
  far; torch_off

  # Home first, then hold "Report a problem" (its title, not its button: a tap on the button opens the
  # email/GitHub choice). input swipe with the same start and end is a long press.
  awake; A shell pm grant com.gestura.app android.permission.POST_NOTIFICATIONS 2>/dev/null
  A shell am start --activity-clear-task -n com.gestura.app/.MainActivity >/dev/null; sleep 6
  local XY T=no
  if XY=$(s9_center "Report a problem"); then
    read -r X Y <<<"$XY"
    A shell input swipe "$X" "$Y" "$X" "$Y" 1500; sleep 2.5
    ui_has "Record your gestures" && T=yes
  fi
  result "s9 holding Report a problem opens the recording page" "$([ $T = yes ] && echo ok)" "page: $(ui | tr '>' '\n' | grep -oE 'text="[^"]+"' | head -3 | tr '\n' ' ')"
  [ $T = yes ] || { home; pref chop_on; pref chop_action; return; }

  # A recording left from before opens the page ready to send, with no Start: delete it first.
  if ui_has "A recording is ready to send."; then
    ui_tap "Delete"; sleep 1
  fi

  # A plain tap on the button still opens the report choice (separate check, back to Home after).
  # (Covered by the existing Report a problem checks; not repeated here.)

  # Service must be on: the page disables Start otherwise.
  local OFF=no
  ui_has "Gestura is off. Turn it on in accessibility settings to record." && OFF=yes
  result "s9 the page does not say Gestura is off" "$([ $OFF = no ] && echo ok)" "service off notice shown: $OFF"

  # Start CHOP, make the service see a chop mid-recording (debug_fire takes the recording guard's real
  # path while a recording runs), record a few seconds, then leave the page.
  # The chop is fired only once the page shows the recording running: fired earlier, it would reach
  # the action before Start was handled, and the checks below would prove nothing.
  local S=no REC=no; clear_log
  ui_tap "Start" && S=yes
  [ $S = yes ] && s9_wait_recording 5 && REC=yes
  result "s9 Start begins the first segment" "$([ $S = yes ] && [ $REC = yes ] && echo ok)" "start tapped: $S, recording shown within 5 s: $REC"
  local N=no WHY_NOT="recording never showed after Start (start tapped: $S), so no chop was fired"
  if [ $REC = yes ]; then
    pref debug_fire --es value CHOP; sleep 1.5
    ui_has "Noticed: Chop chop" && N=yes
    WHY_NOT="noticed line: $N | $(glog | grep -E "debug fire|motion" | tail -2 | tr "\n" " ")"
  fi
  result "s9 the page shows the chop it noticed" "$([ $N = yes ] && echo ok)" "$WHY_NOT"
  sleep 3
  A shell input keyevent KEYCODE_BACK; sleep 2.5   # leaving the page stops the recording

  local F ROWS
  F=$(s9_files | tail -1)
  ROWS=$(s9_rows "$F")
  result "s9 a recording file exists with more than 100 rows" "$([ -n "$F" ] && [ "${ROWS:-0}" -gt 100 ] && echo ok)" "file=${F:-none} rows=${ROWS:-0}"
  local HDR
  HDR=$(A shell run-as com.gestura.app head -n 10 "files/recordings/$F" 2>/dev/null | tr -d '\r')
  result "s9 the file has its header and CHOP rows" "$(grep -q '^# device:' <<<"$HDR" && grep -q '^segment,type,t_ns,x,y,z' <<<"$HDR" && A shell run-as com.gestura.app grep -c '^CHOP,' "files/recordings/$F" | grep -qv '^0' && echo ok)" "header: $(tr '\n' '|' <<<"$HDR" | cut -c1-120)"

  # Leaving the page stopped it: no more rows arrive.
  local R1 R2
  R1=$(s9_rows "$F"); sleep 3; R2=$(s9_rows "$F")
  result "s9 recording stops when the page is left" "$([ "$R1" = "$R2" ] && echo ok)" "rows $R1 then $R2"

  # No action ran: the flashlight is off, and the log has no action line for the chop. Only meaningful
  # if the chop was fired while recording (REC=yes) and noticed.
  local TORCH=off ACTS
  torch_on && TORCH=on
  ACTS=$(glog | grep -c "action .* -> true")
  if [ $REC = yes ] && [ $N = yes ]; then
    result "s9 no action ran while recording (a chop was noticed, flashlight stayed off)" "$([ $TORCH = off ] && [ "$ACTS" = 0 ] && echo ok)" "torch $TORCH | $(glog | grep -E "action" | tail -1)"
  else
    result "s9 no action ran while recording (a chop was noticed, flashlight stayed off)" "" "not shown: recording shown $REC, chop noticed $N (torch $TORCH, action lines $ACTS)"
  fi

  # Put back.
  s9_clean
  torch_off; pref chop_action; pref chop_on; home
}
