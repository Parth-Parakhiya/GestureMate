#!/usr/bin/env bash
# Standby battery tool: snapshot and compare battery stats over an overnight run.
# Read-only on the device: it only dumps; it never clears or toggles battery stats.
#   standby-drain.sh snapshot <label>
#   standby-drain.sh compare <dirA> <dirB>
#   standby-drain.sh selftest
# Device: $ANDROID_SERIAL, else the first device adb lists.
set -u
PKG=com.gestura.app
OUT_ROOT=battery-runs

adb_cmd() {
  if [ -n "${ANDROID_SERIAL:-}" ]; then adb -s "$ANDROID_SERIAL" "$@"; else adb "$@"; fi
}

snapshot() {
  local label=${1:?usage: snapshot <label>}
  local dir="$OUT_ROOT/$(date +%Y-%m-%d-%H%M)-$label"
  mkdir -p "$dir"
  adb_cmd shell dumpsys batterystats --checkin > "$dir/checkin.txt"
  adb_cmd shell dumpsys batterystats --charged "$PKG" > "$dir/app.txt"
  adb_cmd shell dumpsys battery > "$dir/charge.txt"
  adb_cmd shell dumpsys sensorservice > "$dir/sensors.txt"
  adb_cmd shell dumpsys power > "$dir/power.txt"
  { adb_cmd shell date +%s; adb_cmd shell cat /proc/uptime; } | tr -d '\r' > "$dir/time.txt"
  adb_cmd shell cmd package list packages -U "$PKG" | tr -d '\r' > "$dir/uid.txt"
  echo "snapshot written to $dir"
}

# first number after a "<key>: " style label in a file, empty if missing
charge_counter() { sed -n 's/^[[:space:]]*Charge counter:[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$1/charge.txt" 2>/dev/null | head -1; }
epoch() { { tr -d "\r" < "$1/time.txt"; } 2>/dev/null | head -1; }
uid_of() { sed -n 's/.*uid:\([0-9][0-9]*\).*/\1/p' "$1/uid.txt" 2>/dev/null | head -1; }

# sum a numeric checkin field for one uid: sumfield <file> <uid> <kind> <field-index> [name-col-skip]
# prints the sum, or nothing when there is no matching line
sum_lines() { # file uid kind col1 [col2]
  awk -F, -v uid="$2" -v kind="$3" -v c1="$4" -v c2="${5:-0}" '
    $2==uid && $3=="l" && $4==kind {
      if (c1+0 <= NF && $c1 ~ /^[0-9]+$/) { s += $c1; n++ }
      if (c2+0 > 0 && c2+0 <= NF && $c2 ~ /^[0-9]+$/) { t += $c2 }
    }
    END { if (n) printf "%d %d %d\n", s, t, n }' "$1" 2>/dev/null
}

# per-hour rate with one decimal; "n/a" when either input is missing
rate() { # value hours
  if [ -z "$1" ] || [ -z "$2" ]; then echo "n/a"; return; fi
  awk -v v="$1" -v h="$2" 'BEGIN { if (h > 0) printf "%.1f", v / h; else print "n/a" }'
}

delta() { # a b  (b - a), "" if either missing
  if [ -z "$1" ] || [ -z "$2" ]; then return; fi
  echo $(( $2 - $1 ))
}

compare() {
  local a=${1:?usage: compare <dirA> <dirB>} b=${2:?usage: compare <dirA> <dirB>}
  local ta tb hours="" uid
  ta=$(epoch "$a"); tb=$(epoch "$b")
  case "$ta$tb" in
    ''|*[!0-9]*) ;;
    *) hours=$(awk -v a="$ta" -v b="$tb" 'BEGIN { if (b > a) printf "%.2f", (b - a) / 3600 }') ;;
  esac
  echo "elapsed hours: ${hours:-n/a}"

  local ca cb drop=""
  ca=$(charge_counter "$a"); cb=$(charge_counter "$b")
  drop=$(delta "$cb" "$ca")
  echo "charge counter drop (uAh): ${drop:-n/a}"
  echo "charge counter drop (uAh/h): $(rate "$drop" "$hours")"

  uid=$(uid_of "$b"); [ -n "$uid" ] || uid=$(uid_of "$a")
  if [ -z "$uid" ]; then
    echo "Gestura uid: n/a"
    echo "cpu ms/h: n/a"; echo "wake locks per hour: n/a"; echo "wake lock ms/h: n/a"; echo "sensor ms/h: n/a"
    return 0
  fi
  echo "Gestura uid: $uid"

  local sa sb
  # cpu: 9,uid,l,cpu,userMs,systemMs  -> user + system
  sa=$(sum_lines "$a/checkin.txt" "$uid" cpu 5 6); sb=$(sum_lines "$b/checkin.txt" "$uid" cpu 5 6)
  local cpu=""
  if [ -n "$sa" ] && [ -n "$sb" ]; then
    set -- $sa; local au=$1 as=$2; set -- $sb
    cpu=$(( ($1 + $2) - (au + as) ))
  fi
  echo "cpu ms/h: $(rate "$cpu" "$hours")"

  # wl: 9,uid,l,wl,name,fullMs,f,count,partialMs,p,count  (per wake lock name)
  local wa wb wt="" wc="" wn=""
  wa=$(awk -F, -v uid="$uid" '$2==uid && $3=="l" && $4=="wl" { f+=$6; p+=$9; c+=$8+$11; n++ } END { if (n) printf "%d %d\n", f+p, c }' "$a/checkin.txt" 2>/dev/null)
  wb=$(awk -F, -v uid="$uid" '$2==uid && $3=="l" && $4=="wl" { f+=$6; p+=$9; c+=$8+$11; n++ } END { if (n) printf "%d %d\n", f+p, c }' "$b/checkin.txt" 2>/dev/null)
  if [ -n "$wa" ] && [ -n "$wb" ]; then
    set -- $wa; local at=$1 ac=$2; set -- $wb
    wt=$(( $1 - at )); wc=$(( $2 - ac ))
  fi
  echo "wake locks per hour: $(rate "$wc" "$hours")"
  echo "wake lock ms/h: $(rate "$wt" "$hours")"

  # sr: 9,uid,l,sr,handle,timeMs,count
  local ra rb st=""
  ra=$(sum_lines "$a/checkin.txt" "$uid" sr 6); rb=$(sum_lines "$b/checkin.txt" "$uid" sr 6)
  if [ -n "$ra" ] && [ -n "$rb" ]; then
    set -- $ra; local x=$1; set -- $rb; st=$(( $1 - x ))
  fi
  echo "sensor ms/h: $(rate "$st" "$hours")"
}

selftest() {
  local here; here=$(cd "$(dirname "$0")" && pwd)
  local bad
  bad=$(grep -nE "batterystats[^|]*(--re""set|enab""le|disab""le)" "$here/standby-drain.sh" || true)
  if [ -n "$bad" ]; then echo "selftest FAILED: forbidden batterystats call:"; echo "$bad"; return 1; fi
  local out; out=$(compare "$here/testdata/drain/a" "$here/testdata/drain/b") || { echo "selftest FAILED: compare errored"; return 1; }
  local want
  for want in "elapsed hours: 8.00" "charge counter drop (uAh): 16000" "charge counter drop (uAh/h): 2000.0" \
              "Gestura uid: 10123" "cpu ms/h: 112.5" "wake locks per hour: 5.0" "wake lock ms/h: 1500.0" "sensor ms/h: 250.0"; do
    case "$out" in *"$want"*) ;; *) echo "selftest FAILED: missing '$want'"; echo "$out"; return 1 ;; esac
  done
  out=$(compare "$here/testdata/drain/a" "$here/testdata/drain/missing") || { echo "selftest FAILED: compare errored on missing dir"; return 1; }
  case "$out" in *"elapsed hours: n/a"*) ;; *) echo "selftest FAILED: missing dir not n/a"; return 1 ;; esac
  echo "selftest ok"
}

case "${1:-}" in
  snapshot) shift; snapshot "$@" ;;
  compare) shift; compare "$@" ;;
  selftest) selftest ;;
  *) echo "usage: $0 snapshot <label> | compare <dirA> <dirB> | selftest" >&2; exit 2 ;;
esac
