#!/usr/bin/env bash
# Run on a disposable Android TV emulator, never on a real user's TV.
set -euo pipefail
pkg=com.robonavigators.glowsync
out=tv-smoke
mkdir -p "$out"
adb shell getprop ro.kernel.qemu | tr -d '\r' | grep -qx 1
adb shell pm list features | grep -Fq android.software.leanback
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm clear "$pkg"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
launch() { adb shell am start -W -n "$pkg/.MainActivity"; }
screen_has() {
  local expected="$1" stage="$2"
  for _ in {1..8}; do
    adb shell uiautomator dump /sdcard/glowsync-smoke.xml >/dev/null || true
    adb exec-out cat /sdcard/glowsync-smoke.xml > "$out/$stage.xml" || true
    if grep -Fq "$expected" "$out/$stage.xml"; then
      adb exec-out screencap -p > "$out/$stage.png"
      return
    fi
    sleep 1
  done
  adb exec-out screencap -p > "$out/$stage-failure.png"
  echo "Missing UI text in $stage: $expected" >&2
  return 1
}
trap 'adb logcat -d -s AndroidRuntime > "$out/android-runtime.log" || true' EXIT
launch
screen_has 'Get Started' setup
adb shell input keyevent KEYCODE_DPAD_CENTER
screen_has 'Connect Your Lights' connect
adb shell input keyevent KEYCODE_BACK
screen_has 'Get Started' setup-back

# Seed completed onboarding only on the disposable debug emulator. Do not grant capture.
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" mkdir -p shared_prefs
printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="setup" value="true" /></map>' |
  adb shell "run-as $pkg sh -c 'cat > shared_prefs/glowsync.xml'"
launch
screen_has 'Preview — sync inactive' home
adb shell input keyevent KEYCODE_DPAD_RIGHT
adb shell input keyevent KEYCODE_DPAD_CENTER
screen_has 'WLED IP address or hostname' devices
adb shell input keyevent KEYCODE_BACK
screen_has 'Preview — sync inactive' home-back
