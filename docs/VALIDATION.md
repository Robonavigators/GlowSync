# Developer and testing guide

This is a technical companion to the [README](../README.md). GlowSync 2.0.0 is a normal GitHub release containing an emulator-tested debug APK. Verify the evidence for the exact commit before drawing conclusions about compatibility or performance.

## Setup and verification details

The WLED connection check can flag an already-active realtime stream or low controller-reported Wi-Fi signal (below 30%) to help diagnose flicker. It also shows the controller’s reported uptime at verification, which is useful when investigating unexpected restarts. The check also shows the controller's reported frame rate (when available), separate from the app's sync FPS. These read-only snapshots do not establish packet loss, a reboot cause or LED output; older firmware may omit the fields.

1. Put your Android TV or Google TV and WLED controller on a reachable local network. Enable WLED real-time DDP input and connect an addressable RGB strip.
2. [Build and install](#build-and-install) GlowSync, open it on the TV, then discover the controller or enter its IP address or hostname (not a URL) and test the connection. If verification fails, the app suggests checks for the address and local network. Editing the address invalidates an in-progress verification and clears the previous verification status; test the new address before continuing. Manual LED test buttons, including the setup wizard's LED marker, are unavailable until an address is entered; the UDP sender also rejects blank and URL-style addresses before resolving a destination.
3. Enter the LED count for each side. Set the bottom count to zero for a three-sided strip. Use the marker test, direction and offset to match the physical wiring.
4. Accept Android's real screen-capture prompt. Adjust brightness, saturation, edge depth, white balance and smoothing in calibration.
5. Start sync. The Home screen's Start Sync control stays disabled until a controller address is entered, and while capture is active. Stop sync from the app or foreground notification. Changing controllers requires a new capture session and fresh permission.

When capture is unavailable, the standalone LED test still works. Dark scenes and blocked content can look identical; the optional dark-frame fallback also affects genuinely dark scenes.

## Build and install

Requirements: JDK 17 or newer, Android SDK 35, and Android Studio or the included Gradle wrapper.

```sh
git clone https://github.com/Robonavigators/GlowSync.git
cd GlowSync
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For an authorized ADB-connected TV, the optional `tools/build-and-install.sh [ADB_SERIAL]` helper builds and installs the debug APK. It stops before building with a clear error if the selected device is unavailable or has not authorized ADB. On Windows, use `tools/build-and-install.ps1` (optional `-Serial` argument).

Open the project in Android Studio if you prefer a graphical workflow. ADB installation requires a previously authorized connection to your TV. For a prebuilt APK, use the [Latest release](https://github.com/Robonavigators/GlowSync/releases/latest) and choose `GlowSync-TV-verified-debug.apk` when both builds are listed. It passed Android TV emulator checks for remote navigation and local WLED communication, not physical hardware tests. The ordinary Android build keeps its APK in Actions artifacts rather than publishing it as a release. A debug APK signed with a different key may require uninstalling an earlier build before installation.

## Compatibility and limitations

- The app targets Android 8 (API 26) and later and is currently built against API 35. Raising the target to API 37 requires reviewing the platform's local-network permission requirements.
- Android can block DRM-protected content and secure windows. External HDMI sources (including Apple TV and NVIDIA Shield) may be rendered outside Android's capturable display, so they are **not a verified workaround** for Netflix or other DRM restrictions. GlowSync does not bypass protections, and a black capture does not prove that DRM caused it. Test an external input with non-DRM colour patterns before evaluating protected streaming content.
- TV firmware controls MediaProjection behavior. A session can be revoked, cannot silently restart after process death, and needs fresh consent. Screen sleep stops the service; resize support depends on Android callbacks and device behavior.
- Multiple verified controllers can be saved; one is streamed to at a time. WLED connectivity is checked separately from the streaming loop, and UDP has no acknowledgement.
- The interface, full lifecycle coverage, accessibility and performance require physical-TV validation. No physical screen-to-LED latency has been measured, and 60 FPS is not guaranteed.

See [Troubleshooting](./TROUBLESHOOTING.md) for network, capture and mapping checks.

## Diagnostics

The dashboard distinguishes app processing, encoding, UDP call time and frame age. These numbers do not measure visible LED response.

For a direct response test, stop sync and open **Settings → Open response test**. It switches the screen pattern and sends a matching UDP frame. Film the screen and LEDs together with a high-speed camera or use photodiodes; compare the visible transitions and optionally save your externally measured value in Settings. This direct test **bypasses screen capture**. To measure the complete sync path, run GlowSync, show a test pattern in another app, and measure the screen and LEDs together.

## Tests and validation

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest  # requires an attached device or emulator
```

The available JVM tests cover packet encoding, mapping, colour processing, adaptive policies and diagnostics. Android instrumentation has exercised consent, loopback DDP, backgrounding, activity recreation, calibration, the stop action and navigation on an API 37 phone emulator. The Android TV smoke workflow checks Back from Calibration and runs local WLED HTTP/DDP tests. Run the workflow manually on main (or include `[tv-lifecycle]` in a main commit touching a path that triggers the workflow) for separate results: isolated Calibration Back, isolated Settings response, combined instrumentation, and three repeated D-pad Back cycles. Check the job summary for each result; these diagnostics are not release gates. These tests are not a substitute for a consumer TV and WLED controller. System-dialog tests use English labels and may need adaptation for other versions or locales.

## Project layout

| Directory | Contents |
|---|---|
| [app/](../app/) | Native Android TV app, capture and WLED pipeline, and automated tests. |
| [docs/](./) | Architecture, privacy, performance, troubleshooting and a hardware report template. |
| [tools/](../tools/) | Optional build-and-install helpers for an authorized ADB connection. |
| [examples/](../examples/) | Illustrative LED layouts and physical mapping guidance. |
| [tests/](../tests/) | Test locations and commands. |
| [themes/](../themes/) and [addons/](../addons/) | Current appearance and extension boundaries; no installable themes or add-on API exist yet. |

[FAQ](./faq.md) · [Remote](./REMOTE.md) · [Calibration](./calibration.md) · [Capture](./capture.md) · [WLED](./wled.md) · [Architecture](./architecture.md) · [Performance](./performance.md) · [Privacy](./privacy.md) · [Device reports](./devices/README.md) · [Showcase](../SHOWCASE.md)

See the [physical TV validation checklist](PHYSICAL-TV-VALIDATION.md) before treating emulator results as hardware validation.

## 2.0 development acceptance evidence

- [Android build](https://github.com/Robonavigators/GlowSync/actions/runs/53148912483): unit tests, lint and APK.
- [Android TV smoke](https://github.com/Robonavigators/GlowSync/actions/runs/53148912489): remote navigation, 20 WLED HTTP/DDP fixtures, setup selection and settings handoff, capture denial, gamma slider.
- [Native Android MQTT](https://github.com/Robonavigators/GlowSync/actions/runs/53148912441): an actual authenticated local Mosquitto broker, encrypted credential persistence, invalid credentials, TLS rejection, automatic discovery payloads, all supported control values and diagnostic states, local-to-broker updates, capture consent boundary, offline availability and Settings UI.
- [JVM MQTT contract](https://github.com/Robonavigators/GlowSync/actions/runs/53148912452): disconnect/reconnect and resubscription after real broker restart, retained discovery/state, Last Will, credential/TLS validation, hostname mismatch rejection.
- [Performance measurements](../BENCHMARKS.md): baseline, Liquid Glass, gamma, repeated native MQTT and same-host comparisons measured on disposable Android TV emulators.

The exact [native integration and stress run](https://github.com/Robonavigators/GlowSync/actions/runs/53154950249), [Android build](https://github.com/Robonavigators/GlowSync/actions/runs/53154950242) and [paired comparison](https://github.com/Robonavigators/GlowSync/actions/runs/53158684852) passed. These are automated emulator/broker-fixture results, not physical TV and WLED output or an end-to-end Home Assistant installation. The debug build and current public release are not production hardware certification.
