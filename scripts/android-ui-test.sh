#!/usr/bin/env bash
# Runs the :app Compose UI tests (android/app/src/androidTest) on the dial36 emulator only.
# Usage: scripts/android-ui-test.sh [github|play]
# Boots dial36 when it is not running (and stops it afterwards), never touches another device:
# adb and Gradle get the emulator's serial (ANDROID_SERIAL), so a phone on USB or wireless ADB is left alone.
set -euo pipefail
flavor=${1:-github}
case "$flavor" in github) variant=Github ;; play) variant=Play ;; *) echo 'Usage: android-ui-test.sh [github|play]' >&2; exit 2 ;; esac
root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
adb="$sdk/platform-tools/adb"
emulator="$sdk/emulator/emulator"
serial=
started=false
cleanup() {
    if $started; then "$adb" -s "$serial" emu kill >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
while read -r candidate state; do
    [[ "$candidate" == emulator-* && "$state" == device ]] || continue
    if "$adb" -s "$candidate" emu avd name | tr -d '\r' | head -n 1 | awk '$0 == "dial36" { found=1 } END { exit !found }'; then
        serial=$candidate
        break
    fi
done < <("$adb" devices)
if [[ -z "$serial" ]]; then
    port=5554
    while "$adb" devices | awk '{print $1}' | grep -qx "emulator-$port"; do port=$((port + 2)); done
    serial="emulator-$port"
    "$emulator" -avd dial36 -port "$port" -no-snapshot-save -no-audio -no-window >"${TMPDIR:-/tmp}/dial36-ui-test.log" 2>&1 &
    started=true
fi
for ((attempt=0; attempt<180; attempt++)); do
    if [[ $("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]; then break; fi
    sleep 1
done
[[ $("$adb" -s "$serial" shell getprop sys.boot_completed | tr -d '\r') == 1 ]]
export ANDROID_SERIAL="$serial"
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
cd "$root/android"
status=0
./gradlew ":app:connected${variant}DebugAndroidTest" || status=$?
results="$root/android/app/build/outputs/androidTest-results/connected/debug/flavors/$flavor"
# Totals from the JUnit XML of this run (one file per device).
for xml in "$results"/*.xml; do
    [[ -f "$xml" ]] || continue
    sed -n 's/.*<testsuites tests="\([0-9]*\)" failures="\([0-9]*\)" errors="\([0-9]*\)" skipped="\([0-9]*\)".*/tests \1, failures \2, errors \3, skipped \4/p' "$xml" | head -n 1
    awk '/<testcase / { match($0, /name="[^"]*"/); n = substr($0, RSTART + 6, RLENGTH - 7); match($0, /classname="[^"]*"/); k = substr($0, RSTART + 11, RLENGTH - 12) } /<failure/ { print "FAILED " k "." n }' "$xml"
done
echo "Report: $root/android/app/build/reports/androidTests/connected/debug/flavors/$flavor/index.html"
if (( status == 0 )); then echo "Android UI tests passed: $flavor on $serial"; else echo "Android UI tests FAILED: $flavor on $serial (exit $status)" >&2; fi
exit "$status"
