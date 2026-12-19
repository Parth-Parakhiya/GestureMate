#!/bin/bash
# Smoke test of the real, signed, R8-optimised release APK on an emulator. The
# normal emulator suite only runs debug builds (it needs run-as and debug hooks),
# so this is the check that minification did not break anything at runtime.
#
#   ./gradlew assembleRelease            # needs signing/keystore.properties
#   tools/release-smoke.sh [serial] [--boot] [--apk path]
#
#   serial   an already-running emulator (default emulator-5574)
#   --boot   start AVD tapnap_api37_2 headless on port 5574 (and shut it down at the end)
#   --apk    release APK (default app/build/outputs/apk/release/app-release.apk)
#
# It uninstalls any debug build, installs the release build, enables the service,
# walks Home -> every gesture page -> Status -> Search, double-taps the home
# screen and checks the display turned off, then scans logcat for crashes and
# class-lookup errors. Afterwards it reinstalls the debug build if there is one.
# Prints PASS/FAIL/SKIP per step; exits non-zero on any FAIL. Emulators only.
set -u
SDK=${ANDROID_HOME:-/c/Users/parth/AppData/Local/Android/Sdk}
EXE=""; [ -f "$SDK/platform-tools/adb.exe" ] && EXE=".exe"
ADB="$SDK/platform-tools/adb$EXE"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
DEBUG_APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
SERIAL=emulator-5574
AVD=tapnap_api37_2
BOOT=0
EMU=""
FAILED=0
PKG=com.gestura.app
export MSYS_NO_PATHCONV=1
# Windows adb needs Windows-style host paths (no conversion because of the line above).
winpath() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf "%s" "$1"; fi; }

while [ $# -gt 0 ]; do
  case "$1" in
    --boot) BOOT=1 ;;
    --apk) shift; APK="$1" ;;
    emulator-*) SERIAL="$1" ;;
    *) echo "unknown argument: $1"; exit 2 ;;
  esac
  shift
done
case "$SERIAL" in emulator-*) ;; *) echo "FAIL only emulator serials are allowed"; exit 2 ;; esac

A() { "$ADB" -s "$SERIAL" "$@"; }
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAILED=1; }
skip() { echo "SKIP $*"; }

cleanup() { if [ "$BOOT" = 1 ]; then A emu kill >/dev/null 2>&1; [ -n "$EMU" ] && kill "$EMU" 2>/dev/null; fi; }
trap cleanup EXIT INT TERM

[ -f "$APK" ] || { echo "FAIL no release APK at $APK (run ./gradlew assembleRelease)"; exit 1; }

if [ "$BOOT" = 1 ]; then
  PORT=${SERIAL#emulator-}
  "$SDK/emulator/emulator$EXE" -avd $AVD -port "$PORT" -no-window -no-audio -no-boot-anim \
    -no-snapshot -gpu swiftshader_indirect -memory 3072 >/dev/null 2>&1 &
  EMU=$!
fi
for _ in $(seq 1 150); do
  [ "$(A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 2
done
[ "$(A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] || { echo "FAIL boot timeout / no device $SERIAL"; exit 1; }
[ "$BOOT" = 1 ] && sleep 20
echo "device $SERIAL: Android $(A shell getprop ro.build.version.release | tr -d '\r')"

# --- uiautomator helpers ----------------------------------------------------
DUMP=""
dump() {
  A shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  DUMP=$(A shell cat /sdcard/u.xml 2>/dev/null | tr -d '\r' | sed 's/<node/\n<node/g')
}
# centre "x y" of the first node whose text or content-desc equals $1, from $DUMP
find_xy() {
  printf '%s\n' "$DUMP" | grep -F -e " text=\"$1\"" -e " content-desc=\"$1\"" | head -1 \
    | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' \
    | awk '{ printf "%d %d", ($1+$3)/2, ($2+$4)/2 }'
}
has() { printf '%s\n' "$DUMP" | grep -q -F -e " text=\"$1\"" -e " content-desc=\"$1\""; }
# tap the element labelled $1, scrolling the list down (then back to the top) to find it
tap_label() {
  local xy n pass_no
  for pass_no in 1 2; do
    for n in 0 1 2 3 4 5 6; do
      dump; xy=$(find_xy "$1")
      if [ -n "$xy" ]; then A shell input tap $xy; sleep 2; return 0; fi
      A shell input swipe 540 1900 540 800 250; sleep 1
    done
    for n in 1 2 3 4 5 6 7; do A shell input swipe 540 700 540 2200 150; done; sleep 1
  done
  return 1
}
back() { A shell input keyevent KEYCODE_BACK; sleep 1; }
to_home_page() { # back out of any sub page until the Back arrow is gone (Home has none)
  local n
  for n in 1 2 3 4; do dump; has "Back" || return 0; back; done
  return 1
}
wakefulness() { A shell dumpsys power | tr -d '\r' | grep -o 'mWakefulness=[A-Za-z]*' | head -1; }
wake() { A shell input keyevent KEYCODE_WAKEUP; sleep 1; A shell wm dismiss-keyguard; sleep 1; }

# --- install ----------------------------------------------------------------
# A running accessibility service makes uninstall fail, so switch it off first.
A shell settings delete secure enabled_accessibility_services >/dev/null 2>&1
A shell am force-stop $PKG >/dev/null 2>&1
sleep 1
A uninstall $PKG >/dev/null 2>&1
OUT=$(A install "$(winpath "$APK")" 2>&1); if printf "%s" "$OUT" | grep -q Success; then pass "install release APK"; else fail "install release APK: $OUT"; exit 1; fi
if A shell dumpsys package $PKG | grep -q "DEBUGGABLE"; then fail "installed build is debuggable (not a release build)"; else pass "installed build is not debuggable"; fi
A shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
A shell settings put secure enabled_accessibility_services $PKG/$PKG.GesturaService
A shell settings put secure accessibility_enabled 1
A shell settings put system screen_off_timeout 600000
wake
A logcat -c
A shell input keyevent KEYCODE_HOME; sleep 1

# service bound?
sleep 6
if A shell dumpsys accessibility | tr -d '\r' | grep -q "Bound services:.*label=Gestura"; then pass "accessibility service bound"; else fail "accessibility service not bound"; fi

# --- open the app, clear onboarding -----------------------------------------
A shell am start -n $PKG/.MainActivity >/dev/null; sleep 4
for _ in 1 2 3; do
  dump
  if has "Get started"; then tap_label "Get started"
  elif has "Later"; then tap_label "Later"
  elif has "Done"; then tap_label "Done"
  else break; fi
done
dump
if has "Search settings"; then pass "MainActivity shows Home"; else fail "MainActivity did not show Home"; fi

# --- page walk --------------------------------------------------------------
# "tap label|text expected on the opened page"
PAGES=(
  "Double-tap|Double-tap"
  "Edge gestures|Edge gestures"
  "Floating button|Floating button"
  "Slide for brightness|Slide for brightness"
  "Shortcuts panel|Shortcuts panel"
  "Chop chop|Chop chop"
  "Twist twice|Twist twice"
  "Back tap|Back tap"
  "Shake|Shake"
  "Flip to silence|Flip to silence"
  "Put away to lock|Put away to lock"
  "Wave to control music|Wave to control music"
  "Press a volume key twice|Press a volume key twice"
  "Pocket protection|Pocket protection"
  "Island settings|Island"
  "Excluded apps|Search apps"
)
for entry in "${PAGES[@]}"; do
  label=${entry%%|*}; expect=${entry##*|}
  to_home_page || { fail "page $label: could not get back to Home"; continue; }
  if ! tap_label "$label"; then fail "page $label: entry not found on Home"; continue; fi
  dump
  if has "Back" && has "$expect" && ! has "Search settings"; then pass "page $label"; else fail "page $label: did not render (expected \"$expect\")"; fi
done

# Status: tap the status card at the top of Home
to_home_page
for _ in 1 2 3 4 5 6 7; do A shell input swipe 540 700 540 2200 150; done; sleep 1
dump
xy=$(find_xy "Ready"); [ -z "$xy" ] && xy=$(find_xy "Everything is working")
[ -z "$xy" ] && xy="540 860"
A shell input tap $xy; sleep 2; dump
if has "Back" && has "Checks" && has "Recent gestures"; then pass "page Status"; else fail "page Status: did not render"; fi

# Search: tap the search bar, type, expect a result
to_home_page
for _ in 1 2 3 4 5 6 7; do A shell input swipe 540 700 540 2200 150; done; sleep 1
dump; xy=$(find_xy "Search settings"); [ -z "$xy" ] && xy="400 516"
A shell input tap $xy; sleep 2
A shell input text "shake"; sleep 2; dump
if has "Shake" || printf '%s\n' "$DUMP" | grep -q 'text="Motion'; then pass "page Search (query returned a result)"; else fail "page Search: no result for 'shake'"; fi
to_home_page

# --- behaviours -------------------------------------------------------------
A shell input keyevent KEYCODE_HOME; sleep 2
A shell "input tap 540 960; input tap 540 960"; sleep 3
W=$(wakefulness)
case "$W" in
  mWakefulness=Asleep|mWakefulness=Dozing) pass "double-tap on home screen turned the screen off ($W)" ;;
  *) fail "double-tap on home screen did not turn the screen off ($W)" ;;
esac
wake; sleep 1
A shell input keyevent KEYCODE_HOME; sleep 1

skip "shortcuts panel / edge swipe behaviour: both are off by default and enabling them needs overlay-permission and drag steps that can't be driven reliably from plain uiautomator taps; their pages are walked above"

# --- crash check ------------------------------------------------------------
LOG=$(A logcat -d 2>/dev/null | tr -d '\r')
CRASH=$(printf '%s\n' "$LOG" | grep -A4 "FATAL EXCEPTION" | grep -E "Process: $PKG|$PKG" )
if [ -z "$CRASH" ]; then pass "no FATAL EXCEPTION in $PKG"; else fail "FATAL EXCEPTION in $PKG"; printf '%s\n' "$CRASH" | head -10; fi
CLS=$(printf '%s\n' "$LOG" | grep -E "ClassNotFoundException|NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError" | grep "com.gestura")
if [ -z "$CLS" ]; then pass "no class/method lookup errors for com.gestura"; else fail "class/method lookup errors"; printf '%s\n' "$CLS" | head -10; fi
PID=$(A shell pidof $PKG | tr -d '\r')
if [ -n "$PID" ]; then pass "app process alive (pid $PID)"; else fail "app process not running"; fi

# --- restore debug build ----------------------------------------------------
if [ -f "$DEBUG_APK" ]; then
  A shell settings delete secure enabled_accessibility_services >/dev/null 2>&1
  A shell am force-stop $PKG >/dev/null 2>&1; sleep 1
  A uninstall $PKG >/dev/null 2>&1
  OUT=$(A install "$(winpath "$DEBUG_APK")" 2>&1); if printf "%s" "$OUT" | grep -q Success; then echo "restored debug build"; else echo "WARN could not reinstall debug build"; fi
else
  echo "no debug APK at $DEBUG_APK: left the release build installed"
fi

echo
if [ "$FAILED" = 0 ]; then echo "RELEASE SMOKE: PASS"; else echo "RELEASE SMOKE: FAIL"; fi
exit $FAILED
