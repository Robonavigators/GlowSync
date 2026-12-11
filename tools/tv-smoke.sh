#!/usr/bin/env bash
# Run on a disposable Android TV emulator, never on a real user's TV.
set -euo pipefail
pkg=com.robonavigators.glowsync
out="${GLOWSYNC_TV_SMOKE_OUT:-tv-smoke}"
mkdir -p "$out"
adb shell getprop ro.kernel.qemu | tr -d '\r' | grep -qx 1
adb shell pm list features | grep -Fq android.software.leanback
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm clear "$pkg"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
launch() { adb shell am start -W -n "$pkg/.MainActivity"; }
dump_screen() {
  local path="$1"
  # A failed dump must not let a previous screen's XML satisfy this attempt.
  timeout 8 adb shell rm -f /sdcard/glowsync-smoke.xml >/dev/null &&
    timeout 10 adb shell uiautomator dump /sdcard/glowsync-smoke.xml >/dev/null &&
    timeout 8 adb exec-out cat /sdcard/glowsync-smoke.xml > "$path"
}
has_remote_focus() {
  python3 - "$1" "$2" <<'PY_FOCUS'
import sys
from xml.etree import ElementTree

try:
    tree = ElementTree.parse(sys.argv[1])
except (OSError, ElementTree.ParseError):
    sys.exit(1)

label = sys.argv[2]
for node in tree.iter("node"):
    if node.get("focused") == "true" and any(
        child.get("text") == label or child.get("content-desc") == label
        for child in node.iter("node")
    ):
        sys.exit(0)
sys.exit(1)
PY_FOCUS
}
screen_has() {
  local expected="$1" stage="$2" focus="${3:-}"
  for _ in {1..8}; do
    if dump_screen "$out/$stage.xml" &&
       grep -Fq "$expected" "$out/$stage.xml" &&
       { [[ -z "$focus" ]] || has_remote_focus "$out/$stage.xml" "$focus"; }; then
      adb exec-out screencap -p > "$out/$stage.png"
      return
    fi
    sleep 1
  done
  timeout 8 adb exec-out screencap -p > "$out/$stage-failure.png" || true
  timeout 8 adb shell dumpsys window > "$out/$stage-window.log" 2>&1 || true
  echo "Expected UI in $stage: $expected; required focus: ${focus:-none}" >&2
  return 1
}
trap 'adb logcat -d -s AndroidRuntime > "$out/android-runtime.log" || true' EXIT
launch
screen_has 'Start setup' setup 'Start setup'
adb shell input keyevent KEYCODE_DPAD_CENTER
screen_has 'Connect your lights' connect 'Discover WLED'
adb shell input keyevent KEYCODE_BACK
screen_has 'Start setup' setup-back

# Seed completed onboarding only on the disposable debug emulator. Do not grant capture.
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" mkdir -p shared_prefs
printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="setup" value="true" /></map>' |
  adb shell "run-as $pkg sh -c 'cat > shared_prefs/glowsync.xml'"
launch
screen_has 'Connect WLED' home '● Home'
adb shell input keyevent KEYCODE_DPAD_RIGHT
adb shell input keyevent KEYCODE_DPAD_CENTER
screen_has 'WLED IP address or hostname' devices
adb shell input keyevent KEYCODE_BACK
screen_has 'Connect your controller' home-back '● Home'

# Switch tabs through remote key presses only and verify Back restores Home focus.
case "${GLOWSYNC_TV_REMOTE_REPEATS:-1}" in
  1|3) repeats="${GLOWSYNC_TV_REMOTE_REPEATS:-1}" ;;
  *) echo "Invalid TV remote repeat count" >&2; exit 2 ;;
esac
for ((i=1; i<=repeats; i++)); do
  suffix=""
  if (( repeats > 1 )); then suffix="-$i"; fi
  adb shell input keyevent KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER
  screen_has 'Map your LED strip' "calibration$suffix" '● Calibration'
  adb shell input keyevent KEYCODE_BACK
  screen_has 'Preview — sync inactive' "calibration-back$suffix" '● Home'
done
adb shell input keyevent KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER
screen_has 'Performance target:' settings '● Settings'
adb shell input keyevent KEYCODE_BACK
screen_has 'Preview — sync inactive' settings-back '● Home'
