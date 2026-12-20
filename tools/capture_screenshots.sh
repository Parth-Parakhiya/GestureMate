#!/bin/bash
# Raw emulator captures for the Play Store screenshots: the 8 scenes in one language.
#
#   ADB=/path/to/adb tools/capture_screenshots.sh <serial> <locale> [out dir]
#   locale: en-US de-DE es-ES fr-FR hi-IN ja-JP pt-BR (the store/listings folder names)
#   out dir: defaults to build/screenshots-raw/<locale> (git-ignored)
#
# Then frame them (caption + phone) with: python tools/store_screenshots.py build/screenshots-raw store/screenshots
#
# Needs an emulator that is already booted (1080x2400, 420 dpi) with the debug build installed and
# GestureMate's accessibility service on. It refuses any serial that is not an emulator. At the end it puts
# back what it changed: app locale, UI mode, lock screen setting, accessibility and notification
# listener lists, POST_NOTIFICATIONS, demo-mode status bar, battery state and the gesture settings it
# toggles. Not undone: `appwidget grantbind` (no revoke command; harmless on a debug emulator).
# Scenes: welcome (onboarding page 1), home, motion (home scrolled to the Motion section), stack
# (the island's card stack: a song and a widget), panel (shortcuts panel from an edge swipe and
# hold), bubble (floating button's long-press menu), edge (the Edge gestures page), privacy (the
# bottom of home). Light theme, demo-mode status bar.
set -u
SERIAL=${1:?usage: capture_screenshots.sh <serial> <locale> [out dir]}
LOCALE=${2:?usage: capture_screenshots.sh <serial> <locale> [out dir]}
ADB=${ADB:-adb}
export MSYS_NO_PATHCONV=1
case "$LOCALE" in
  en-US) TAG=en-US ;; de-DE) TAG=de ;; es-ES) TAG=es ;; fr-FR) TAG=fr ;; hi-IN) TAG=hi ;; ja-JP) TAG=ja ;; pt-BR) TAG=pt-BR ;;
  *) echo "unknown locale $LOCALE"; exit 1 ;;
esac
# The home page's "Motion" section heading in each language (res/values-xx/strings_gestures.xml).
case "$LOCALE" in
  en-US) MOTION=Motion ;; de-DE) MOTION=Bewegung ;; es-ES) MOTION=Movimiento ;; fr-FR) MOTION=Mouvement ;;
  hi-IN) MOTION=हलचल ;; ja-JP) MOTION=モーション ;; pt-BR) MOTION=Movimento ;;
esac
OUT=${3:-$(dirname "$0")/../build/screenshots-raw/$LOCALE}
mkdir -p "$OUT"
A() { "$ADB" -s "$SERIAL" "$@"; }
# Only ever an emulator: this turns the lock screen off and changes system settings.
case "$SERIAL" in
  emulator-*) ;;
  *) echo "refusing $SERIAL: not an emulator serial"; exit 1 ;;
esac
for prop in ro.kernel.qemu ro.boot.qemu; do
  [ "$(A shell getprop $prop | tr -d '\r')" = 1 ] && IS_EMU=1
done
[ "${IS_EMU:-}" = 1 ] || { echo "refusing $SERIAL: not running as an emulator (qemu property is not 1)"; exit 1; }
APP=com.gesturemate.app
SVC=$APP/com.gesturemate.app.GestureMateService
pref() { A shell am broadcast -n $APP/.DebugPrefsReceiver --es key "$1" "${@:2}" >/dev/null; sleep 0.5; }
on()  { pref "$1" --ez value true; }
off() { pref "$1" --ez value false; }
ibr() { A shell am broadcast -n $APP/.DebugPrefsReceiver "$@" >/dev/null; sleep 0.8; }
# A display that went to sleep captures as solid black, so a shot is taken only while it is awake.
awake() { A shell dumpsys power | grep -q "mWakefulness=Awake"; }
shot() {
  awake || { A shell input keyevent KEYCODE_WAKEUP; sleep 1.5; }
  awake || { echo "  $1: FAILED, the display will not wake"; exit 1; }
  A exec-out screencap -p > "$OUT/$1.png"; echo "  $1"
}
home() { A shell input keyevent KEYCODE_HOME; sleep 1.5; }
fresh_app() { A shell am start --activity-clear-task -n $APP/.MainActivity >/dev/null; sleep 3.5; }
demo() { A shell am broadcast -a com.android.systemui.demo "$@" >/dev/null; }
# Scrolls the home page until the heading "$1" sits at about y=380 (just under the top bar), so the
# section starts at the same place in every language. Slow drags, so there is no fling to overshoot.
scroll_to() {
  local y d _
  for _ in 1 2 3 4 5 6; do
    A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    y=$(A exec-out cat /sdcard/ui.xml | grep -oE "text=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]" | grep -oE ',[0-9]+\]$' | tr -dc 0-9 | head -c 5)
    [ -z "$y" ] && { A shell input swipe 540 1800 540 1000 1200; sleep 1; continue; }
    d=$((y - 380))
    [ ${d#-} -lt 25 ] && return 0
    [ $d -gt 1500 ] && d=1500; [ $d -lt -1500 ] && d=-1500
    A shell input swipe 540 1700 540 $((1700 - d)) 1200; sleep 1
  done
}
# A fresh boot may already have timed the display out: wake it before the first scene.
A shell input keyevent KEYCODE_WAKEUP; sleep 1; A shell wm dismiss-keyguard; sleep 1
swipe_up() { A shell input swipe 540 $1 540 $2 400; sleep 0.8; }

# Gesture/app prefs the run touches: the old value (or none) is read first and put back at the end.
PREF_KEYS="island_on edge_on edge_left_on edge_right_on bubble_on chop_on twist_on island_collapse_s edge_right_position edge_right_length_dp onboarded"
pref_save() {
  local line
  line=$(A shell run-as $APP sh -c 'cat shared_prefs/*.xml' 2>/dev/null | tr -d '\r' | grep -E "name=\"$1\"" | head -1)
  printf -v "SAVED_$1" '%s' "$line"
}
pref_restore() {
  local var="SAVED_$1" line type val
  line=${!var}
  if [ -z "$line" ]; then pref "$1"; return; fi   # was unset: delete it
  type=$(sed -E 's/.*<(boolean|int).*/\1/' <<< "$line")
  val=$(sed -E 's/.*value="([^"]*)".*/\1/' <<< "$line")
  case "$type" in boolean) pref "$1" --ez value "$val" ;; int) pref "$1" --ei value "$val" ;; *) pref "$1" ;; esac
}
# Settings values: "null" means unset, which is put back as a delete.
setting_get() { A shell settings get "$1" "$2" | tr -d '\r'; }
setting_put() { if [ "$3" = null ] || [ -z "$3" ]; then A shell settings delete "$1" "$2" >/dev/null; else A shell settings put "$1" "$2" "$3"; fi; }

OLD_LOCALES=$(A shell cmd locale get-app-locales $APP | tr -d '\r' | grep -oE '\[[^]]*\]' | tr -d '[]' | head -1)
OLD_NIGHT=$(A shell cmd uimode night | tr -d '\r' | sed -E 's/.*: *//')
OLD_LOCK_DISABLED=$(A shell locksettings get-disabled | tr -d '\r' | grep -oE 'true|false' | head -1)
OLD_A11Y=$(setting_get secure enabled_accessibility_services)
OLD_A11Y_ON=$(setting_get secure accessibility_enabled)
OLD_LISTENERS=$(setting_get secure enabled_notification_listeners)
OLD_DEMO=$(setting_get global sysui_demo_allowed)
A shell dumpsys package $APP | grep -q "POST_NOTIFICATIONS: granted=true" && OLD_POST_NOTIF=1 || OLD_POST_NOTIF=0
for k in $PREF_KEYS; do pref_save $k; done

# Puts back what this run changed.
cleanup() {
  trap - EXIT
  A shell "input motionevent UP 1000 1200" >/dev/null 2>&1   # a touch left held by an aborted run
  demo -e command exit
  setting_put global sysui_demo_allowed "$OLD_DEMO"
  ibr --ez island_media false; pref island_widgets
  for k in $PREF_KEYS; do pref_restore $k; done
  A shell dumpsys battery reset >/dev/null
  [ "$OLD_POST_NOTIF" = 1 ] || A shell pm revoke $APP android.permission.POST_NOTIFICATIONS 2>/dev/null
  setting_put secure enabled_notification_listeners "$OLD_LISTENERS"
  setting_put secure enabled_accessibility_services "$OLD_A11Y"
  setting_put secure accessibility_enabled "$OLD_A11Y_ON"
  A shell locksettings set-disabled "${OLD_LOCK_DISABLED:-false}" >/dev/null
  [ -n "$OLD_NIGHT" ] && A shell cmd uimode night "$OLD_NIGHT" >/dev/null
  if [ -n "$OLD_LOCALES" ]; then A shell cmd locale set-app-locales $APP --locales "$OLD_LOCALES"; else A shell cmd locale set-app-locales $APP; fi
}
trap cleanup EXIT
trap "exit 130" INT TERM

echo "== $LOCALE ($TAG) on $SERIAL"
A shell cmd uimode night no >/dev/null
A shell cmd locale set-app-locales $APP --locales $TAG
A shell settings put secure enabled_accessibility_services $SVC
A shell settings put secure accessibility_enabled 1
A shell pm grant $APP android.permission.POST_NOTIFICATIONS 2>/dev/null
A shell cmd notification allow_listener $APP/com.gesturemate.app.island.IslandListener
A shell appwidget grantbind --package $APP
A shell locksettings set-disabled true >/dev/null
A shell dumpsys battery unplug   # no charging card on the island, no bolt in the status bar
A shell settings put global sysui_demo_allowed 1
demo -e command enter
demo -e command clock -e hhmm 1200
demo -e command battery -e level 100 -e plugged false
demo -e command network -e wifi show -e level 4 -e mobile show -e datatype none -e level 4 -e fully true
demo -e command notifications -e visible false
sleep 1
# Known starting point: gestures at their defaults, nothing overlaying the screen.
for k in island_on edge_on edge_left_on edge_right_on bubble_on; do pref $k; done
pref island_widgets
pref island_collapse_s --ei value 600   # an open stack closes after 6 s by default; the shot takes longer

# 1 welcome: the first onboarding page.
# (With the service on, GestureMate skips the intro for what it takes to be an existing user.)
A shell settings delete secure enabled_accessibility_services; sleep 3
pref onboarded --ez value false
home; fresh_app; shot welcome
A shell settings put secure enabled_accessibility_services $SVC

# 2 home, 3 motion section, 8 privacy note (bottom).
pref onboarded --ez value true
fresh_app; shot home
on chop_on; on twist_on   # two gestures on, so the section isn't all "Off"
fresh_app; scroll_to "$MOTION"; sleep 1; shot motion
pref chop_on; pref twist_on
for _ in 1 2 3 4 5 6 7 8; do swipe_up 1900 500; done; sleep 1; shot privacy

# 4 the island stack: a song and a widget, opened by tapping the pill.
home
on island_on; sleep 2
ibr --ez island_media true --es island_media_title "'Lantern Season'" --es island_media_artist "'Pale Harbor'"
ibr --es island_widget com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider
sleep 1.5
A shell input tap 540 64; sleep 2.5
shot stack
A shell input keyevent KEYCODE_BACK; sleep 1
ibr --ez island_media false; pref island_widgets; off island_on; home

# 5 the shortcuts panel: swipe in from the right edge handle and hold.
pref edge_right_position --ei value 500; pref edge_right_length_dp --ei value 200
on edge_on; on edge_right_on; sleep 2
A shell "input motionevent DOWN 1077 1200; input motionevent MOVE 1050 1200; input motionevent MOVE 923 1200; input motionevent MOVE 1000 1200"
sleep 1.8; shot panel
A shell "input motionevent UP 1000 1200"; sleep 1
A shell input tap 540 2300; sleep 1.5   # outside the card closes it
off edge_on; off edge_right_on; home

# 6 the floating button's menu: long press (its default long action).
on bubble_on; home; sleep 2
A shell input swipe 990 1033 990 1033 900; sleep 2
shot bubble
A shell input tap 540 2300; sleep 1
off bubble_on; home

# 7 the Edge gestures page, with edge gestures on.
on edge_on; on edge_left_on; on edge_right_on; sleep 1.5
ibr --es open_settings EDGE; sleep 3.5
shot edge
off edge_on; off edge_left_on; off edge_right_on
pref edge_on; pref edge_left_on; pref edge_right_on; pref edge_right_position; pref edge_right_length_dp
home
echo "done: $OUT"
