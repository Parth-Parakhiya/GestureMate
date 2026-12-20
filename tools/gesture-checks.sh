#!/bin/bash
# On-device checks for every gesture and feature beyond the double-tap core.
# Runs against an emulator that is already booted, with the debug build installed
# and the accessibility service on (tools/emulator-test.sh does that, then calls this).
#
#   SERIAL=emulator-5600 ADB=/path/to/adb tools/gesture-checks.sh
#
# Fast motion (chop, twist, back tap, shake) can't be produced by an emulator, so
# those are checked from detection onwards: the debug build's "debug_fire" setting
# makes the service act as if the gesture was detected. Detection itself is covered
# by MotionRealisticTest and by traces recorded on real phones.
set -u
SERIAL=${SERIAL:?set SERIAL}
ADB=${ADB:?set ADB}
export MSYS_NO_PATHCONV=1
FAILED=0
A() {
  # Retry if the adb server drops out mid-run (it can be restarted by other tools on the PC).
  local out rc
  for _ in 1 2 3; do
    out=$("$ADB" -s "$SERIAL" "$@" 2>&1); rc=$?
    if [[ "$out" == *"cannot connect to daemon"* || "$out" == *"daemon not running"* || "$out" == *"device offline"* ]]; then
      sleep 2; "$ADB" start-server >/dev/null 2>&1; continue
    fi
    [ -n "$out" ] && printf '%s\n' "$out"
    return $rc
  done
  return 1
}
pref() { A shell am broadcast -n com.gesturemate.app/com.gesturemate.app.DebugPrefsReceiver --es key "$1" "${@:2}" >/dev/null; sleep 0.4; }
on()  { pref "$1" --ez value true; }
off() { pref "$1" --ez value false; }
# Do Not Disturb off for real: "set_dnd off" ends a manual one but not GestureMate's own rule (Android
# 15+), and writing zen_mode only hides it. The debug receiver ends GestureMate's rule the way it was set.
dnd_off() {
  A shell cmd notification set_dnd off >/dev/null
  A shell am broadcast -n com.gesturemate.app/com.gesturemate.app.DebugPrefsReceiver --ez dnd_off true >/dev/null; sleep 1
}
result() { if [ "$2" = ok ]; then echo "PASS  $1"; else echo "FAIL  $1   [$3]"; FAILED=$((FAILED + 1)); fi; }
# Keys that belong to this phone (Prefs.DEVICE_KEYS and app shortcuts): never in the backed-up file.
DEVICE_KEYS_RE='name="(bubble_y|bubble_side|bubble_tucked|bubble_hidden_until|edge_left_position|edge_right_position|island_widgets|island_widget_id|island_widget_pkg|motion_awake_ok|awake_budget_day|awake_budget_ms|app_shortcut_[^"]*)"'
glog()   { A logcat -d -s GestureMate | cut -c32-; }
clear_log() { A logcat -c; }
focus()  { A shell dumpsys window | grep -oE "mCurrentFocus=[^}]+" | head -1; }
wake()   { A shell dumpsys power | grep -E "^  mWakefulness=" | tr -d ' \r' | sed 's/mWakefulness=//'; }
awake()  {
  [ "$(wake)" = Awake ] || { A shell input keyevent KEYCODE_WAKEUP; sleep 1.5; }
  A shell wm dismiss-keyguard; sleep 1
}
home()   { awake; A shell input keyevent KEYCODE_HOME; sleep 1.5; }
collapse() { A shell cmd statusbar collapse; sleep 1; }
# Frames ("l t r b") of GestureMate's touchable overlay windows. A window can reach past the screen's
# edge (the floating button tucked into it), so its left or top can be negative.
frames() { A shell dumpsys input | grep "com.gesturemate.app, id" | grep -v "NOT_TOUCHABLE" | grep -oE "frame=\[-?[0-9]+,-?[0-9]+\]\[-?[0-9]+,-?[0-9]+\]" | tr -c -- '-0-9\n' ' '; }
# The shortcuts panel is GestureMate's only full-screen touchable window.
fullscreen() { frames | awk -v w=$W -v h=$H '$1 == 0 && $2 == 0 && $3 == w && $4 == h' | wc -l | tr -d ' '; }
# The camera service lists flashlight changes newest first.
torch_on()  { A shell dumpsys media.camera | grep -E "Torch for camera id [0-9]+ turned (on|off)" | head -1 | grep -q "turned on"; }
# A check that toggles the flashlight can leave it on (a key hold that comes out short is just a
# volume press): turn it off so the next checks start from a dark flashlight. A chop can be ignored
# (one right after another is), so check and try again: a flashlight left on keeps the island busy.
torch_off() { for _ in 1 2 3; do torch_on || return 0; pref debug_fire --es value CHOP; sleep 2; done; true; }
M() { A shell input motionevent "$@"; }
sensor() { A emu sensor set "$@" >/dev/null; }
upright()  { sensor acceleration 0:9.81:0; }
facedown() { sensor acceleration 0:0:-9.81; }
far()  { sensor proximity 5; }
near() { sensor proximity 0; }

read -r W H < <(A shell wm size | tail -1 | sed 's/.*: //; s/x/ /' | tr -d '\r')
CX=$((W / 2)); SB=$((H / 70))
DENSITY=$(A shell wm density | tail -1 | grep -oE '[0-9]+$' | tr -d '\r')
dp() { echo $(( $1 * DENSITY / 160 )); }

A shell locksettings set-disabled false >/dev/null
# An earlier run can leave GestureMate's Do Not Disturb on (it outlives pm clear): start from off.
A shell cmd notification allow_dnd com.gesturemate.app; dnd_off
A shell settings put secure lock_screen_lock_after_timeout 0
upright; far
collapse; home

# ---- triple tap ------------------------------------------------------------------
pref triple_action --es value NOTIFICATIONS
home; clear_log
A shell "input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100))"; sleep 2
L=$(glog); F=$(focus)
[[ "$L" == *"run NOTIFICATIONS on HOME -> true"* && "$F" == *NotificationShade* ]] && r=ok || r=no
result "home triple-tap runs its own action" $r "$F | $(echo "$L" | grep run | tail -1)"
collapse
home; clear_log
A shell "input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100))"; sleep 2
L=$(glog); [[ "$L" == *"run LOCK on HOME -> true"* ]] && r=ok || r=no
result "double-tap still locks with triple-tap set" $r "$(echo "$L" | grep run | tail -1)"
pref triple_action

# ---- edge handles ------------------------------------------------------------------
on edge_on; on edge_right_on; off edge_left_on
pref edge_right_position --ei value 500; pref edge_right_length_dp --ei value 200
awake; A shell am start -n com.android.settings/.Settings >/dev/null; sleep 2
A shell am start -a android.settings.DISPLAY_SETTINGS >/dev/null; sleep 2
EY=$((H / 2)); EX=$((W - 3)); IN=$((W - $(dp 120)))
edge_swipe() { clear_log; A shell input swipe $EX $EY $IN $(( EY + $1 )) 180; sleep 1.5; }

# A cold emulator can take a moment to add the handle: wait for its window on the right edge.
for _ in $(seq 1 10); do frames | awk -v w=$W '$3 == w && $1 > w / 2' | grep -q . && break; sleep 0.5; done
F0=$(focus); edge_swipe 0; F1=$(focus); L=$(glog)
[[ "$L" == *"edge RIGHT SWIPE_IN -> BACK"* && "$F1" != "$F0" ]] && r=ok || r=no
result "edge swipe in goes back" $r "$F0 -> $F1 | $(echo "$L" | grep edge | tail -1)"

# A quick flick can lift at its first point past the threshold, with no move event out there
# ("input swipe" on a slow emulator does just that): the lift itself counts.
A shell am start -a android.settings.DISPLAY_SETTINGS >/dev/null; sleep 2
clear_log; F0=$(focus)
A shell "input motionevent DOWN $EX $EY; input motionevent UP $IN $EY"; sleep 1.5
F1=$(focus); L=$(glog)
[[ "$L" == *"edge RIGHT SWIPE_IN -> BACK"* && "$F1" != "$F0" ]] && r=ok || r=no
result "a flick with no move events still goes back" $r "$F0 -> $F1 | $(echo "$L" | grep edge | tail -1)"

# Like Android's back arrow: in far enough, then back toward the edge (32 dp or more), lets it go.
clear_log; F0=$(focus)
A shell "input motionevent DOWN $EX $EY; input motionevent MOVE $((W - $(dp 30))) $EY; input motionevent MOVE $((W - $(dp 120))) $EY;
  input motionevent MOVE $((W - $(dp 60))) $EY; input motionevent UP $((W - $(dp 60))) $EY"; sleep 1.5
F1=$(focus); L=$(glog)
[[ "$L" != *"edge RIGHT SWIPE_IN"* && "$F1" == "$F0" ]] && r=ok || r=no
result "a swipe pulled back toward the edge runs nothing" $r "$F0 -> $F1 | $(echo "$L" | grep edge | tail -1)"

edge_swipe -$(dp 110); F=$(focus); L=$(glog)
[[ "$L" == *"SWIPE_IN_UP -> HOME"* && "$F" == *Launcher* ]] && r=ok || r=no
result "edge swipe in and up goes home" $r "$F | $(echo "$L" | grep edge | tail -1)"

edge_swipe $(dp 110); F=$(focus); L=$(glog)
[[ "$L" == *"SWIPE_IN_DOWN -> NOTIFICATIONS"* && "$F" == *NotificationShade* ]] && r=ok || r=no
result "edge swipe in and down opens notifications" $r "$F | $(echo "$L" | grep edge | tail -1)"
collapse

home; clear_log
M DOWN $EX $EY; M MOVE $((W - $(dp 30))) $EY; M MOVE $((W - $(dp 60))) $EY; sleep 1; M UP $((W - $(dp 60))) $EY; sleep 1.5
L=$(glog); [[ "$L" == *"SWIPE_IN_HOLD -> SHORTCUTS_PANEL"* && $(fullscreen) = 1 ]] && r=ok || r=no
result "edge swipe and hold opens the shortcuts panel" $r "$(fullscreen) panel windows | $(echo "$L" | grep edge | tail -1)"
# The run's first panel: its Recent icons aren't decoded yet, so this is when they'd load.
[[ "$L" != *"icon on main"* ]] && r=ok || r=no
result "the panel opens without loading icons on the main thread" $r "$(echo "$L" | grep -c 'icon on main') on main"
echo "  $(echo "$L" | grep "first frame panel" | tail -1)"
A shell input tap $CX $((H * 95 / 100)); sleep 1.5
[ "$(fullscreen)" = 0 ] && r=ok || r=no
result "tapping outside closes the shortcuts panel" $r "$(fullscreen) panel windows"

# The panel stays on screen hidden between uses: it must take no touches or keys while it waits.
double_tap() { A shell "input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100))"; sleep 2; }
# The ready panel: GestureMate's full-screen window, hidden (GONE) and with no surface, so it costs no
# buffer and isn't composited while it waits.
ready_panel() { A shell dumpsys window windows | awk '/Window #/ {g = /com.gesturemate.app/; f = 0; v = 0}
  g && /fillxfill/ {f = 1} g && /mViewVisibility=0x8/ {v = 1} g && f && v && /mHasSurface=false/ {n++} END {print n + 0}'; }
RP=$(ready_panel); FS=$(fullscreen)
home; double_tap; W1=$(wake); awake
A shell am start -a android.settings.DISPLAY_SETTINGS >/dev/null; sleep 2
F0=$(focus); A shell input keyevent KEYCODE_BACK; sleep 1.5; F1=$(focus)
home; clear_log
for _ in $(seq 1 10); do
  M DOWN $EX $EY; M MOVE $((W - $(dp 30))) $EY; M MOVE $((W - $(dp 60))) $EY; sleep 1; M UP $((W - $(dp 60))) $EY; sleep 1.2
  A shell input keyevent KEYCODE_BACK; sleep 1
done
N=$(glog | grep -c "SWIPE_IN_HOLD -> SHORTCUTS_PANEL"); FS2=$(fullscreen)
[[ "$RP" -ge 1 && "$FS" = 0 && "$W1" != Awake && "$F1" != "$F0" && "$N" = 10 && "$FS2" = 0 ]] && r=ok || r=no
result "a ready panel takes no touches and Back still works" $r "ready $RP, touchable $FS, after double-tap $W1, Back $F0 -> $F1, opened $N/10, touchable after $FS2"
home

# ---- the edge strip ------------------------------------------------------------------
# uiautomator can't see accessibility overlays: the debug build logs where it put the strip.
strip_at() { glog | grep "panel strip" | tail -1 | sed 's/.*panel strip //'; }
hold_open() { M DOWN $EX $EY; M MOVE $((W - $(dp 30))) $EY; M MOVE $((W - $(dp 60))) $EY; sleep 1; M UP $((W - $(dp 60))) $EY; sleep 1.5; }
pref panel_style --es value STRIP; pref panel_items --es value "'a:DO_NOT_DISTURB|a:CAMERA'"
A shell cmd notification allow_dnd com.gesturemate.app   # the DND toggle needs it on a fresh image
dnd_off
A shell am start -a android.settings.SETTINGS >/dev/null; sleep 2; F0=$(focus); clear_log
hold_open
read -r PL PT PR PB < <(strip_at)
[[ -n "${PL:-}" && $(fullscreen) = 1 && $((PR - PL)) -le $(dp 200) && $((W - PR)) -le $(dp 12) && $PL -gt $((W / 2)) ]] && r=ok || r=no
result "edge strip opens against the right edge" $r "strip ${PL:-none} ${PT:-} ${PR:-} ${PB:-} on ${W}x${H}"
# Do Not Disturb is the first toggle: 8 dp padding, then a 72 dp cell with its 52 dp circle 6 dp down.
# Starts from a real off (dnd_off ends GestureMate's own rule too): the first tap turns it on, the second off.
zen() { A shell settings get global zen_mode | tr -d '\r'; }
Z1=none; Z2=none
if [ -n "${PL:-}" ]; then
  A shell input tap $((PL + $(dp 44))) $((PT + $(dp 40))); sleep 1.5; Z1=$(zen)
  A shell input tap $((PL + $(dp 44))) $((PT + $(dp 40))); sleep 1.5; Z2=$(zen)
fi
[[ "$Z1" != 0 && "$Z1" != none && "$Z2" = 0 ]] && r=ok || r=no
result "a toggle in the edge strip flips it on and off" $r "zen $Z1 then $Z2"
A shell input tap $((W / 4)) $((H / 2)); sleep 1.5
F1=$(focus)
[[ "$(fullscreen)" = 0 && "$F1" == "$F0" ]] && r=ok || r=no
result "tapping outside closes the edge strip, and the tap goes no further" $r "$(fullscreen) panel | $F0 -> $F1"
pref panel_style --es value CARD; clear_log
hold_open
[[ "$(fullscreen)" = 1 && -z "$(strip_at)" ]] && r=ok || r=no
result "card style still opens the card" $r "$(fullscreen) panel windows, strip '$(strip_at)'"
A shell input keyevent KEYCODE_BACK; sleep 1; pref panel_style; pref panel_items
# Long-press Wi-Fi (the first toggle: 12 dp padding, a 36 dp title row, 4 dp, then a 64 dp pill).
pref panel_items --es value "'a:WIFI|a:CAMERA'"; clear_log
hold_open
read -r CL CT CR CB < <(glog | grep "panel card" | tail -1 | sed 's/.*panel card //')
if [ -n "${CL:-}" ]; then
  X=$((CL + $(dp 48))); Y=$((CT + $(dp 84))); A shell input swipe $X $Y $X $Y 700; sleep 2
fi
F=$(focus)
[[ "$F" == *[Ww]ifi* && "$(fullscreen)" = 0 ]] && r=ok || r=no
result "long-press Wi-Fi in the panel opens Wi-Fi settings" $r "card ${CL:-none} ${CT:-} | $F"
home; pref panel_items

home; A shell input keyevent KEYCODE_SLEEP; sleep 2; A shell input keyevent KEYCODE_WAKEUP; sleep 2.5
A shell dumpsys window | grep -q "isKeyguardShowing=true" || echo "  (no lock screen showed)"
N=$(frames | awk -v w=$W '$3 == w' | wc -l)
[ "$N" = 0 ] && r=ok || r=no
result "edge handles hidden on the lock screen" $r "$N handle windows"
off edge_on


ran() { glog | grep -c "action $1 -> true"; }
# The floating button: GestureMate's touchable window that isn't a 1-px strip, a handle or the panel. It
# is square; an edge handle is many times taller than it is wide.
bubble() { frames | awk -v w=$W -v h=$H '$3 - $1 > 2 && $3 - $1 < w / 3 && $4 - $2 < h / 3 && $4 - $2 < 2 * ($3 - $1)'; }

# ---- floating button ---------------------------------------------------------------
on bubble_on; home; sleep 1
read -r BL BT BR BB < <(bubble | head -1)
if [ -z "${BL:-}" ]; then
  result "floating button shows" no "no window"
else
  BX=$(((BL + BR) / 2)); BY=$(((BT + BB) / 2))
  clear_log; A shell input tap $BX $BY; sleep 1.5
  [[ $(ran SHORTCUTS_PANEL) -ge 1 && $(fullscreen) = 1 ]] && r=ok || r=no
  result "floating button tap opens the shortcuts panel" $r "$(fullscreen) panel | $(glog | grep action | tail -1)"
  A shell input tap $CX $((H * 95 / 100)); sleep 1.5
  clear_log; A shell "input tap $BX $BY; input tap $BX $BY"; sleep 2
  [[ $(ran LOCK) -ge 1 && "$(wake)" != Awake ]] && r=ok || r=no
  result "floating button double-tap locks" $r "$(wake) | $(glog | grep action | tail -1)"
  home; sleep 1
  M DOWN $BX $BY; M MOVE $BX $((BY - 100)); M MOVE $((W / 3)) $((H / 4)); M MOVE $((W / 4)) $((H / 4)); M UP $((W / 4)) $((H / 4)); sleep 1.5
  read -r NL NT NR NB < <(bubble | head -1)
  [[ -n "${NL:-}" && "$NL" -lt $((W / 2)) && "$NT" -lt "$BT" ]] && r=ok || r=no
  result "floating button can be dragged and snaps to an edge" $r "$BL,$BT -> ${NL:-?},${NT:-?}"
  # Where it was dropped belongs to this phone's screen: saved in the file backups leave out.
  DEV=$(A shell run-as com.gesturemate.app cat shared_prefs/gesturemate_device.xml 2>/dev/null)
  SET=$(A shell run-as com.gesturemate.app cat shared_prefs/gesturemate.xml 2>/dev/null)
  [[ "$DEV" == *bubble_y* ]] && ! grep -qE "$DEVICE_KEYS_RE" <<< "$SET" && r=ok || r=no
  result "phone-specific values stay out of the backed-up file" $r "device: $(grep -c . <<< "$DEV") lines, settings has: $(grep -oE "$DEVICE_KEYS_RE" <<< "$SET" | tr '\n' ' ')"
fi
off bubble_on; pref bubble_side; pref bubble_y

# ---- slide on the status bar for brightness ----------------------------------------
A shell appops set com.gesturemate.app WRITE_SETTINGS allow
A shell settings put system screen_brightness_mode 0
A shell settings put system screen_brightness 40
on brightness_slide_on
awake; A shell am start -n com.android.settings/.Settings >/dev/null; sleep 2.5
A shell input swipe $((W * 15 / 100)) $SB $((W * 85 / 100)) $SB 1200; sleep 1.5
UPB=$(A shell settings get system screen_brightness | tr -d '\r')
A shell input swipe $((W * 85 / 100)) $SB $((W * 20 / 100)) $SB 1200; sleep 1.5
DOWNB=$(A shell settings get system screen_brightness | tr -d '\r')
F=$(focus)
[[ "$UPB" -gt 40 && "$DOWNB" -lt "$UPB" && "$F" != *NotificationShade* ]] && r=ok || r=no
result "slide along the status bar changes brightness" $r "40 -> $UPB -> $DOWNB | $F"
collapse; off brightness_slide_on

# ---- press a volume key twice --------------------------------------------------------
# A real key press is needed: "input keyevent" bypasses accessibility key filtering.
# Root, confirmed by user id (adbd restarts, so give it a moment).
rooted() { [ "$(A shell id -u 2>/dev/null | tr -d '\r')" = 0 ]; }
for _ in 1 2 3; do rooted && break; A root >/dev/null 2>&1; sleep 3; A wait-for-device; done
if rooted; then
  DEV=$(A shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ {d=$4; n=""} /name:/ {n=$0} /KEY_VOLUMEUP/ && n !~ /touch/ {print d; exit}')
  key() { A shell "sendevent $DEV 1 $1 1; sendevent $DEV 0 0 0; sleep $2; sendevent $DEV 1 $1 0; sendevent $DEV 0 0 0"; sleep 1.5; }
  # $2 quick presses of key $1, about 100 ms apart, in one shell call so adb's own delay can't space them out.
  # Each press is one prewritten down-and-up written in one go: four sendevent processes per press
  # took 330 ms on a slow emulator, past the 300 ms double-press window.
  for k in 114 115; do
    python - "$k" <<'PY' >/dev/null
import struct, sys
k = int(sys.argv[1])
def ev(t, c, v): return struct.pack('<qqHHi', 0, 0, t, c, v)
open('vk_%d.bin' % k, 'wb').write(ev(1, k, 1) + ev(0, 0, 0) + ev(1, k, 0) + ev(0, 0, 0))
PY
    A push "vk_$k.bin" "/data/local/tmp/vk_$k.bin" >/dev/null; rm -f "vk_$k.bin"
  done
  presses() {
    local c="" i
    for i in $(seq "$2"); do c="$c cat /data/local/tmp/vk_$1.bin > $DEV; sleep 0.05;"; done
    A shell "$c"; sleep 1.5
  }
  vol() { A shell cmd media_session volume --stream 3 --get 2>/dev/null | grep -oE "volume is [0-9]+" | grep -oE "[0-9]+"; }
  setvol() { A shell cmd media_session volume --stream 3 --set "$1" >/dev/null 2>&1; sleep 4; }  # and let the panel close
  on volume_on; home; sleep 1
  setvol 5; clear_log; presses 115 2; V=$(vol)
  [[ $(ran FLASHLIGHT) -ge 1 && "$V" = 5 ]] && r=ok || r=no
  result "pressing volume up twice runs its action and leaves the volume" $r "volume $V | $(glog | grep action | tail -1)"
  presses 115 2  # flashlight back off
  torch_off
  # With nothing playing, Android only brings its panel up for presses that come this quickly,
  # so the volume itself may not move here; the island variant below counts the steps.
  setvol 5; clear_log; presses 115 3; V=$(vol)
  [[ $(glog | grep -c "action ") = 0 && "$V" -ge 5 ]] && r=ok || r=no
  result "three quick presses run nothing" $r "5 -> $V | $(glog | grep -E 'action|volume (press|settle)' | tail -4 | tr '
' ';')"
  setvol 5; clear_log; key 115 1.5; V=$(vol)   # 1.5 s: a freshly booted emulator can be slow to repeat
  [[ $(glog | grep -c "action ") = 0 && "$V" -ge 7 ]] && r=ok || r=no
  result "holding volume up is Android's fast volume" $r "5 -> $V | $(glog | grep action | tail -1)"
  clear_log; presses 114 2
  [[ $(glog | grep -c "action ") = 0 ]] && r=ok || r=no
  result "volume down with no double action is left alone" $r "$(glog | grep action | tail -1)"
  off volume_on
  # Volume in the island: the first press already changes media volume (no Android panel to
  # bring up first), the island shows the level, and holding the key keeps stepping.
  on island_on; on island_volume; home; sleep 1
  A shell cmd media_session volume --stream 3 --set 3 >/dev/null 2>&1; sleep 4
  # The level only stays up briefly, so look for it in the same shell call as the press.
  V0=$(vol)
  T=$(A shell "sendevent $DEV 1 115 1; sendevent $DEV 0 0 0; sleep 0.08; sendevent $DEV 1 115 0; sendevent $DEV 0 0 0; sleep 0.5; dumpsys input" |
    grep "GestureMateIslandTouch" | grep -oE "frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1)
  sleep 1.5; V1=$(vol)
  [[ -n "$V0" && "$V1" = $((V0 + 1)) && -n "$T" ]] && r=ok || r=no
  result "volume in the island: one press, one step, level shown" $r "$V0 -> $V1, touch '$T'"
  key 115 1.5; V2=$(vol)   # 1.5 s: a freshly booted emulator can be slow to repeat
  [[ -n "$V2" && "$V2" -ge $((V1 + 3)) ]] && r=ok || r=no
  result "volume in the island: holding the key ramps" $r "$V1 -> $V2"
  # Pressing twice with the island showing the level: the first press's step is put back.
  on volume_on; setvol 5; clear_log; presses 115 2; V=$(vol)
  [[ $(ran FLASHLIGHT) -ge 1 && "$V" = 5 ]] && r=ok || r=no
  result "volume in the island: pressing twice runs the action and the level goes back" $r "volume $V | $(glog | grep -E 'action|volume (press|settle)' | tail -4 | tr '
' ';')"
  presses 115 2; torch_off
  setvol 5; clear_log; presses 115 3; V=$(vol)
  [[ $(glog | grep -c "action ") = 0 && "$V" = 8 ]] && r=ok || r=no
  result "volume in the island: three quick presses are three steps and run nothing" $r "5 -> $V | $(glog | grep -E 'action|volume (press|settle)' | tail -4 | tr '
' ';')"
  off volume_on
  # The volume card: a tap on the level pill opens it (the pill only stays 1.8 s, so the phone's
  # shell reads its frame and taps). Ring up first for a known mode, the chip to Vibrate, then Ring
  # up again: Android goes back to Ring a moment later and the open card's chip follows.
  sleep 3
  # The mode apps see (and the chip steps from): Android's own setting can still say Vibrate while
  # apps see Silent. 2 Ring, 1 Vibrate, 0 Silent.
  rmode() { A shell dumpsys audio | grep -m1 "mode (external)" | grep -oE "NORMAL|VIBRATE|SILENT" | sed 's/NORMAL/2/; s/VIBRATE/1/; s/SILENT/0/'; }
  # A known start: Do Not Disturb off (the shade check's taps can land on its Quick Settings tile)
  # and the ringer on. Changing either shows an island alert, so let that go before the card opens.
  if [[ "$(A shell settings get global zen_mode | tr -d '\r')" != 0 || "$(rmode)" != 2 ]]; then
    dnd_off; A shell cmd audio set-ringer-mode NORMAL >/dev/null; sleep 4.5
  fi
  rvol() { A shell cmd media_session volume --stream 2 --get 2>/dev/null | grep -oE "volume is [0-9]+" | grep -oE "[0-9]+"; }
  C=$(A shell "sendevent $DEV 1 115 1; sendevent $DEV 0 0 0; sleep 0.08; sendevent $DEV 1 115 0; sendevent $DEV 0 0 0; sleep 1.1;
    set -- \$(dumpsys input | grep GestureMateIslandTouch | grep -oE 'frame=[^ ]*' | grep -oE '[0-9]+');
    input tap \$((\$1 + $(dp 40))) \$(((\$2 + \$4) / 2)); sleep 0.8; P=;
    for i in 1 2 3 4 5 6 7 8 9 10; do
      F=\$(dumpsys input | grep GestureMateIslandTouch | grep -oE 'frame=[^ ]*' | head -1);
      [ -n \"\$F\" ] && [ \"\$F\" = \"\$P\" ] && break; P=\$F; sleep 0.4;
    done; echo \$F" | grep -oE '[0-9]+' | tr '\n' ' ')
  read -r CL CT CR CB <<<"$C"
  if [[ -n "$CB" && $((CB - CT)) -gt $(dp 150) ]]; then
    ring_up() { A shell input swipe $((CL + $(dp 132))) $((CT + $(dp 104))) $((CR - $(dp 25))) $((CT + $(dp 104))) 400; sleep 1.2; }
    ring_up; M0=$(rmode)
    A shell input tap $((CL + $(dp 63))) $((CT + $(dp 198))); sleep 1; M1=$(rmode)
    clear_log; ring_up; M2=$(rmode); R2=$(rvol)
    LAST=$(glog | tr -d '\r' | grep "island volume ringer" | tail -1 | grep -oE "[0-9]+$")
    # Straight after that drag, the chip goes on from Ring (never from the Vibrate it was drawn with).
    A shell input tap $((CL + $(dp 63))) $((CT + $(dp 198))); sleep 1; M3=$(rmode)
    ring_up
    [[ "$M0" = 2 && "$M1" = 1 && "$M2" = 2 && "$R2" -gt 0 && "$LAST" = 2 && "$M3" = 1 ]] && r=ok || r=no
    result "volume card: ring slider and ringer chip, chip follows" $r "modes $M0 -> $M1 -> $M2 -> $M3, ring $R2, card ringer $LAST, zen $(A shell settings get global zen_mode | tr -d '\r')"
  else
    result "volume card: ring slider and ringer chip, chip follows" no "card frame '$C'"
  fi
  pref island_volume; off island_on
else
  echo "SKIP  volume key checks   [no root on this device]"
fi

# ---- flip to silence ----------------------------------------------------------------
A shell cmd notification allow_dnd com.gesturemate.app
dnd_off
on flip_on; home; sleep 1
facedown; sleep 4
Z1=$(A shell settings get global zen_mode | tr -d '\r')
upright; sleep 3
Z2=$(A shell settings get global zen_mode | tr -d '\r')
[[ "$Z1" != 0 && "$Z2" = 0 ]] && r=ok || r=no
result "flip face down turns on Do Not Disturb, face up turns it off" $r "zen $Z1 then $Z2"
# The flip page's live tester takes flips only while the page is on screen: after Home, a flip
# silences the phone again.
A shell am start -n com.gesturemate.app/com.gesturemate.app.MainActivity --es com.gesturemate.app.FEATURE FLIP >/dev/null; sleep 2
home; dnd_off
facedown; sleep 4
Z1=$(A shell settings get global zen_mode | tr -d '\r')
upright; sleep 3
[[ "$Z1" != 0 ]] && r=ok || r=no
result "leaving the tester with Home gives flip back" $r "zen $Z1"
dnd_off
# The flip's quiet mode is undone even if GestureMate was killed while the phone lay face down:
# Android starts the service again and it finds what the flip turned on.
if rooted; then
  home; facedown; sleep 4
  Z1=$(A shell settings get global zen_mode | tr -d '\r')
  A shell 'kill -9 $(pidof com.gesturemate.app)'; sleep 1
  upright; sleep 10
  Z2=$(A shell settings get global zen_mode | tr -d '\r')
  [[ "$Z1" != 0 && "$Z2" = 0 ]] && r=ok || r=no
  result "flip to silence comes back after GestureMate restarts" $r "zen $Z1 then $Z2, $(glog | grep -c 'after a restart') restore lines"
  dnd_off
else
  echo "SKIP  flip to silence comes back after GestureMate restarts   [needs root to kill the app]"
fi
off flip_on

# ---- put away to lock --------------------------------------------------------------
on put_away_on; on put_away_face_down; off put_away_pocket
home; sleep 1; facedown; sleep 4.5
S=$(wake); upright
[[ "$S" != Awake ]] && r=ok || r=no
result "put away face down locks" $r "$S"
off put_away_face_down; on put_away_pocket
# Held to read (tilted back 40°), then turned upside down into a pocket.
home; sensor acceleration 0:7.5:6.3; sleep 2; sensor acceleration 0:-9.81:0; near; sleep 4
S=$(wake); far; upright
[[ "$S" != Awake ]] && r=ok || r=no
result "put away in a pocket locks" $r "$S"
home; sensor acceleration 0:7.5:6.3; sleep 2; near; sleep 4
S=$(wake); far; upright
[[ "$S" = Awake ]] && r=ok || r=no
result "covering the sensor while holding the phone still doesn't lock" $r "$S"
home; sleep 1; near; sleep 0.8; far; sleep 3
S=$(wake)
[[ "$S" = Awake ]] && r=ok || r=no
result "briefly covering the sensor doesn't lock" $r "$S"
off put_away_on; pref put_away_pocket; pref put_away_face_down

# ---- wave over the screen -----------------------------------------------------------
on wave_on; off wave_media_only; home; sleep 1.5
clear_log; near; sleep 0.25; far; sleep 2.5
L=$(glog); [[ "$L" == *"motion WAVE"* && "$L" != *"WAVE_TWICE"* && $(ran PLAY_PAUSE) -ge 1 ]] && r=ok || r=no
result "a wave runs its action" $r "$(echo "$L" | grep -E "motion|action" | tail -2 | tr '\n' ' ')"
clear_log; near; sleep 0.2; far; near; sleep 0.2; far; sleep 2.5  # second wave within 0.7 s
L=$(glog); [[ "$L" == *"motion WAVE_TWICE"* && $(ran NEXT_TRACK) -ge 1 ]] && r=ok || r=no
result "two waves run the second action" $r "$(echo "$L" | grep -E "motion|action" | tail -2 | tr '\n' ' ')"
off wave_on; pref wave_media_only

# ---- chop, twist, back tap, shake: from detection onwards ---------------------------
fire() { clear_log; pref debug_fire --es value "$1"; sleep 2; }
home; sleep 1
fire CHOP; [[ $(ran FLASHLIGHT) -ge 1 ]] && r=ok || r=no
result "chop runs the flashlight" $r "$(glog | grep action | tail -1)"
fire CHOP
# Chop again and again: the flashlight goes on and off each time. GestureMate once lost track of the
# flashlight being on (its own timer cleanup also threw away Android's "it's on" message), and
# then every chop tried to turn it on again, so it stayed on.
T=""; torch_off
for i in 1 2 3 4 5 6; do fire CHOP; torch_on && T="${T}1" || T="${T}0"; done
torch_off
[[ "$T" = 101010 ]] && r=ok || r=no
result "chop turns the flashlight on and off, again and again" $r "on/off after each chop: $T"
fire BACK_TAP_2; [[ $(ran SCREENSHOT) -ge 1 ]] && r=ok || r=no
result "back tap takes a screenshot" $r "$(glog | grep action | tail -1)"
fire SHAKE; [[ $(ran NEXT_TRACK) -ge 1 ]] && r=ok || r=no
result "shake skips the track" $r "$(glog | grep action | tail -1)"
fire TWIST; F=$(focus); [[ $(ran CAMERA) -ge 1 ]] && r=ok || r=no
result "twist opens the camera" $r "$F | $(glog | grep action | tail -1)"
home; sleep 1
# One swing read twice must run once: the second chop within 1.5 s is "too soon", and recorded.
torch_off; sleep 2; clear_log
pref debug_fire --es value CHOP; pref debug_fire --es value CHOP; sleep 1.5
REC=$(A shell run-as com.gesturemate.app cat shared_prefs/gesturemate_recent.xml 2>/dev/null)
[[ $(ran FLASHLIGHT) = 1 && "$REC" == *TOO_SOON* ]] && r=ok || r=no
result "a chop twice in a row runs once and records too soon" $r "ran $(ran FLASHLIGHT) | $(glog | grep -E 'action|blocked' | tail -2 | tr '\n' ' ')"
sleep 2; torch_off
on pocket_guard; near; sleep 1
fire CHOP; L=$(glog)
[[ "$L" == *"blocked: POCKET"* && $(ran FLASHLIGHT) = 0 ]] && r=ok || r=no
result "pocket protection stops motion gestures when covered" $r "$(echo "$L" | grep -E "POCKET|action" | tail -1)"
far; sleep 1
off motion_lock_screen
A shell input keyevent KEYCODE_SLEEP; sleep 2; A shell input keyevent KEYCODE_WAKEUP; sleep 2.5
fire CHOP; [[ $(ran FLASHLIGHT) = 0 ]] && r=ok || r=no
result "motion gestures stay off on the lock screen unless allowed" $r "$(glog | grep action | tail -1)"
pref motion_lock_screen
home; torch_off

# ---- island around the camera -------------------------------------------------------
# A centred punch-hole like a Pixel's, so the island has a camera to grow from.
A shell cmd overlay enable com.android.internal.display.cutout.emulation.emu01; sleep 3
# Emulators run on AC power, which the island rightly shows as a live charging pill: unplug for these checks.
A shell dumpsys battery unplug
islands() { A shell dumpsys window windows | grep "Window #" | grep -c "GestureMateIsland}"; }
itouch()  { A shell dumpsys input | grep "GestureMateIslandTouch" | grep -oE "frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | tr -c '0-9\n' ' '; }
ibr()     { A shell am broadcast -n com.gesturemate.app/com.gesturemate.app.DebugPrefsReceiver "$@" >/dev/null; sleep 0.8; }
on island_on; home; sleep 1
[[ "$(islands)" = 1 && -z "$(itouch)" ]] && r=ok || r=no
result "island idle on home: drawn, nothing touchable" $r "$(islands) windows, touch '$(itouch)'"
ibr --es island_alert Test
[ -n "$(itouch)" ] && r=ok || r=no
result "island shows an alert" $r "touch '$(itouch)'"
sleep 3.5
[ -z "$(itouch)" ] && r=ok || r=no
result "island alert goes away by itself" $r "touch '$(itouch)'"

# A long notification's pill stays compact: its icon and one short label, close to the camera.
# (adb shell hands the text to the device's shell, hence the inner quotes.)
CUT=$(glog | grep -oE 'island geometry idle [0-9]+x' | tail -1 | grep -oE '[0-9]+')
CC=$(glog | grep -oE 'island geometry idle [0-9]+x[0-9]+ centre [0-9]+' | tail -1 | grep -oE '[0-9]+$')   # the camera's x
ibr --es island_peek "\"Parth's soundcore Liberty 5 • Low battery|Left 10% Case 40% Right 20%\""
read -r PL PT PR PB < <(itouch)
PW=$(( ${PR:-0} - ${PL:-0} ))
[[ -n "${PL:-}" && -n "$CUT" && $PW -le $((W / 2)) && $PW -le $((CUT + 2 * $(dp 96))) ]] && r=ok || r=no
result "a long notification's pill stays compact" $r "width $PW, screen $W, cutout '${CUT}'"
sleep 4.5

# Large text: like the status bar, the pill keeps its height around the camera at font scale 2.0.
FS=$(A shell settings get system font_scale | tr -d '\r')
fontscale_back() { if [[ -z "$FS" || "$FS" == null ]]; then A shell settings delete system font_scale >/dev/null; else A shell settings put system font_scale "$FS"; fi; sleep 3; }
ibr --es island_peek "\"Large text|Check\""
read -r _ T1 _ B1 < <(itouch)
sleep 4.5
A shell settings put system font_scale 2.0; sleep 3
ibr --es island_peek "\"Large text|Check\""
read -r _ T2 _ B2 < <(itouch)
sleep 4.5
fontscale_back
H1=$(( ${B1:-0} - ${T1:-0} )); H2=$(( ${B2:-0} - ${T2:-0} )); D=$(( H1 - H2 )); D=${D#-}
[[ -n "${T1:-}" && -n "${T2:-}" && $H1 -gt 0 && $D -le 2 ]] && r=ok || r=no
result "the island pill keeps its height at font scale 2.0" $r "height $H1 at ${FS:-default}, $H2 at 2.0"

# The Volume action opens the island's volume card. The island's volume is on by default.
pref island_volume; pref triple_action --es value VOLUME_PANEL; home; clear_log
A shell "input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100)); input tap $CX $((H * 40 / 100))"; sleep 1.5
read -r VL VT VR VB < <(itouch)
[[ -n "${VL:-}" && $((VB - VT)) -gt $(dp 150) ]] && r=ok || r=no
result "the Volume action opens the island's volume card" $r "touch '${VL:-} ${VT:-} ${VR:-} ${VB:-}' | $(glog | grep -E 'VOLUME_PANEL' | tail -1)"
A shell input tap $CX $((H * 60 / 100)); sleep 1; pref triple_action

ibr --ez island_charging true
read -r IL IT IR IB < <(itouch)
if [ -z "${IL:-}" ]; then
  result "island shows charging" no "no touch window"
else
  # The ring shows the level; the percentage is the status bar's, so the pill's far side stays
  # empty: no lit pixel between the camera and the start of the pill's rounded end. (Its width can't tell: a side
  # is never narrower than the slot, and "57%" fits in one.)
  sleep 1   # let the pill finish growing
  A shell screencap /sdcard/chg.raw
  LIT=$("$ADB" -s "$SERIAL" exec-out "cat /sdcard/chg.raw" | python -c "
import sys
d = sys.stdin.buffer.read(); w = int.from_bytes(d[0:4], 'little'); h = int.from_bytes(d[4:8], 'little'); off = len(d) - w * h * 4
x0, x1, y0, y1 = ${CC:-0} + ${CUT:-0} // 2 + 4, $IR - ($IB - $IT) // 2 - 4, $IT + 6, $IB - 6
print(sum(1 for y in range(y0, y1) for x in range(x0, x1) if sum(d[off + (y * w + x) * 4: off + (y * w + x) * 4 + 3]) > 150))")
  A shell rm -f /sdcard/chg.raw
  [[ -n "$CC" && "$LIT" = 0 ]] && r=ok || r=no
  result "charging shows no percentage in the pill" $r "$LIT lit pixels right of the camera, pill $IL-$IR, camera ${CC:-?}"
  IX=$(((IL + IR) / 2)); IY=$(((IT + IB) / 2))
  A shell input tap $IX $IY; sleep 1
  read -r EL ET ER EB < <(itouch)
  [[ -n "${EL:-}" && $((EB - ET)) -gt $(((IB - IT) * 2)) ]] && r=ok || r=no
  result "tapping the island opens its card" $r "$IL,$IT,$IR,$IB -> ${EL:-?},${ET:-?},${ER:-?},${EB:-?}"
  A shell input tap $CX $((H * 60 / 100)); sleep 1
  read -r CL CT CR CB < <(itouch)
  [[ -n "${CT:-}" && $((CB - CT)) = $((IB - IT)) ]] && r=ok || r=no
  result "tapping outside collapses the island" $r "${CL:-?},${CT:-?},${CR:-?},${CB:-?}"

  # The island's touch area sits above the status-bar strip: double-tapping it never locks.
  pref status_bar_in_apps --ez value true
  awake; A shell am start -n com.android.settings/.Settings >/dev/null; sleep 2.5
  read -r IL IT IR IB < <(itouch); IX=$(((IL + IR) / 2)); IY=$(((IT + IB) / 2))
  A shell "input tap $IX $IY; input tap $IX $IY"; sleep 2
  [ "$(wake)" = Awake ] && r=ok || r=no
  result "double-tap on the island doesn't lock" $r "$(wake)"
  A shell "input tap 150 $SB; input tap 150 $SB"; sleep 2
  [ "$(wake)" != Awake ] && r=ok || r=no
  result "double-tap on the status bar beside the island still locks" $r "$(wake)"
  awake; pref status_bar_in_apps
fi

home; A shell input keyevent KEYCODE_SLEEP; sleep 2
[ "$(islands)" = 0 ] && r=ok || r=no
result "island windows gone with the screen off" $r "$(islands) windows"
awake; home; ibr --ez island_charging false; sleep 1

# Do Not Disturb from a gesture: the action's message and the system event are one alert, not two.
A shell cmd notification allow_dnd com.gesturemate.app
dnd_off   # GestureMate's own rule too, so the action sees it off
pref chop_action --es value DO_NOT_DISTURB
fire CHOP; sleep 1.4
Z=$(A shell settings get global zen_mode | tr -d '\r')
[[ "$Z" != 0 && -z "$(itouch)" ]] && r=ok || r=no
result "Do Not Disturb from a gesture shows one island alert" $r "zen $Z, touch '$(itouch)'"
dnd_off; pref chop_action

# Stage 2: live activities and peeks, through notification access.
DP=$(A shell wm density | grep -oE "[0-9]+" | tail -1); dp() { echo $(( $1 * DP / 160 )); }
A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS
A shell cmd notification allow_listener com.gesturemate.app/com.gesturemate.app.island.IslandListener; sleep 2
home; ibr --ez island_timer true; sleep 1
[ -n "$(itouch)" ] && r=ok || r=no
result "a running timer shows in the island" $r "touch '$(itouch)'"
ibr --ez island_timer false; sleep 1
[ -z "$(itouch)" ] && r=ok || r=no
result "the timer leaves when its notification goes" $r "touch '$(itouch)'"

ibr --ez island_media true; sleep 1.5
read -r IL IT IR IB < <(itouch)
if [ -z "${IL:-}" ]; then
  result "playing music shows in the island" no "no touch window"
else
  result "playing music shows in the island" ok ""
  A shell logcat -c
  IX=$(((IL + IR) / 2)); IY=$(((IT + IB) / 2))
  A shell input tap $IX $IY; sleep 1
  read -r EL ET ER EB < <(itouch)
  [[ -n "${EB:-}" && $((EB - ET)) -gt $(dp 170) ]] && r=ok || r=no
  result "holding music opens the player card" $r "${EL:-?},${ET:-?},${ER:-?},${EB:-?}"
  # Pause is in the middle of the button row, above the volume row.
  A shell input tap $(((EL + ER) / 2)) $((EB - $(dp 80))); sleep 0.8
  A shell input tap $((EL + (ER - EL) * 2 / 3)) $((ET + $(dp 120))); sleep 0.8
  L=$(A shell logcat -d -s GestureMate:D | grep "debug media")
  echo "$L" | grep -q paused && r=ok || r=no
  result "the card's pause button pauses the music" $r "$L"
  echo "$L" | grep -q seek && r=ok || r=no
  result "tapping the seek bar seeks" $r "$L"
  # A volume change made elsewhere (keys, another app) moves the music card's slider too.
  A logcat -c; A shell cmd media_session volume --stream 3 --set 4 >/dev/null 2>&1; sleep 1.5
  V=$(A logcat -d -s GestureMate:D | grep -oE "island media volume 4/[0-9]+" | tail -1)
  [[ -n "$V" ]] && r=ok || r=no
  result "the music card's volume follows a change made elsewhere" $r "${V:-no refresh}"
fi
# Actions whose result isn't on screen say what they did (shake: next track, wave: play/pause by default).
home; fire SHAKE
glog | grep -q "hud show track_next" && r=ok || r=no
result "a media action shows its message" $r "$(glog | grep -E 'action|hud show' | tail -3 | tr '\n' ' ')"
# The fake session is playing and notification access is on, so play/pause knows it pauses.
fire WAVE
glog | grep -q "hud show playback" && r=ok || r=no
result "play/pause says Paused when the music was playing" $r "$(glog | grep -E 'action|hud show' | tail -3 | tr '\n' ' ')"
ibr --ez island_media false; home; sleep 6

# Cast volume: with music playing on another device, the volume keys move that device's volume.
if rooted; then
  on island_volume
  A logcat -c
  ibr --ez island_media true --ez island_media_remote true; sleep 1.5
  A shell "sendevent $DEV 1 115 1; sendevent $DEV 0 0 0; sleep 0.08; sendevent $DEV 1 115 0; sendevent $DEV 0 0 0"; sleep 1
  L=$(A logcat -d | grep "debug remote volume" | tail -1)
  [[ "$L" == *"debug remote volume 11"* ]] && r=ok || r=no
  result "volume keys move a Cast session's volume" $r "${L:-no change}"
  ibr --ez island_media false; pref island_volume; home; sleep 6
fi

# Two activities: a sideways swipe moves the pill between them, and so does a tap on the circle
# beside it. With only music playing, a sideways swipe skips the track.
home; A logcat -c
ibr --ez island_timer true; ibr --ez island_media true; sleep 1
read -r SL ST SR SB < <(itouch); SY=$(((${ST:-0} + ${SB:-0}) / 2))
A shell input swipe $((${SL:-0} + 150)) $SY $((${SL:-0} + 20)) $SY 200; sleep 1
M=$(A logcat -d | grep -c "island SWIPE_LEFT -> NEXT"); K=$(A logcat -d | grep -oE "island main [^ ]+" | tail -1)
[[ "$M" -gt 0 && "$K" == "island main media" ]] && r=ok || r=no
result "a sideways swipe moves the pill to the next activity" $r "next $M, ${K:-no switch}"
read -r SL ST SR SB < <(itouch)
A shell input tap $((${SR:-0} - (${SB:-0} - ${ST:-0}) / 2)) $SY; sleep 1   # the circle is the touch area's right end
K=$(A logcat -d | grep -oE "island main [^ ]+" | tail -1)
[[ "$K" == "island main n:"* ]] && r=ok || r=no
result "tapping the circle beside the pill brings that activity" $r "${K:-no switch}"
ibr --ez island_timer false; sleep 1; A logcat -c
read -r SL ST SR SB < <(itouch); SY=$(((${ST:-0} + ${SB:-0}) / 2))
A shell input swipe $((${SL:-0} + 150)) $SY $((${SL:-0} + 20)) $SY 200; sleep 1
[[ "$(A logcat -d | grep -c 'debug media next')" -gt 0 ]] && r=ok || r=no
result "with only music playing, a sideways swipe skips the track" $r "$(A logcat -d | grep -oE 'island SWIPE_LEFT -> [A-Z_]+' | tail -1)"
ibr --ez island_media false; home

# The flashlight as a live activity, with a fake flash (the emulator has none): its card's slider
# sets the brightness as the finger drags, and its off button ends it.
A logcat -c
ibr --ez island_torch true
read -r QL QT QR QB < <(itouch)
if [ -z "${QL:-}" ]; then
  result "the flashlight shows on the island" no "no pill"
else
  A shell input tap $(((QL + QR) / 2)) $(((QT + QB) / 2)); sleep 1
  read -r QL QT QR QB < <(itouch); QY=$((QB - $(dp 48)))
  A shell input swipe $((QL + $(dp 57))) $QY $((QR - $(dp 76))) $QY 400; sleep 0.6
  Q=$(A logcat -d | grep -oE "debug torch level [0-9]+" | tail -1)
  [[ "$Q" == "debug torch level 5" ]] && r=ok || r=no
  result "dragging the flashlight card's slider sets the brightness" $r "${Q:-no level set}, card $QL,$QT,$QR,$QB"
  A shell input tap $((QR - $(dp 48))) $QY; sleep 1.5
  O=$(A logcat -d | grep -c "debug torch off")
  [[ "$O" -gt 0 && -z "$(itouch)" ]] && r=ok || r=no
  result "the flashlight card's button turns it off and the island lets go" $r "off $O, touch '$(itouch)'"
fi
ibr --ez island_torch false; home

# Navigation: the pill shows the distance, the card the turn. First from the notification's text,
# then from a view of its own (as some navigation apps draw it), read by its views' names.
A logcat -c
ibr --es island_nav "'250 m|Turn left onto Main St|Arrive 10:42 · 12 min'"; sleep 1   # quoted again for the phone's shell
read -r VL VT VR VB < <(itouch)
if [ -z "${VL:-}" ]; then
  result "navigation shows on the island" no "no pill"
else
  A shell input tap $(((VL + VR) / 2)) $(((VT + VB) / 2)); sleep 1
  read -r WL WT WR WB < <(itouch)
  N=$(A logcat -d | grep -oE "island nav distance=true instruction=true arrive=true left=true view=false" | tail -1)
  [[ -n "$N" && -n "${WB:-}" && $((WB - WT)) -gt $(((VB - VT) * 2)) ]] && r=ok || r=no
  result "navigation: distance on the pill, the turn on its card" $r "${N:-parts missing}, $VL,$VT,$VR,$VB -> ${WL:-?},${WT:-?},${WR:-?},${WB:-?}"
fi
home; sleep 6; A logcat -c
ibr --es island_nav "'1.2 km|Keep right toward the A1|12 min · 3.4 km · 10:42 ETA'" --ez island_nav_custom true; sleep 1
N=$(A logcat -d | grep -oE "island nav distance=true instruction=true arrive=true left=true view=true" | tail -1)
[[ -n "$N" && -n "$(itouch)" ]] && r=ok || r=no
result "navigation drawn in an app's own view is read too" $r "${N:-$(A logcat -d | grep -oE 'island nav [a-z=]+.*' | tail -1)}"
ibr --es island_nav "''"; home

# Clock and call cards: the timer's card has its big digits and the timer's own buttons; a call's
# card has its hang-up; and the closed pill squeezes under a finger, then springs back.
home; sleep 6; ibr --ez island_timer true; sleep 1.5
read -r VL VT VR VB < <(itouch)
if [ -z "${VL:-}" ]; then
  result "timer card: big digits and the timer's own buttons" no "no pill"
else
  # How wide the pill is drawn on row Y of a raw screenshot: from just outside the touch frame
  # [L, R], inward to the first near-black pixel on each side.
  pillw() {
    # Straight from adb: A() keeps output in a shell variable, which drops the image's zero bytes.
    "$ADB" -s "$SERIAL" exec-out "cat /sdcard/$1.raw" | python -c "
import sys
d = sys.stdin.buffer.read(); y, l, r = $2, $3, $4
w = int.from_bytes(d[0:4], 'little'); h = int.from_bytes(d[4:8], 'little'); off = len(d) - w * h * 4
dark = lambda x: sum(d[off + (y * w + x) * 4: off + (y * w + x) * 4 + 3]) < 40
a = next((x for x in range(max(0, l - 8), (l + r) // 2) if dark(x)), 0)
b = next((x for x in range(min(w - 1, r + 8), (l + r) // 2, -1) if dark(x)), 0)
print(b - a + 1 if a and b else 0)"
  }
  Y=$(((VT + VB) / 2)); X=$(((VL + VR) / 2 - $(dp 16)))
  A shell "screencap /sdcard/p0.raw; (input swipe $X $Y $X $Y 1200 &); sleep 0.35; screencap /sdcard/p1.raw; sleep 1.5; screencap /sdcard/p2.raw"
  W0=$(pillw p0 $Y $VL $VR); W1=$(pillw p1 $Y $VL $VR); W2=$(pillw p2 $Y $VL $VR)
  A shell rm -f /sdcard/p0.raw /sdcard/p1.raw /sdcard/p2.raw
  [[ "$W0" -gt 0 && $((W0 - W1)) -ge $(dp 3) && $((W0 - W1)) -le $((W0 / 10)) && $((W0 - W2)) -le 2 && $((W2 - W0)) -le 2 ]] && r=ok || r=no
  result "a finger on the pill squeezes it a little; it springs back" $r "width $W0 -> $W1 -> $W2"
  home; sleep 6; A logcat -c
  read -r VL VT VR VB < <(itouch)
  A shell input tap $((VL + $(dp 24))) $(((VT + VB) / 2)); sleep 1.2
  read -r CL CT CR CB < <(itouch)
  A shell input tap $((CR - $(dp 54))) $((CB - $(dp 36))); sleep 1
  B=$(A logcat -d | grep -oE "debug button timer \+1:00" | tail -1)
  [[ -n "${CB:-}" && $((CB - CT)) -gt $(dp 150) && -n "$B" ]] && r=ok || r=no
  result "timer card: big digits and the timer's own buttons" $r "${B:-no button}, card ${CL:-?},${CT:-?},${CR:-?},${CB:-?}"
fi
ibr --ez island_timer false; home; sleep 6; A logcat -c
ibr --es island_call "'Alex Kim'"; sleep 1.5
read -r VL VT VR VB < <(itouch)
if [ -z "${VL:-}" ]; then
  result "call card: the caller, the call's time, and hang up" no "no pill"
else
  A shell input tap $((VL + $(dp 24))) $(((VT + VB) / 2)); sleep 1.2
  read -r CL CT CR CB < <(itouch)
  A shell input tap $(((CL + CR) / 2)) $((CB - $(dp 36))); sleep 1.5
  B=$(A logcat -d | grep -oE "debug button call hang up" | tail -1)
  [[ -n "${CB:-}" && $((CB - CT)) -gt $(dp 150) && -n "$B" && -z "$(itouch)" ]] && r=ok || r=no
  result "call card: the caller, the call's time, and hang up" $r "${B:-no hang up}, card ${CL:-?},${CT:-?},${CR:-?},${CB:-?}, after '$(itouch)'"
fi
ibr --es island_call "''"; home

# The music card: its volume row sets media volume as it is dragged, and the app's own buttons work.
A shell cmd media_session volume --stream 3 --set 5 >/dev/null 2>&1
A logcat -c
ibr --ez island_media true; sleep 1
read -r UL UT UR UB < <(itouch)
A shell input tap $(((${UL:-0} + ${UR:-0}) / 2)) $(((${UT:-0} + ${UB:-0}) / 2)); sleep 1
read -r UL UT UR UB < <(itouch)
if [ -z "${UB:-}" ]; then
  result "the music card opens" no "no card"
else
  UY=$((UB - $(dp 32)))
  A shell input swipe $((UL + $(dp 76))) $UY $((UR - $(dp 38))) $UY 400; sleep 0.5
  V=$(A shell cmd media_session volume --stream 3 --get 2>&1 | grep -oE "volume is [0-9]+ in range \[[0-9]+\.\.[0-9]+\]" | tail -1)
  [[ "$V" =~ volume\ is\ ([0-9]+)\ in\ range\ \[[0-9]+\.\.([0-9]+)\] && "${BASH_REMATCH[1]}" = "${BASH_REMATCH[2]}" ]] && r=ok || r=no
  result "dragging the music card's volume row sets media volume" $r "${V:-no volume}, card $UL,$UT,$UR,$UB"
  A shell input tap $((UL + $(dp 38))) $((UB - $(dp 80))); sleep 0.6
  [[ "$(A logcat -d | grep -c 'debug media custom like')" -gt 0 ]] && r=ok || r=no
  result "the music app's own button (like) on the card works" $r "$(A logcat -d | grep -oE 'debug media custom [a-z]+' | tail -1)"
fi
A shell cmd media_session volume --stream 3 --set 5 >/dev/null 2>&1
ibr --ez island_media false; home

pref island_peek_all --ez value true
TAG=peek$RANDOM   # a new key each run: an unchanged repost rightly doesn't peek again
# Post as the shell user: with adb running as root (for the volume key checks) Android rejects
# the post ("NameNotFoundException: root") yet the command still prints the notification.
AS=""; rooted && AS="su 2000 "
PO=$(A shell "${AS}cmd notification post -S bigtext -t Sam $TAG 'On my way'" | tail -1); sleep 1
# Tap first, check after: a peek lasts 4 s, and the slow dumpsys calls could outlast it.
IP=$(itouch)
read -r IL IT IR IB <<<"$IP"
[ -n "${IB:-}" ] && A shell input tap $(((IL + IR) / 2)) $(((IT + IB) / 2)); sleep 1
read -r EL ET ER EB < <(itouch)
P=$(A shell dumpsys notification --noredact | grep -c "$TAG")
[[ -n "$IP" && "$P" -gt 0 ]] && r=ok || r=no
result "a new notification peeks out of the island" $r "touch '$IP', posted $P, $PO"
[[ -n "${EB:-}" && $((EB - ET)) -gt $(((IB - IT) * 2)) ]] && r=ok || r=no
result "tapping a peek opens it" $r "${EL:-?},${ET:-?},${ER:-?},${EB:-?}"
A shell input swipe $((EL + 40)) $(((ET + EB) / 2)) $((ER - 40)) $(((ET + EB) / 2)) 150; sleep 1.5
P=$(A shell dumpsys notification --noredact | grep -c "$TAG")
[[ -z "$(itouch)" && "$P" = 0 ]] && r=ok || r=no
result "swiping a peek away clears the notification" $r "touch '$(itouch)', still posted $P"

# A very long sender and message: the pill stays on screen, balanced around the camera, and truncates.
LONG="Alexandria Catherine Montgomery-Wellington of the Northern Riverside Book Club and Weekend Hiking Group"
LONGER="This is a very long message that keeps going well past anything a pill could hold, about plans for Saturday"
CXI=$(A logcat -d | grep -oE "island geometry idle [0-9]+x[0-9]+ centre [0-9]+" | tail -1 | grep -oE "[0-9]+$")
CXI=${CXI:-$((W / 2))}
A shell "${AS}cmd notification post -S bigtext -t '$LONG' long$TAG '$LONGER'" >/dev/null; sleep 1.5
read -r LL LT LR LB < <(itouch)
D=$(( ${LL:-0} + ${LR:-0} - 2 * CXI )); D=${D#-}
[[ -n "${LL:-}" && "$LL" -ge 0 && "$LR" -le "$W" && "$D" -le 4 ]] && r=ok || r=no
result "a long peek stays on screen, balanced around the camera" $r "touch ${LL:-?},${LT:-?},${LR:-?},${LB:-?}, camera at $CXI, width $W"
sleep 4
pref island_peek_all

# Reply from the island. The debug hook posts a peek whose Reply is a real notification action
# with a RemoteInput, pointed back at the debug receiver, which logs the length of what arrives.
# Run twice: once sent with the box's Send button, once with the keyboard's own send key.
on island_reply
reply_run() { # $1: button | keyboard
  home; sleep 6
  A logcat -c
  ibr --es island_reply_peek "Lunch?"
  read -r IL IT IR IB < <(itouch)
  A shell input tap $(((IL + IR) / 2)) $(((IT + IB) / 2)); sleep 1
  read -r EL ET ER EB < <(itouch)
  A shell input tap $((ER - 142)) $((EB - 90)); sleep 1.5   # Reply sits at the card's bottom right
  RF=$(A shell dumpsys window windows | grep -A30 "GestureMateReply}" | grep -oE "frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | tr -c '0-9\n' ' ')
  [[ -n "$RF" ]] && r=ok || r=no
  result "Reply on a card opens a box to type in ($1)" $r "card ${EL:-?},${ET:-?},${ER:-?},${EB:-?}"
  [[ -n "$RF" ]] || return
  read -r RL RT RR RB <<<"$RF"
  A shell input text "see%syou!"; sleep 0.5
  if [ "$1" = button ]; then
    A shell input tap $((RR - 122)) $(((RT + RB) / 2))   # Send sits at the box's right end
  else
    read -r W H < <(A shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1 | tr x ' ')
    A shell input tap $((W * 994 / 1080)) $((H * 2180 / 2400))   # the keyboard's send key, bottom right
  fi
  sleep 1.2
  S=$(A logcat -d | grep -c "debug reply received: 8 chars, source 0")
  B=$(A shell dumpsys window windows | grep -c "GestureMateReply}")
  [[ "$S" -gt 0 && "$B" = 0 ]] && r=ok || r=no
  result "the reply reaches the app as typed input ($1)" $r "received $S, box windows $B"
}
reply_run button
reply_run keyboard

# On the lock screen a peek's Reply asks to unlock first, as the shade does, instead of opening
# the box. A swipe lock would just go away, so a PIN for this check (removed after).
A shell locksettings set-pin 1234 >/dev/null
A shell input keyevent KEYCODE_SLEEP; sleep 2; A shell input keyevent KEYCODE_WAKEUP; sleep 2
A logcat -c
ibr --es island_reply_peek "Lunch?"
read -r IL IT IR IB < <(itouch)
A shell input tap $(((${IL:-0} + ${IR:-0}) / 2)) $(((${IT:-0} + ${IB:-0}) / 2)); sleep 1
read -r EL ET ER EB < <(itouch)
A shell input tap $((${ER:-0} - 142)) $((${EB:-0} - 90)); sleep 1.5
B=$(A shell dumpsys window windows | grep -c "GestureMateReply}")
U=$(A logcat -d | grep -c "unlock: asking")
C=$(A logcat -d | grep -cE "unlock: (cancelled|error)")
F=$(focus)
# Asked, and still asking: the lock screen keeps its PIN pad up instead of cancelling the ask.
[[ -n "${EB:-}" && "$B" = 0 && "$U" -gt 0 && "$C" = 0 && "$F" =~ LaunchActivity|Bouncer|NotificationShade|Keyguard ]] && r=ok || r=no
result "a reply on the lock screen asks to unlock first" $r "box windows $B, asked $U, cancelled $C, card ${EL:-?},${ET:-?},${ER:-?},${EB:-?} | $F"
# Unlocking with the PIN then goes on with the reply: the box opens, or, if the card closed while
# the PIN was typed, the notification itself opens (its conversation).
A shell input text 1234; A shell input keyevent KEYCODE_ENTER; sleep 3
B=$(A shell dumpsys window windows | grep -c "GestureMateReply}")
O=$(A logcat -d | grep -c "debug peek opened")
[[ "$B" -gt 0 || "$O" -gt 0 ]] && r=ok || r=no
result "after the PIN, the reply goes on" $r "box windows $B, opened $O | $(focus)"
# Back once closes the keyboard, again the box.
A shell input keyevent KEYCODE_BACK; sleep 1; A shell input keyevent KEYCODE_BACK; sleep 1
A shell locksettings clear --old 1234 >/dev/null
awake; home
off island_reply

# TalkBack inside the widget card: touch exploration focuses the widget's own views and a double
# tap opens them. Needs root (real touchscreen events go through TalkBack; adb input taps don't).
TB=com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService
TDEV=$(A shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/ {d=$4} /name:.*"virtio_input_multi_touch_1"/ {print d; exit}')
if rooted && [ -n "$TDEV" ] && A shell pm list packages | grep -q marvin.talkback; then
  A shell dumpsys battery unplug   # charging would be an activity, and a tap would open its card instead
  A shell appwidget grantbind --package com.gesturemate.app
  ibr --es island_widget com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider
  python - "$TDEV" <<'PY' >/dev/null
import struct, sys
def ev(t, c, v): return struct.pack('<qqHHi', 0, 0, t, c, v)
X, Y = 540 * 32767 // 1080, 330 * 32767 // 2400
open('tb_down.bin', 'wb').write(ev(3,47,0)+ev(3,57,7)+ev(3,53,X)+ev(3,54,Y)+ev(3,58,512)+ev(0,0,0))
open('tb_up.bin', 'wb').write(ev(3,58,0)+ev(3,57,-1)+ev(0,0,0))
PY
  A push tb_down.bin /data/local/tmp/tb_down.bin >/dev/null; A push tb_up.bin /data/local/tmp/tb_up.bin >/dev/null; rm -f tb_down.bin tb_up.bin
  A shell settings put secure enabled_accessibility_services "com.gesturemate.app/com.gesturemate.app.GestureMateService:$TB"; sleep 6
  home; sleep 3
  # On a slow emulator TalkBack now and then misses a written double tap (focus still lands on the
  # widget): like a person, try again from a fresh card, up to three times.
  F=$(A shell "t() { cat /data/local/tmp/tb_down.bin > $TDEV; sleep 0.05; cat /data/local/tmp/tb_up.bin > $TDEV; };
    for a in 1 2 3; do
      am broadcast -n com.gesturemate.app/com.gesturemate.app.DebugPrefsReceiver --es island_gesture TAP >/dev/null; sleep 1.2; t; sleep 1; t; sleep 0.08; t;
      for i in 1 2 3 4 5 6 7 8 9 10 11 12; do sleep 0.5; f=\$(dumpsys window | grep -oE 'mCurrentFocus=[^}]+' | head -1);
        case \$f in *deskclock*|*calendar*) break 2;; esac; done
      input keyevent KEYCODE_HOME; sleep 2
    done; echo \"\$f (attempt \$a)\"")
  # The clock widget's time opens Clock and its date opens Calendar: either is the widget's own view.
  [[ "$F" == *deskclock* || "$F" == *calendar* ]] && r=ok || r=no
  result "TalkBack reaches into the widget card (focus, double tap opens it)" $r "$F"
  A shell settings put secure enabled_accessibility_services com.gesturemate.app/com.gesturemate.app.GestureMateService; sleep 3
  # Stage 8 keeps the island's widgets in a list (island_widgets): clearing the old single-widget
  # keys would leave this one bound, and a bound widget gives the idle island a pill to tap.
  pref island_widgets
  A shell dumpsys battery reset
  home
else
  echo "SKIP  TalkBack in the widget card   [needs root, the emulator touchscreen and TalkBack]"
fi

# A camera in a corner (some phones, many foldables' inner screens): nothing to wrap, so the idle
# island draws nothing, and what it shows grows from the middle of the status bar, not the corner.
CORNER=com.android.internal.display.cutout.emulation.corner
if A shell cmd overlay list | grep -q "$CORNER"; then
  A shell dumpsys battery unplug; home; sleep 1
  A shell cmd overlay disable "$CORNER"; sleep 2
  A logcat -c
  A shell cmd overlay disable com.android.internal.display.cutout.emulation.emu01
  A shell cmd overlay enable "$CORNER"; sleep 4
  G=$(A logcat -d | grep -oE "island geometry idle [0-9]+x[0-9]+ centre [0-9]+,[0-9]+ cutout (true|false)" | tail -1)
  [[ "$G" == "island geometry idle 0x0 "*" cutout false" && "$(islands)" = 1 && -z "$(itouch)" ]] && r=ok || r=no
  result "corner camera: the idle island draws nothing and takes no touches" $r "${G:-no geometry logged}, touch '$(itouch)'"
  ibr --es island_alert Test
  read -r KL KT KR KB < <(itouch)
  D=$(( ${KL:-0} + ${KR:-0} - W )); D=${D#-}
  [[ -n "${KL:-}" && "$D" -le 4 ]] && r=ok || r=no   # |centre - W/2| <= 2 px
  result "corner camera: an alert grows from the middle of the screen" $r "touch ${KL:-?},${KT:-?},${KR:-?},${KB:-?} on width $W"
  sleep 3.5
  A shell cmd overlay disable "$CORNER"
  A shell cmd overlay enable com.android.internal.display.cutout.emulation.emu01; sleep 3
else
  echo "SKIP  corner camera   [no corner cutout overlay on this image]"
fi
A shell cmd notification disallow_listener com.gesturemate.app/com.gesturemate.app.island.IslandListener
off island_on
A shell cmd overlay disable com.android.internal.display.cutout.emulation.emu01; sleep 2
A shell dumpsys battery reset

# Turns the accessibility services back on ($1) and waits until GestureMate's is running again.
service_back() {
  A shell settings put secure enabled_accessibility_services "$1"
  for _ in $(seq 1 20); do A shell dumpsys accessibility | grep "Bound services" | grep -q "label=GestureMate" && break; sleep 1; done
  sleep 2
}

# ---- settings pages ------------------------------------------------------------------------
# uiautomator sees GestureMate's own pages (not its overlays): find a row by its text, scrolling down
# if it's below the fold, and tap it.
ui() { A exec-out uiautomator dump /dev/tty 2>/dev/null; }
ui_has() { ui | grep -qF "text=\"$1\""; }
ui_tap() {
  local b x1 y1 x2 y2
  for _ in 1 2 3 4 5 6; do
    b=$(ui | tr '>' '\n' | grep -F "text=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
    if [ -n "$b" ]; then
      read -r x1 y1 x2 y2 <<<"$b"; A shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 2.5; return 0
    fi
    A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 35 / 100)) 300; sleep 1
  done
  return 1
}
# Opens GestureMate on gesture $2's page through the panel's Edit button's own code (the service starts
# MainActivity.intentFor), then waits for the page's main switch ($1, e.g. "Use Double-tap").
# Notifications are granted first: GestureMate asks on launch and the prompt would cover the page.
# PAGE says what was on screen if the page never came.
gesturemate_page() {
  local want=$1 feature=$2; PAGE=""
  awake; A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
  clear_log
  A shell am broadcast -n com.gesturemate.app/com.gesturemate.app.DebugPrefsReceiver --es open_settings "$feature" >/dev/null
  for _ in $(seq 1 10); do
    sleep 2; ui_has "$want" && return 0
  done
  PAGE=$(ui | tr '>' '\n' | grep -oE 'text="[^"]+"' | head -3 | tr '\n' ' ')
  PAGE="${PAGE:-empty screen dump}; $(A shell dumpsys activity activities | grep -E 'Hist' | grep -i gesturemate | head -2 | tr -s ' '); $(glog | grep -E 'launch:|open settings' | tail -3 | tr '\n' ' ')"
  return 1
}

# Home, like Pixel's Settings: the island's own card on top, then the gestures in four groups.
# A fresh GestureMate (clear task) opens on home whatever page earlier checks left it on.
awake; A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 8
ALL=""
for _ in 1 2 3 4 5 6; do
  ALL="$ALL$(ui)"; A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 30 / 100)) 300; sleep 1.5
done
miss=""
for t in "Island settings" "Taps &amp; touch" "Motion" "Buttons" "Protection &amp; more"; do
  [[ "$ALL" == *"text=\"$t\""* ]] || miss="$miss $t;"
done
[ -z "$miss" ] && r=ok || r=no
result "home shows the island card and the four groups" $r "missing:${miss:- none}"
home

# Back walks the way you came: Double-tap page → Excluded apps → Back lands on Double-tap again.
# Back keeps the page where it was scrolled to (Excluded apps is below the fold), so the page is
# known by its title, which never scrolls away, and its back arrow (Home has a "Double-tap" row too).
pref status_bar_in_apps --ez value true   # the Excluded apps row shows only then
T=no; gesturemate_page "Use Double-tap" DOUBLE_TAP && ui_tap "Excluded apps" && T=yes
A shell input keyevent KEYCODE_BACK; sleep 2.5
U=$(ui)
[[ "$T" = yes && "$U" == *'text="Double-tap"'* && "$U" == *'content-desc="Back"'* && "$U" != *'text="All games"'* ]] && r=ok || r=no
result "back from Excluded apps returns to the gesture page" $r "tapped $T ${PAGE}, $(echo "$U" | grep -oE 'text="(Double-tap|All games|GestureMate|Ready)"' | sort -u | tr '\n' ' ')"
home

# Predictive back: during a slow back swipe the page underneath shows behind the shrinking page;
# letting go goes back. uiautomator waits for the screen to settle, so it can't read the page
# mid-swipe: the debug build logs the moment the page underneath appears instead. The old pages
# had no preview at all.
T=no; gesturemate_page "Use Double-tap" DOUBLE_TAP && ui_tap "Excluded apps" && T=yes
A logcat -c
A shell input swipe 2 $((H / 2)) $((W * 40 / 100)) $((H / 2)) 2500; sleep 2.5
P=$(A logcat -d | grep -oE "back preview: [^ ]+ under [^ ]+" | tail -1)
U=$(ui)
[[ "$T" = yes && "$P" == "back preview: Gesture:DOUBLE_TAP under Exclusions" &&
   "$U" == *'text="Double-tap"'* && "$U" == *'content-desc="Back"'* && "$U" != *'text="All games"'* ]] && r=ok || r=no
result "a slow back swipe shows the page underneath, then goes back" $r "tapped $T ${PAGE}, ${P:-no preview}, after: $(echo "$U" | grep -oE 'text="(Double-tap|All games)"' | sort -u | tr '\n' ' ')"
home

# The way back survives rotation: Double-tap → Excluded apps → rotate → Back lands on Double-tap.
ROT=$(A shell settings get system accelerometer_rotation | tr -d '\r')
T=no; gesturemate_page "Use Double-tap" DOUBLE_TAP && ui_tap "Excluded apps" && T=yes
A shell settings put system accelerometer_rotation 0; A shell settings put system user_rotation 1; sleep 3
A shell input keyevent KEYCODE_BACK; sleep 2.5
U=$(ui)
A shell settings put system user_rotation 0; A shell settings put system accelerometer_rotation "${ROT:-0}"; sleep 2
[[ "$T" = yes && "$U" == *'text="Double-tap"'* && "$U" == *'content-desc="Back"'* && "$U" != *'text="All games"'* ]] && r=ok || r=no
result "after rotating, Back still returns to the gesture page" $r "tapped $T ${PAGE}, $(echo "$U" | grep -oE 'text="(Double-tap|All games)"' | sort -u | tr '\n' ' ')"
home

# The island's alerts sit in four groups, each on its own page: Connections holds Wi‑Fi and VPN,
# Back returns to the island page. The rows stay usable without notification access (only
# media/messages need it), so they're checked again with access taken away.
WIFI="Wi$(printf '\xe2\x80\x91')Fi"
alerts_open() {
  gesturemate_page "Use Island" ISLAND && ui_tap "Connections" || return 1
  U=$(ui); [[ "$U" == *"text=\"$WIFI\""* && "$U" == *'text="VPN"'* ]]
}
T=no; alerts_open && T=yes
A shell input keyevent KEYCODE_BACK; sleep 2.5
B=no; ui_has "Connections" && B=yes
home
LST=com.gesturemate.app/com.gesturemate.app.island.IslandListener
A shell cmd notification disallow_listener $LST; sleep 1
N=no; alerts_open && N=yes
E=$(echo "$U" | tr '>' '\n' | grep -F "text=\"$WIFI\"" | grep -oE 'enabled="[a-z]+"' | head -1)
A shell cmd notification allow_listener $LST
[[ $T = yes && $B = yes && $N = yes && "$E" == 'enabled="true"' ]] && r=ok || r=no
result "the island's alerts open in groups" $r "opened $T ${PAGE}, back $B, without access $N ${E:-no Wi-Fi row}"
home

# Search: "vpn" finds the island's VPN alert; picking it opens Island › Connections with the row,
# and Back goes to the island page (the way there is kept), not straight home.
awake; A shell pm grant com.gesturemate.app android.permission.POST_NOTIFICATIONS 2>/dev/null
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 8
T=no; ui_tap "Search settings" && { A shell input text vpn; sleep 2; ui_tap "VPN" && T=yes; }
U=$(ui)
O=no; [[ "$U" == *'text="VPN"'* && "$U" == *"text=\"$WIFI\""* ]] && O=yes
A shell input keyevent KEYCODE_BACK; sleep 2.5
U=$(ui)
B=no; [[ "$U" == *'text="Use Island"'* && "$U" != *"text=\"$WIFI\""* ]] && B=yes
[[ $T = yes && $O = yes && $B = yes ]] && r=ok || r=no
result "search finds a setting and opens its page" $r "picked $T, opened $O, back to island $B"
home

# One tap to turn it on: with the service off, the status card's button opens accessibility
# settings with GestureMate's row highlighted (its own page needs a system-only permission). It was on
# before, and the disclosure was agreed to, so no disclosure comes first.
pref disclosure_agreed --ez value true
SVCS=$(A shell settings get secure enabled_accessibility_services | tr -d '\r')
A shell settings put secure enabled_accessibility_services null; sleep 2
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
T=no; ui_tap "Open accessibility settings" && T=yes
U=$(ui); TOP=$(A shell dumpsys activity activities | grep -m1 -E 'topResumedActivity' | grep -oE '[a-z.]+/[A-Za-z0-9.$]+' | head -1)
O=no; [[ "$TOP" == com.android.settings*AccessibilitySettings* && "$U" == *'text="GestureMate"'* ]] && O=yes
A shell input keyevent KEYCODE_BACK; sleep 1
service_back "$SVCS"
[[ $T = yes && $O = yes ]] && r=ok || r=no
result "turn on opens accessibility settings at GestureMate" $r "tapped $T, top ${TOP:-?}, $(tr '>' '\n' <<< "$U" | grep -oE 'text="[^"]+"' | head -4 | tr '\n' ' ')"
home

# Trust first: until the user has agreed to it, "turn on" shows the full-screen disclosure. Decline goes
# back to an app that still works (a gesture page opens); Agree goes on to Settings.
top_activity() { A shell dumpsys activity activities | grep -m1 -E 'topResumedActivity' | grep -oE '[a-z.]+/[A-Za-z0-9.$]+' | head -1; }
SVCS=$(A shell settings get secure enabled_accessibility_services | tr -d '\r')
A shell settings put secure enabled_accessibility_services null; sleep 2
pref disclosure_agreed --ez value false
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
T=no; ui_tap "Open accessibility settings" && T=yes
TOP1=$(top_activity)
D=no; ui_tap "Your data stays on this phone" && D=yes
ui_tap "Not now"
B=no; ui_has "Search settings" && B=yes
P=no; ui_tap "Chop chop" && ui_has "Use Chop chop" && P=yes   # the service is off: from Home
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
ui_tap "Open accessibility settings"; ui_tap "Agree and continue"
TOP2=$(top_activity)
A shell input keyevent KEYCODE_BACK; sleep 1
service_back "$SVCS"
pref disclosure_agreed
[[ $T = yes && "$TOP1" == com.gesturemate.app* && $D = yes && $B = yes && $P = yes && "$TOP2" == com.android.settings* ]] && r=ok || r=no
result "the disclosure is its own page, and decline keeps the app usable" $r "tapped $T on ${TOP1:-?}, data row $D, back home $B, page $P, agree -> ${TOP2:-?}"
home

# Excluded apps: an excluded app is pinned to the top of the list; a search with no match says so.
# (The first app row is the highest text below the search field.)
first_app() { local U F; U=$(ui | tr '>' '\n')   # one dump: two at once make the second fail
  F=$(grep -m1 'android.widget.EditText' <<< "$U" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+' | sed -n 4p)
  [ -z "$F" ] && return
  awk '/text="[^"]+"/ && /bounds=/ { match($0, /text="[^"]+"/); t = substr($0, RSTART + 6, RLENGTH - 7)
    match($0, /bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"/); split(substr($0, RSTART, RLENGTH), b, /[^0-9]+/); print b[3], t }' <<< "$U" |
    awk -v f="$F" '$1 > f' | sort -n | head -1 | cut -d' ' -f2-; }
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
T=no; ui_tap "Excluded apps" && T=yes
X=no; ui_tap "Settings" && X=yes
A shell input keyevent KEYCODE_BACK; sleep 2
ui_tap "Excluded apps"; sleep 2
FIRST=$(first_app)
ui_tap "Search apps"; A shell input text zzzz; sleep 2
N=no; ui_has "No apps match" && N=yes
A shell input keyevent KEYCODE_BACK; sleep 1; A shell input keyevent KEYCODE_BACK; sleep 1
pref excluded_apps
[[ $T = yes && $X = yes && "$FIRST" = Settings && $N = yes ]] && r=ok || r=no
result "excluded apps are pinned to the top; a search with no match says so" $r "opened $T, excluded $X, first '${FIRST:-?}', no-match $N"
home

# Setup's privacy step lists what GestureMate never does. (With the service on, setup is skipped.)
SVCS=$(A shell settings get secure enabled_accessibility_services | tr -d '\r')
A shell settings put secure enabled_accessibility_services null; sleep 2
pref onboarded --ez value false
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
T=no; ui_tap "Get started" && T=yes
N=no; ui_tap "Never reads the text on your screen" && N=yes
pref onboarded --ez value true
# A fresh GestureMate, so the next check doesn't find setup still open.
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 4
service_back "$SVCS"
[[ $T = yes && $N = yes ]] && r=ok || r=no
result "setup's privacy step lists what GestureMate never does" $r "started $T, never-row $N"
home

# TalkBack hears what the island's size preview shows.
# The preview is below the fold: scroll down to it.
T=no; gesturemate_page "Use Island" ISLAND && T=yes
L=""
for _ in 1 2 3 4 5 6; do
  L=$(ui | tr '>' '\n' | grep -oE 'content-desc="Island size: [^"]+"' | head -1)
  [ -n "$L" ] && break
  A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 35 / 100)) 300; sleep 1
done
[[ $T = yes && -n "$L" ]] && r=ok || r=no
result "TalkBack hears the island size" $r "page $T, ${L:-no description}"
home

# Large text: at font scale 2.0 no settings text runs off the screen or into another text.
# Each page is read three times, scrolling between; the first offender is reported.
clipped() { tr '>' '\n' | awk -v w=$W -v title="$1" 'BEGIN { n = 0 }
  /text="[^"]+"/ && /bounds=/ { match($0, /bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"/); split(substr($0, RSTART, RLENGTH), b, /[^0-9]+/)
    match($0, /text="[^"]+"/); t = substr($0, RSTART + 6, RLENGTH - 7)
    if (t == title) next   # the top bar: content scrolls under it
    if (b[2] < 0 || b[4] > w) { print "off screen: " t; exit }
    for (i = 0; i < n; i++) {
      ox = (b[4] < R[i] ? b[4] : R[i]) - (b[2] > L[i] ? b[2] : L[i]); oy = (b[5] < B[i] ? b[5] : B[i]) - (b[3] > T[i] ? b[3] : T[i])
      if (ox > 4 && oy > 4 && t != S[i]) { print "\"" t "\" overlaps \"" S[i] "\""; exit }
    }
    L[n] = b[2]; T[n] = b[3]; R[n] = b[4]; B[n] = b[5]; S[n] = t; n++ }'; }
page_clipped() { local i c; for i in 1 2 3; do c=$(ui | clipped "$2"); [ -n "$c" ] && { echo "$1: $c"; return; }; A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 30 / 100)) 300; sleep 1.2; done; }
FS=$(A shell settings get system font_scale | tr -d '\r')
A shell settings put system font_scale 2.0; sleep 3
C=""
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
C+=$(page_clipped Home GestureMate)
gesturemate_page "Use Island" ISLAND && C+=$(page_clipped Island Island)
gesturemate_page "Use Chop chop" CHOP && C+=$(page_clipped Chop "Chop chop")
gesturemate_page "Use Edge gestures" EDGE && C+=$(page_clipped Edge "Edge gestures")
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
ui_tap "Excluded apps" && C+=$(page_clipped "Excluded apps" "Excluded apps")
# The disclosure page: its text must stop above the Not now / Agree buttons, not run under them.
SVCS=$(A shell settings get secure enabled_accessibility_services | tr -d '\r')
A shell settings put secure enabled_accessibility_services null; sleep 2
pref disclosure_agreed --ez value false
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 6
ui_tap "Open accessibility settings" && C+=$(page_clipped Disclosure "Before you turn on GestureMate")
pref disclosure_agreed
A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 4
service_back "$SVCS"
fontscale_back
[ -z "$C" ] && r=ok || r=no
result "settings pages show no clipped text at font scale 2.0" $r "$C"
home

# ---- Try it --------------------------------------------------------------------------------
# Scrolls the open page until text $1 shows; prints its centre.
find_text() {
  local b x1 y1 x2 y2
  for _ in 1 2 3 4 5 6; do
    b=$(ui | tr '>' '\n' | grep -F "text=\"$1" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
    if [ -n "$b" ]; then read -r x1 y1 x2 y2 <<<"$b"; echo "$(((x1 + x2) / 2)) $(((y1 + y2) / 2))"; return 0; fi
    A shell input swipe $CX $((H * 75 / 100)) $CX $((H * 40 / 100)) 300; sleep 1
  done
  return 1
}
# The volume page's card reports a double press and runs nothing (the flashlight stays off).
if rooted; then
  on volume_on; torch_off; T="page missing: $PAGE"
  if gesturemate_page "Use Press a volume key twice" VOLUME && find_text "Try it" >/dev/null; then
    clear_log; presses 115 2
    # The card's result lasts 1.8 s, less than a uiautomator dump takes: the debug build logs it.
    [[ "$(glog)" == *"try it VOLUME hit up=true"* ]] && G=yes || G=no
    torch_on && TO=on || TO=off
    T="card says $G, flashlight $TO"
  fi
  [[ "$T" == "card says yes, flashlight off" ]] && r=ok || r=no
  result "the volume Try it card shows a double press instead of running it" $r "$T"
  torch_off; pref volume_on; home
fi
# The double-tap pad: back to back counts; half as long again past the limit says Too slow. "input
# tap" takes a while to start, so the back-to-back gap measures that, and the slow pair waits the
# rest of the way to about 1.25x the limit. The pad's result lasts 1.8 s, less than a uiautomator
# dump takes: the debug build logs each verdict.
pref double_tap_ms --ei value 600
T="page or pad missing: $PAGE"; HIT=""; SLOW=""
if gesturemate_page "Use Double-tap" DOUBLE_TAP && XY=$(find_text "Double-tap here"); then
  read -r PX PY <<<"$XY"
  clear_log; A shell "input tap $PX $PY; input tap $PX $PY"; sleep 1
  HIT=$(glog | grep -oE "pad HIT [0-9]+ ms" | tail -1)
  G0=$(echo "$HIT" | grep -oE '[0-9]+'); G0=${G0:-200}
  sleep 2.5
  S=$(( 750 - G0 )); [ $S -lt 0 ] && S=0
  clear_log; A shell "input tap $PX $PY; sleep $(printf '0.%03d' $S); input tap $PX $PY"; sleep 1
  SLOW=$(glog | grep -oE "pad TOO_SLOW [0-9]+ ms" | tail -1)
  T="back to back: ${HIT:-no hit} | slow: ${SLOW:-no Too slow}"
fi
[[ -n "$HIT" && -n "$SLOW" ]] && r=ok || r=no
result "the double-tap pad says Too slow just past the limit" $r "$T"
pref double_tap_ms; home

# ---- Pause ---------------------------------------------------------------------------------
# The Quick Settings tile pauses every gesture: a double-tap on Home does nothing until it's
# tapped again. Then pause survives the service restarting, with the handles and bubble hidden.
TILE=com.gesturemate.app/com.gesturemate.app.PauseTile
paused_pref() { A shell run-as com.gesturemate.app cat shared_prefs/gesturemate_device.xml 2>/dev/null | grep -c 'name="paused" value="true"'; }
A shell cmd statusbar add-tile $TILE >/dev/null; sleep 1
home; A shell cmd statusbar click-tile $TILE >/dev/null; sleep 1.5; collapse
P=$(paused_pref); home; clear_log; double_tap; W1=$(wake)
awake; A shell cmd statusbar click-tile $TILE >/dev/null; sleep 1.5; collapse
P2=$(paused_pref); home; clear_log; double_tap; W2=$(wake)
[[ "$P" = 1 && "$W1" = Awake && "$P2" = 0 && "$W2" != Awake ]] && r=ok || r=no
result "the pause tile pauses and resumes, and a paused double-tap doesn't lock" $r "paused=$P then $P2, after taps: $W1 then $W2"
awake
off island_on; on edge_on; on edge_right_on; off edge_left_on; on bubble_on; pref paused --ez value true
SVCS=$(A shell settings get secure enabled_accessibility_services | tr -d '\r')
A shell settings put secure enabled_accessibility_services null; sleep 2
service_back "$SVCS"; home; sleep 1
N=$(( $(frames | awk -v w=$W '$3 == w && $1 > w / 2' | wc -l) + $(bubble | wc -l) ))
off paused; sleep 1.5
N2=$(( $(frames | awk -v w=$W '$3 == w && $1 > w / 2' | wc -l) + $(bubble | wc -l) ))
[[ "$N" = 0 && "$N2" -ge 2 ]] && r=ok || r=no
result "pause survives a restart and keeps the handles and bubble hidden" $r "$N windows paused, $N2 after resume"
A shell cmd statusbar remove-tile $TILE >/dev/null
pref island_on; pref edge_on; pref edge_right_on; pref edge_left_on; pref bubble_on; home

# ---- Status page ------------------------------------------------------------------------
# A gesture set to Do Not Disturb without the access: Home says something needs attention, the
# Status page lists the row, and its Fix opens Android's access screen.
# Notification access brings Do Not Disturb access with it (Android grants both), so the island's
# listener is off for this and put back after.
LST=com.gesturemate.app/com.gesturemate.app.island.IslandListener
LST_ON=$(A shell settings get secure enabled_notification_listeners | grep -c "island.IslandListener")
A shell cmd notification disallow_listener $LST; A shell cmd notification disallow_dnd com.gesturemate.app; sleep 1
on chop_on; pref chop_action --es value DO_NOT_DISTURB
awake; A shell am start --activity-clear-task -n com.gesturemate.app/com.gesturemate.app.MainActivity >/dev/null; sleep 3
ui | grep -qE 'text="[0-9]+ things? needs? attention"' && r=ok || r=no
result "Home's card says something needs attention" $r "$(ui | tr '>' '\n' | grep -oE 'text="[^"]+"' | head -4 | tr '\n' ' ')"
# The same way in as a tapped "Needs access" message.
# NEW_TASK | SINGLE_TOP, as the app's own intent: without SINGLE_TOP the open app just comes forward.
A shell am start -f 0x30000000 -n com.gesturemate.app/com.gesturemate.app.MainActivity --ez com.gesturemate.app.STATUS true >/dev/null; sleep 3
if ui_has "Do Not Disturb access" && ui_tap "Fix"; then
  T=$(top_activity); [[ "$T" == com.android.settings* ]] && r=ok || r=no
else
  T="row or Fix missing: $(ui | tr '>' '\n' | grep -oE 'text="[^"]+"' | head -6 | tr '\n' ' ')"; r=no
fi
result "the Status page lists a missing permission and Fix opens it" $r "$T"
A shell cmd notification allow_dnd com.gesturemate.app; pref chop_action; pref chop_on; home
[ "$LST_ON" -ge 1 ] && A shell cmd notification allow_listener $LST

# Stage 8: each file adds one s8_* function, using the helpers above.
for f in "$(dirname "$0")"/checks/s8-*.sh; do . "$f"; done
s8_motion; s8_edge; s8_widgets; s8_stack; s8_bubble; s8_actions
# Release prep: awake mode's daily budget and pocket release; the testers' recording page.
. "$(dirname "$0")/checks/s9-awake.sh"; s9_awake
. "$(dirname "$0")/checks/s9-record.sh"; s9_record
# Stage 8's phone-only values (widget list, awake consent, button hide/tuck, app shortcuts) were
# written above: none of them may reach the backed-up file.
SET=$(A shell run-as com.gesturemate.app cat shared_prefs/gesturemate.xml 2>/dev/null)
! grep -qE "$DEVICE_KEYS_RE" <<< "$SET" && r=ok || r=no
result "Stage 8's phone-specific values stay out of the backed-up file" $r "settings has: $(grep -oE "$DEVICE_KEYS_RE" <<< "$SET" | tr '\n' ' ')"

# Put back what these checks changed, so later runs start from defaults.
for k in status_bar_in_apps pocket_guard edge_on edge_left_on edge_right_on edge_right_position edge_right_length_dp   bubble_on brightness_slide_on volume_on flip_on put_away_on wave_on motion_lock_screen island_on island_peek_all island_reply island_volume panel_style panel_items panel_strip_columns triple_action; do pref $k; done
dnd_off

C=$(A logcat -d -b crash | grep -c "com.gesturemate.app")
[ "$C" = 0 ] && r=ok || r=no; result "no crashes" $r "$C crash lines"

echo "$FAILED failed"
exit $FAILED
