#!/usr/bin/env bash
# Spike 0.1: installs the probe on an emulator, runs it, and prints its report and the runtime's complaints.
# Usage: run-on-emulator.sh <avd-name> <debug|release> [port]
# Starts its own emulator on the given port and stops it again.
set -u
AVD="${1:?avd name}"; VARIANT="${2:?debug or release}"; PORT="${3:-5584}"
HERE="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-$(cygpath -u "$LOCALAPPDATA")/Android/Sdk}"; SDK="$(cygpath -u "$SDK" 2>/dev/null || echo "$SDK")"
EMU="$SDK/emulator/emulator"; ADB="$SDK/platform-tools/adb"; SER="emulator-$PORT"
APK="$HERE/build/outputs/apk/$VARIANT/toolchain-probe-$VARIANT.apk"
PKG=org.opendashboard.spike.toolchain
[ -f "$APK" ] || { echo "missing $APK"; exit 1; }

"$EMU" -avd "$AVD" -no-window -no-audio -no-boot-anim -no-snapshot -port "$PORT" > "$HERE/build/emulator-$PORT.log" 2>&1 &
EPID=$!
stop() { "$ADB" -s "$SER" emu kill >/dev/null 2>&1; sleep 2; kill "$EPID" 2>/dev/null; }
trap stop EXIT

for i in $(seq 1 120); do
  B=$("$ADB" -s "$SER" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')
  [ "$B" = "1" ] && break
  kill -0 "$EPID" 2>/dev/null || { echo "emulator exited"; tail -20 "$HERE/build/emulator-$PORT.log"; exit 1; }
  sleep 3
done
[ "$B" = "1" ] || { echo "emulator did not boot"; exit 1; }
sleep 5
echo "== $AVD: api $("$ADB" -s "$SER" shell getprop ro.build.version.sdk | tr -d '\r'), release $("$ADB" -s "$SER" shell getprop ro.build.version.release | tr -d '\r'), variant $VARIANT"
"$ADB" -s "$SER" uninstall "$PKG" >/dev/null 2>&1
"$ADB" -s "$SER" install -r "$APK" 2>&1 | tr -d '\r' | tail -1
"$ADB" -s "$SER" logcat -c
"$ADB" -s "$SER" shell am start -W -n "$PKG/.ProbeActivity" 2>&1 | tr -d '\r' | grep -E "Status|TotalTime|Error"
for i in $(seq 1 90); do
  "$ADB" -s "$SER" logcat -d -s ODProbe:I 2>/dev/null | grep -q "ODProbe.*DONE" && break
  "$ADB" -s "$SER" logcat -d 2>/dev/null | grep -q "FATAL EXCEPTION" && break
  sleep 2
done
echo "-- probe report"
"$ADB" -s "$SER" logcat -d -s ODProbe:I 2>/dev/null | tr -d '\r' | sed -E 's/^.*ODProbe *(\([ 0-9]+\))?: //' | grep -v "^-----"
echo "-- runtime complaints about this app (verifier, missing classes, crashes)"
PID=$("$ADB" -s "$SER" shell ps 2>/dev/null | tr -d '\r' | grep "$PKG" | awk '{print $2}' | head -1)
"$ADB" -s "$SER" logcat -d 2>/dev/null | tr -d '\r' | grep -E "FATAL EXCEPTION|VerifyError|NoClassDefFoundError|NoSuchMethodError|VFY|Could not find (class|method)|Rejecting|unable to resolve|Unable to resolve" | grep -E "\( *${PID:-none}\)|${PID:-none} |$PKG|AndroidRuntime" | sed -E 's/^[0-9-]+ [0-9:.]+ *//' | sort | uniq -c | sort -rn | head -40
echo "-- end"
