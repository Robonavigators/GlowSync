<p align="center">
  <img src="docs/banner.svg" alt="GlowSync by Robonavigators" width="900">
</p>

<p align="center">
  <a href="https://github.com/Robonavigators/GlowSync/releases/latest"><img src="https://img.shields.io/badge/Download-APK-343434?style=flat-square" alt="Download the latest preview APK"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-343434?style=flat-square" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/Android%20TV-Google%20TV-343434?style=flat-square" alt="Android TV and Google TV">
  <img src="https://img.shields.io/badge/WLED-DDP-343434?style=flat-square" alt="WLED and DDP">
  <img src="https://img.shields.io/badge/Processing-local%20only-343434?style=flat-square" alt="Local-only screen processing">
</p>
<p align="center">
  <a href="https://github.com/Robonavigators/GlowSync/actions/workflows/android.yml"><img src="https://github.com/Robonavigators/GlowSync/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
  <a href="https://github.com/Robonavigators/GlowSync/actions/workflows/android-tv-smoke.yml"><img src="https://github.com/Robonavigators/GlowSync/actions/workflows/android-tv-smoke.yml/badge.svg?branch=main" alt="Android TV smoke test status"></a>
  <a href="https://github.com/Robonavigators/GlowSync/stargazers"><img src="https://img.shields.io/github/stars/Robonavigators/GlowSync?style=flat-square&amp;color=666666" alt="GitHub stars"></a>
  <a href="https://github.com/Robonavigators/GlowSync/forks"><img src="https://img.shields.io/github/forks/Robonavigators/GlowSync?style=flat-square&amp;color=666666" alt="GitHub forks"></a>
  <img src="https://img.shields.io/badge/Status-preview-b67c39?style=flat-square" alt="Early development preview">
</p>

# GlowSync

**More control. Less complexity. Your screen, your glow.**

Hey! GlowSync brings the colours on your TV to the WLED strip behind it. It samples the edges of your screen and sends the colours to your LEDs in real time over your local network. No extra capture box, subscription or cloud service.

We want this to be easy to set up with a TV remote, but still give you plenty of room to experiment with your lighting.

[Download the latest preview](https://github.com/Robonavigators/GlowSync/releases/latest) · [Quick start](#quick-start) · [Roadmap](docs/ROADMAP.md) · [Project website](https://robonavigators-io.vercel.app/Projects/GlowSync/)

> **A quick heads-up:** GlowSync is in early development. The downloadable APK is a debug preview tested on an Android TV emulator with simulated WLED devices. Physical TV and LED testing is still needed.

## Take a look

![GlowSync dashboard with an inactive LED preview](docs/screenshots/dashboard.png)

| Get connected | Make it yours |
| --- | --- |
| ![WLED connection setup](docs/screenshots/setup-connect.png) | ![LED layout and calibration](docs/screenshots/calibration.png) |

| Fine-tune gamma | Optional Home Assistant settings |
| --- | --- |
| ![Gamma adjustment at 1.6](docs/screenshots/gamma.png) | ![Home Assistant broker setup](docs/screenshots/home-assistant.png) |

These are genuine screenshots of the new pearl-glass interface from the [Android TV emulator run](https://github.com/Robonavigators/GlowSync/actions/runs/53148912441). The dashboard is inactive; no physical WLED was connected. See also [welcome](docs/screenshots/setup-welcome.png), [devices](docs/screenshots/devices.png) and [settings](docs/screenshots/settings.png). These development screenshots are newer than the current downloadable APK until the next release passes its checks.

## Quick start

You'll need an Android TV or Google TV (Android 8 or later), a WLED controller with an addressable RGB strip, and a reachable local network.

1. Download **GlowSync-TV-verified-debug.apk** from [GitHub Releases](https://github.com/Robonavigators/GlowSync/releases/latest) and install it on your TV.
2. Open GlowSync and discover your WLED controller, or enter its IP address or hostname and test the connection. Enable WLED's realtime DDP input if required.
3. Enter how many LEDs are on each side of your TV. Use the marker test, starting corner, direction and offset to get the colours in the right order. If you only have three sides, set the unused side to zero.
4. Choose **Start Sync** and accept Android's screen capture prompt. Adjust your colours and smoothing in Calibration. To stop, use the app or its notification.

That's it! If something doesn't work, [the troubleshooting guide](docs/TROUBLESHOOTING.md) can help.

## What you can do today

- Discover WLED controllers locally, save your devices and stream to one at a time.
- Adjust brightness, saturation, RGB colour balance, edge depth, per-side correction and smoothing.
- Calibrate LED counts, direction, offset and starting corner using a marker and colour preview.
- Use average or weighted colour sampling and conservative black-bar detection.
- Choose a target frame rate; adaptive capture and latest-frame streaming help keep the pipeline lightweight.
- Check WLED connection details and app-side frame timings without automatically changing controller settings.

Everything stays local. Screen frames are processed in memory, never saved or uploaded. WLED's HTTP and DDP traffic is unencrypted, so use a trusted home network. A sent UDP packet doesn't prove an LED displayed the colour.

## What's next?

The new pearl-glass interface, easier controller selection, adjustable gamma and optional local Home Assistant integration passed Android TV and broker fixture tests. The final performance comparison is still running before this build is released. See the [development build setup guide](docs/HOME_ASSISTANT.md).

We're also working toward individual LED mapping, multiple simultaneous controllers, custom zones and richer previews. Those remain planned, not yet released. Follow the [roadmap](docs/ROADMAP.md) for the actual development status. We're measuring performance with a repeatable [benchmark](BENCHMARKS.md) and still need physical TV testing.

## A few things to know

- Android requires screen-capture consent for a new session. Changing controllers requires a new session; sleep or permission revocation can stop capture.
- Protected content and some HDMI sources may be unavailable to Android screen capture. GlowSync does not bypass DRM or promise compatibility with every streaming app.
- A 60 FPS target is not a guarantee of 60 FPS output. Actual TV performance and screen-to-LED latency still need hardware validation.
- Debug APKs may have different signing keys. Back up your settings before uninstalling an older build if Android rejects an update.

## Build from source

You'll need JDK 17+, Android SDK 35 and the included Gradle wrapper (or Android Studio).

```sh
git clone https://github.com/Robonavigators/GlowSync.git
cd GlowSync
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

ADB requires a connected, authorized TV or emulator. See the [developer and testing guide](docs/VALIDATION.md) for installation helpers, test commands and interpreting results. The [latest release](https://github.com/Robonavigators/GlowSync/releases/latest) links to CI evidence for its exact APK.

## Want to help?

If you have an Android TV and a WLED strip, we'd love to hear how it works for you! Feedback about setup, remote navigation and LED mapping is particularly useful.

- [Report an issue](https://github.com/Robonavigators/GlowSync/issues) or share a [device test report](docs/devices/README.md).
- Read the [contribution guide](CONTRIBUTING.md) before submitting changes.
- Explore the [architecture](docs/architecture.md), [WLED guide](docs/wled.md), [calibration](docs/calibration.md), [remote controls](docs/REMOTE.md), [capture](docs/capture.md), [performance](docs/performance.md) and [privacy](docs/privacy.md) docs.
- Coding agents: see [AGENTS.md](AGENTS.md), [CODEX.md](CODEX.md) and [PROMPT.md](PROMPT.md).

Built independently by [Robonavigators](https://robonavigators-io.vercel.app/). Free and open source under the [MIT license](LICENSE). [Contributors](CONTRIBUTORS.md) · [Security](SECURITY.md) · [FAQ](docs/faq.md).
