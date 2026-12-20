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
s9_files() { A shell run-as com.gesturemate.app ls files/recordings 2>/dev/null | tr -d '\r' | grep '^gesturemate-.*\.csv$'; }
s9_rows() { A shell run-as com.gesturemate.app cat "files/recordings/$1" 2>/dev/null | tr -d '\r' | grep -vcE '^(#|segment,|$)'; }
# Deletes every recording; true when none is left. The command goes to the device as one string, so
# its own shell keeps '*.csv' for find (a glob on this side, or in "sh -c", was never expanded in the
# app's folder: old files survived). Then each listed file once more, in case find lacks -delete.
s9_clean() {
  local f
  A shell "run-as com.gesturemate.app find files/recordings -name '*.csv' -delete" >/dev/null 2>&1
  for f in $(s9_files); do A shell run-as com.gesturemate.app rm -f "files/recordings/$f" >/dev/null 2>&1; done
  [ -z "$(s9_files)" ]
}
# True once the newest recording file is growing (rows keep arriving), within $1 seconds. Read through
# run-as, never the screen: a uiautomator dump briefly suppresses every accessibility service, and the
# service going away ends the recording on purpose, so a screen read mid-recording would end it.
s9_growing() {
  local end=$((SECONDS + $1)) f r1 r2
  while [ $SECONDS -lt $end ]; do
    f=$(s9_files | tail -1)
    if [ -n "$f" ]; then
      r1=$(s9_rows "$f"); sleep 1; r2=$(s9_rows "$f")
      [ "${r2:-0}" -gt "${r1:-0}" ] && return 0
    else sleep 0.5; fi
  done
  return 1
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
  awake; A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
  A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
  local XY T=no
  if XY=$(s9_center "Report a problem"); then
    read -r X Y <<<"$XY"
    A shell input swipe "$X" "$Y" "$X" "$Y" 1500; sleep 1.5
    # A single screen read can come back empty (uiautomator fails now and then): look again for a few seconds.
    for _ in 1 2 3 4 5 6; do ui_has "Record your gestures" && { T=yes; break; }; sleep 1; done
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
  ui_has "GestureMate is off. Turn it on in accessibility settings to record." && OFF=yes
  result "s9 the page does not say GestureMate is off" "$([ $OFF = no ] && echo ok)" "service off notice shown: $OFF"

  # Start CHOP, fire a chop mid-recording (debug_fire takes the same path as a detected chop), then
  # leave the page. Nothing below reads the screen until the recording has ended (see s9_growing).
  local S=no REC=no FIRED=no; clear_log
  ui_tap "Start" && S=yes
  [ $S = yes ] && s9_growing 6 && REC=yes
  result "s9 Start begins the first segment" "$([ $REC = yes ] && echo ok)" "start tapped: $S, recording file growing: $REC"
  if [ $REC = yes ]; then
    pref debug_fire --es value CHOP; sleep 1.5
    s9_growing 4 && FIRED=yes
  fi
  result "s9 a chop mid-recording keeps the recording going" "$([ $FIRED = yes ] && echo ok)" "recording $REC, still growing after the chop: $FIRED"
  A shell input keyevent KEYCODE_BACK; sleep 2.5   # leaving the page stops the recording

  local F ROWS
  F=$(s9_files | tail -1)
  ROWS=$(s9_rows "$F")
  result "s9 a recording file exists with more than 100 rows" "$([ -n "$F" ] && [ "${ROWS:-0}" -gt 100 ] && echo ok)" "file=${F:-none} rows=${ROWS:-0}"
  local HDR
  HDR=$(A shell run-as com.gesturemate.app head -n 10 "files/recordings/$F" 2>/dev/null | tr -d '\r')
  result "s9 the file has its header and CHOP rows" "$(grep -q '^# device:' <<<"$HDR" && grep -q '^segment,type,t_ns,x,y,z' <<<"$HDR" && A shell run-as com.gesturemate.app grep -c '^CHOP,' "files/recordings/$F" | grep -qv '^0' && echo ok)" "header: $(tr '\n' '|' <<<"$HDR" | cut -c1-120)"

  # Leaving the page stopped it: no more rows arrive.
  local R1 R2
  R1=$(s9_rows "$F"); sleep 3; R2=$(s9_rows "$F")
  result "s9 recording stops when the page is left" "$([ -n "$F" ] && [ "$R1" = "$R2" ] && echo ok)" "rows $R1 then $R2"

  # No action ran while recording: the flashlight is off and the log has no action line.
  local TORCH=off ACTS
  torch_on && TORCH=on
  ACTS=$(glog | grep -c "action .* -> true")
  result "s9 no action ran while recording (flashlight stayed off)" "$([ $FIRED = yes ] && [ $TORCH = off ] && [ "$ACTS" = 0 ] && echo ok)" "chop fired while recording: $FIRED | torch $TORCH | action lines $ACTS"

  # Control: the same chop once the recording is over does run its action, so the one above really
  # reached the service (and actions are back after recording).
  local AFTER=off
  pref debug_fire --es value CHOP; sleep 2
  torch_on && AFTER=on
  result "s9 after recording, a chop runs its action again" "$([ $AFTER = on ] && echo ok)" "torch $AFTER | $(glog | grep -E "action" | tail -1)"

  # Put back.
  s9_clean
  torch_off; pref chop_action; pref chop_on; home
}
