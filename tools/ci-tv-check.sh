#!/usr/bin/env bash
# Shared GitHub Actions Android TV boot, D-pad and local WLED test.
set -euo pipefail
mkdir -p tv-smoke
image='system-images;android-34;android-tv;x86'
sdk_root="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
sdkmanager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$sdkmanager" ]]; then
  sdkmanager="$(find "$sdk_root/cmdline-tools" -path '*/bin/sdkmanager' -print | sort -V | tail -n 1)"
fi
[[ -x "$sdkmanager" ]] || { echo 'Android SDK command-line tools not installed'; exit 1; }
[[ -c /dev/kvm ]] || { echo 'Runner exposes no /dev/kvm'; exit 1; }
sudo chgrp "$(id -gn)" /dev/kvm
sudo chmod g+rw /dev/kvm
"$sdkmanager" --sdk_root="$sdk_root" emulator platform-tools "$image"
# Register the AVD where both the Java SDK tools and native emulator look.
unset ANDROID_SDK_HOME
export ANDROID_USER_HOME="$RUNNER_TEMP/glowsync-android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
avdmanager="${sdkmanager%/*}/avdmanager"
"$avdmanager" create avd --force --name GlowSyncTV --package "$image" --device tv_720p --path "$ANDROID_AVD_HOME/GlowSyncTV.avd" <<< no
if [[ ! -f "$ANDROID_AVD_HOME/GlowSyncTV.ini" ]]; then
  "$avdmanager" list avd
  echo 'AVD registration file was not created in ANDROID_AVD_HOME'
  exit 1
fi
export PATH="$sdk_root/platform-tools:$PATH"
export ANDROID_SERIAL=emulator-5554
emulator="$sdk_root/emulator/emulator"
"$emulator" -list-avds | tee tv-smoke/avds.log | grep -x GlowSyncTV
"$emulator" -accel-check | tee tv-smoke/kvm.log
adb start-server
"$emulator" -avd GlowSyncTV -port 5554 -accel on -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader -feature -Vulkan -memory 3072 -cores 2 > tv-smoke/emulator.log 2>&1 &
emu_pid=$!
cleanup() {
  local code=$?
  trap - EXIT
  if (( code != 0 )); then
    adb devices -l || true
    tail -n 120 tv-smoke/emulator.log || true
  fi
  timeout 12 adb logcat -d -s AndroidRuntime > tv-smoke/emulator-runtime.log 2>&1 || true
  if [[ "${GLOWSYNC_TV_LIFECYCLE_DIAGNOSTICS:-false}" == true ]]; then
    timeout 8 adb logcat -d -s GlowSyncTvBack:I > tv-smoke/calibration-back-markers.log 2>&1 || true
  fi
  kill "$emu_pid" 2>/dev/null || true
  exit "$code"
}
trap cleanup EXIT
tv_ready() {
  local state boot
  for _ in {1..40}; do
    kill -0 "$emu_pid" 2>/dev/null || { echo 'Android TV emulator exited'; return 1; }
    state="$(timeout 5 adb get-state 2>/dev/null || true)"
    if [[ "$state" == 'device' ]]; then
      boot="$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      if [[ "$boot" == '1' ]] &&
         timeout 8 adb shell pm list features | grep -Fx 'feature:android.software.leanback'; then
        return 0
      fi
    fi
    sleep 3
  done
  echo 'Android TV did not become ready over ADB' >&2
  return 1
}
# Cover the previously intermittent Calibration → Back transition on every CI run.
export GLOWSYNC_TV_REMOTE_REPEATS=3
tv_ready
echo 'Android TV boot and ADB verified; starting D-pad smoke test'
set +e
timeout 240 bash tools/tv-smoke.sh 2>&1 | tee tv-smoke/dpad-attempt-1.log
smoke_rc=${PIPESTATUS[0]}
set -e
if (( smoke_rc != 0 )); then
  # Never retry an assertion or app error without clear evidence of transport loss.
  state="$(timeout 5 adb get-state 2>/dev/null || true)"
  if [[ "$state" == 'device' ]] &&
     ! grep -Eq "device offline|device 'emulator-5554' not found" tv-smoke/dpad-attempt-1.log; then
    exit "$smoke_rc"
  fi
  kill -0 "$emu_pid" 2>/dev/null || exit "$smoke_rc"
  echo 'ADB transport interrupted; attempting one bounded recovery'
  mkdir -p tv-smoke/first-attempt
  find tv-smoke -maxdepth 1 -type f \( -name '*.xml' -o -name '*.png' -o -name 'android-runtime.log' -o -name '*-window.log' \) -exec mv {} tv-smoke/first-attempt/ \;
  timeout 8 adb reconnect offline || true
  tv_ready
  timeout 240 bash tools/tv-smoke.sh 2>&1 | tee tv-smoke/dpad-attempt-2.log
fi
echo 'D-pad smoke passed (3 Calibration Back cycles); running WLED HTTP and DDP fixtures'
# Install the test APK built in the same invocation as the app.
# A second Gradle build under the emulator's SDK home can sign with a different debug key.
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 120 adb shell am instrument -w -r \
  -e class com.robonavigators.glowsync.WledCommunicationTest \
  com.robonavigators.glowsync.test/androidx.test.runner.AndroidJUnitRunner \
  | tr -d '\r' | tee tv-smoke/wled-fixtures.log
grep -Fx 'OK (20 tests)' tv-smoke/wled-fixtures.log

# The setup tests exercise the system Settings handoff, persistence and consent denial.
run_setup_check() {
  local class="$1" log="$2" result="$3"
  timeout 120 adb shell am instrument -w -r -e class "$class" \
    com.robonavigators.glowsync.test/androidx.test.runner.AndroidJUnitRunner \
    | tr -d '\r' | tee "$log"
  grep -Fx "$result" "$log"
}
run_setup_check com.robonavigators.glowsync.SetupInteractionTest tv-smoke/setup-interactions.log 'OK (3 tests)'
run_setup_check 'com.robonavigators.glowsync.LifecycleTest#userCanDenyRealCapturePrompt' tv-smoke/capture-denial.log 'OK (1 test)'
run_setup_check com.robonavigators.glowsync.GammaUiTest tv-smoke/gamma-ui.log 'OK (1 test)'
adb exec-out run-as com.robonavigators.glowsync cat files/gamma-tv.png > tv-smoke/gamma-ui.png
test -s tv-smoke/gamma-ui.png
adb shell run-as com.robonavigators.glowsync rm files/gamma-tv.png

# The wider UI suite is diagnostic: a failure must not be reported as a pass
# or silently change the existing release-gating TV and WLED checks above.
if [[ "${GLOWSYNC_TV_LIFECYCLE_DIAGNOSTICS:-false}" == true ]]; then
  run_diagnostic() {
    local label="$1" expected="$2"
    shift 2
    local log="tv-smoke/$label.log"
    if timeout 150 adb shell am instrument -w -r "$@" \
      com.robonavigators.glowsync.test/androidx.test.runner.AndroidJUnitRunner \
      | tr -d '\r' | tee "$log" && grep -Fxq "$expected" "$log"; then
      printf '%s: passed\n' "$label" | tee -a "$GITHUB_STEP_SUMMARY"
    else
      printf '::warning::%s did not pass. See the TV diagnostics artifact.\n' "$label"
      printf '%s: failed or timed out; see TV diagnostics\n' "$label" | tee -a "$GITHUB_STEP_SUMMARY"
      timeout 8 adb exec-out screencap -p > "tv-smoke/$label-failure.png" || true
      timeout 8 adb shell dumpsys window > "tv-smoke/$label-window.log" 2>&1 || true
    fi
  }
  run_diagnostic tv-calibration-back-isolated 'OK (1 test)' \
    -e class 'com.robonavigators.glowsync.LifecycleTest#dashboardSectionsAndBackNavigation'
  run_diagnostic tv-settings-response-isolated 'OK (1 test)' \
    -e class 'com.robonavigators.glowsync.LifecycleTest#responseDiagnosticSendsReferencePattern'
  run_diagnostic tv-combined-instrumentation 'OK (24 tests)' -e class com.robonavigators.glowsync.LifecycleTest,com.robonavigators.glowsync.WledCommunicationTest
fi

if [[ "${GLOWSYNC_BENCHMARK:-false}" == true ]]; then
  {
    git rev-parse HEAD
    lscpu
    free -m
    adb shell getprop ro.build.version.sdk
    adb shell getprop ro.product.cpu.abi
    adb shell wm size
    adb shell wm density
  } > tv-smoke/benchmark-environment.txt
  adb shell getprop ro.kernel.qemu | tr -d '\r' | grep -qx 1
  timeout 2500 adb shell am instrument -w -r \
    -e class com.robonavigators.glowsync.PerformanceBenchmarkTest \
    -e benchmark true -e stressSeconds 1800 -e mqttFixture "${GLOWSYNC_HA_TEST:-false}" \
    com.robonavigators.glowsync.test/androidx.test.runner.AndroidJUnitRunner \
    | tr -d '\r' | tee tv-smoke/benchmark.log
  grep -Fx 'OK (1 test)' tv-smoke/benchmark.log
fi

if [[ "${GLOWSYNC_HA_TEST:-false}" == true ]]; then
  adb shell getprop ro.kernel.qemu | tr -d '\r' | grep -qx 1
  timeout 180 adb shell am instrument -w -r -e class com.robonavigators.glowsync.HomeAssistantTest -e mqttFixture true \
    com.robonavigators.glowsync.test/androidx.test.runner.AndroidJUnitRunner \
    | tr -d '\r' | tee tv-smoke/home-assistant-fixture.log
  grep -Fx 'OK (2 tests)' tv-smoke/home-assistant-fixture.log
  adb exec-out run-as com.robonavigators.glowsync cat files/home-assistant-tv.png > tv-smoke/home-assistant-tv.png
  test -s tv-smoke/home-assistant-tv.png
  adb shell run-as com.robonavigators.glowsync rm files/home-assistant-tv.png
fi
