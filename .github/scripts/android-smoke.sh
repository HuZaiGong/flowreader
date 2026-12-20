#!/usr/bin/env bash
# Installs the debug APK on the running emulator, launches MainActivity cold, and fails if the
# process dies, the activity is not resumed, or a fatal exception/ANR is logged. Artifacts are
# written to the directory passed as the second argument for upload on both success and failure.
set -euo pipefail

APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
ARTIFACTS="${2:-smoke-artifacts}"
PACKAGE="com.flowreader.app"
ACTIVITY="$PACKAGE/.MainActivity"

mkdir -p "$ARTIFACTS"

adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell input keyevent 82 >/dev/null 2>&1 || true

adb install -r "$APK"

adb logcat -c
START_OUTPUT="$(adb shell am start -W -n "$ACTIVITY")"
printf '%s\n' "$START_OUTPUT" | tee "$ARTIFACTS/am-start.txt"
printf '%s\n' "$START_OUTPUT" | grep -q "Status: ok"

PID=""
for _ in $(seq 1 30); do
    PID="$(adb shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r' | awk '{print $1}')"
    if [ -n "$PID" ]; then
        break
    fi
    sleep 1
done
if [ -z "$PID" ]; then
    echo "FlowReader process did not start" >&2
    adb logcat -d > "$ARTIFACTS/logcat.txt" || true
    exit 1
fi
echo "FlowReader pid: $PID" | tee "$ARTIFACTS/pid.txt"

sleep 3
if ! adb shell pidof "$PACKAGE" | tr -d '\r' | grep -qw "$PID"; then
    echo "FlowReader process died after launch" >&2
    adb logcat -d > "$ARTIFACTS/logcat.txt" || true
    exit 1
fi

FOCUS="$(adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 5 || true)"
printf '%s\n' "$FOCUS" > "$ARTIFACTS/focused-activity.txt"
if ! printf '%s\n' "$FOCUS" | grep -q "$PACKAGE"; then
    echo "FlowReader is not the resumed activity" >&2
    adb logcat -d > "$ARTIFACTS/logcat.txt" || true
    exit 1
fi

adb logcat -d --pid="$PID" > "$ARTIFACTS/logcat.txt" || true
if grep -E "FATAL EXCEPTION|ANR in $PACKAGE" "$ARTIFACTS/logcat.txt"; then
    echo "Fatal exception or ANR detected in FlowReader logcat" >&2
    exit 1
fi

adb exec-out screencap -p > "$ARTIFACTS/main-activity.png" || true
echo "Smoke test passed"
