#!/bin/bash
# Stage 8, edge handles: touch and hold, then drag to move. Sourced by tools/gesture-checks.sh
# (helpers: A, pref, on, off, result, glog, clear_log, M, dp, home, awake). Needs EX, EY, W, H.
s8_edge() {
  local pos_file="shared_prefs/gesturemate_device.xml" before after L
  edge_pos() { A shell run-as com.gesturemate.app cat $pos_file | grep -o 'name="edge_right_position" value="[0-9]*"' | grep -o '[0-9]*"$' | tr -d '"'; }
  pref edge_right_position --ei value 500
  on edge_on; on edge_right_on; off edge_lock
  home; sleep 1
  before=$(edge_pos)

  # Lift and move: hold still, then drag down.
  clear_log
  M DOWN $EX $EY; sleep 0.8; M MOVE $EX $((EY + 300)); M MOVE $EX $((EY + 400)); M UP $EX $((EY + 400)); sleep 1
  L=$(glog); after=$(edge_pos)
  [[ "$L" == *"edge lift right"* && "$L" == *"edge drop right Save"* && "$before" != "$after" ]] && r=ok || r=no
  result "edge: hold then drag moves the handle" $r "$before -> $after | $(echo "$L" | grep "edge " | tail -2 | tr '\n' ' ')"
  pref edge_right_position --ei value 500   # restore

  # Lock on: the same gesture lifts nothing.
  on edge_lock; sleep 1; clear_log
  M DOWN $EX $EY; sleep 0.8; M MOVE $EX $((EY + 300)); M MOVE $EX $((EY + 400)); M UP $EX $((EY + 400)); sleep 1
  L=$(glog)
  [[ "$L" != *"edge lift"* ]] && r=ok || r=no
  result "edge: lock stops the lift" $r "$(echo "$L" | grep "edge " | tail -1)"
  off edge_lock; sleep 1

  # A quick swipe still runs its action.
  edge_swipe 0; L=$(glog)
  [[ "$L" != *"edge lift"* && "$L" == *"edge RIGHT"* ]] && r=ok || r=no
  result "edge: quick swipe still runs" $r "$(echo "$L" | grep "edge " | tail -1)"

  # Restore: a handle left on is a narrow touchable window that later checks could take for the button.
  pref edge_lock; pref edge_on; pref edge_right_on; pref edge_right_position
}
