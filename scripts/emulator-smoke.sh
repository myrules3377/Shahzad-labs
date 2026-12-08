#!/usr/bin/env bash
set -Eeuo pipefail

EVIDENCE_DIR="${GITHUB_WORKSPACE:-$PWD}/emulator-evidence"
mkdir -p "$EVIDENCE_DIR"

adb wait-for-device
BOOTED=""
for attempt in $(seq 1 180); do
  BOOTED="$(adb shell getprop sys.boot_completed | tr -d '\r')"
  if [[ "$BOOTED" == "1" ]]; then
    break
  fi
  sleep 2
done
if [[ "$BOOTED" != "1" ]]; then
  echo "Emulator did not finish booting within 6 minutes."
  adb logcat -d -t 3000 > "$EVIDENCE_DIR/boot-failure-logcat.txt" || true
  exit 1
fi

APK="$(find "$GITHUB_WORKSPACE/apk" -type f -name '*.apk' -print -quit)"
echo "APK candidate: ${APK:-NOT_FOUND}"
test -n "$APK"
test -s "$APK"

adb install -r "$APK"
adb shell pm path com.shahzad.intelligentai

SDK_LEVEL="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
if [[ "$SDK_LEVEL" -ge 33 ]]; then
  adb shell pm grant com.shahzad.intelligentai android.permission.POST_NOTIFICATIONS || true
fi

for round in $(seq 1 10); do
  echo "Cold-start stability pass $round/10"
  adb shell am force-stop com.shahzad.intelligentai || true
  if ! adb logcat -c >/dev/null 2>&1; then
    echo "Warning: emulator could not clear logcat buffers; continuing with captured diagnostics."
  fi
  START_OUTPUT="$(adb shell am start -W -n com.shahzad.intelligentai/.MainActivity)"
  printf '%s\n' "$START_OUTPUT" | tee "$EVIDENCE_DIR/start-$round.txt"
  printf '%s\n' "$START_OUTPUT" | grep -F "Status: ok"

  PID=""
  for attempt in $(seq 1 20); do
    PID="$(adb shell pidof com.shahzad.intelligentai | tr -d '\r')"
    [[ -n "$PID" ]] && break
    sleep 1
  done
  if [[ -z "$PID" ]]; then
    adb logcat -d -t 5000 > "$EVIDENCE_DIR/crash-logcat-$round.txt" || true
    echo "App process did not remain alive after launch on pass $round."
    exit 1
  fi
  sleep 2

  LOG="$(adb logcat -d -t 5000)"
  printf '%s\n' "$LOG" > "$EVIDENCE_DIR/logcat-$round.txt"
  if printf '%s\n' "$LOG" | grep -F "Process: com.shahzad.intelligentai"; then
    echo "Android app crash detected on pass $round."
    exit 1
  fi
  if printf '%s\n' "$LOG" | grep -F "ANR in com.shahzad.intelligentai"; then
    echo "Android app ANR detected on pass $round."
    exit 1
  fi

  RESUMED="$(adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true)"
  printf '%s\n' "$RESUMED" | tee "$EVIDENCE_DIR/resumed-$round.txt"
  printf '%s\n' "$RESUMED" | grep -F "com.shahzad.intelligentai"
done

adb exec-out screencap -p > "$EVIDENCE_DIR/home.png"
test -s "$EVIDENCE_DIR/home.png"
adb shell dumpsys package com.shahzad.intelligentai > "$EVIDENCE_DIR/package-dump.txt"
echo "PASS: APK installed; MainActivity resumed on ten cold starts; no app crash/ANR detected."
