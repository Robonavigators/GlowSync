<p align="center">
  <img src="docs/banner.svg" alt="GlowSync by Robonavigators" width="900">
</p>

<p align="center">
  <a href="https://github.com/Robonavigators/GlowSync/releases/latest"><img src="https://img.shields.io/badge/Download-APK-2F9E67?style=for-the-badge&amp;logo=android&amp;logoColor=white" alt="Download the latest APK"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-E8A23D?style=for-the-badge&amp;logo=opensourceinitiative&amp;logoColor=white" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/Android%20TV-8%2B-7954C5?style=for-the-badge&amp;logo=android&amp;logoColor=white" alt="Targets Android TV 8 and later">
  <img src="https://img.shields.io/badge/WLED-DDP-D85F87?style=for-the-badge" alt="WLED DDP support">
  <img src="https://img.shields.io/badge/Processing-Local-0B9384?style=for-the-badge" alt="Local screen processing">
</p>
<p align="center">
  <a href="https://github.com/Robonavigators/GlowSync/actions/workflows/android.yml"><img src="https://github.com/Robonavigators/GlowSync/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
  <a href="https://github.com/Robonavigators/GlowSync/actions/workflows/android-tv-smoke.yml"><img src="https://github.com/Robonavigators/GlowSync/actions/workflows/android-tv-smoke.yml/badge.svg?branch=main" alt="Android TV smoke test status"></a>
  <a href="https://github.com/Robonavigators/GlowSync/stargazers"><img src="https://img.shields.io/github/stars/Robonavigators/GlowSync?style=flat-square&amp;color=E59A27&amp;logo=github" alt="GitHub stars"></a>
  <a href="https://github.com/Robonavigators/GlowSync/forks"><img src="https://img.shields.io/github/forks/Robonavigators/GlowSync?style=flat-square&amp;color=A858B7&amp;logo=github" alt="GitHub forks"></a>
  <img src="https://img.shields.io/badge/Build-Debug-E36D41?style=flat-square" alt="Debug APK">
</p>

# GlowSync

**More control. Less complexity. Your screen, your glow.**

Hey! Ever watched a movie and wished the wall behind your TV lit up with the same colours? That's what GlowSync is all about. Put a WLED strip behind your Android TV or Google TV and let the lighting follow your screen. It's a little detail that makes a movie night, game or relaxing evening feel different.

GlowSync is free, open source and built independently by Robonavigators. We want everyday setup to feel straightforward, without taking away the controls that make your own lighting setup special.

[Download GlowSync](https://github.com/Robonavigators/GlowSync/releases/latest) · [Get started](#quick-start) · [Features](#make-it-yours) · [Home Assistant](#your-screen-your-glow-your-smart-home) · [Website](https://robonavigators-io.vercel.app/Projects/GlowSync/)

> **Release status:** The downloadable APK is a debug build tested on an Android TV emulator with simulated WLED controllers. Physical TV and LED testing is still needed. The new 2.0 interface, gamma and Home Assistant features shown below have passed emulator and broker tests; the final performance benchmark is running before release.

![GlowSync's new pearl-glass dashboard, showing the inactive LED preview](docs/screenshots/dashboard.png)

*The new dashboard, captured directly from the Android TV emulator. No physical WLED strip was connected.*

## What makes GlowSync different?

- **Made for the TV.** Set up and operate your lighting from the sofa with your remote. You don't need to keep a second app open to change your settings.
- **Make it your own.** Fine-tune colour, brightness, LED layout and the way your lighting responds to the screen.
- **Your home, your network.** The app runs on your TV and communicates directly with your WLED controller. No cloud account, subscription or separate capture box is required.
- **Free and open source.** See how it works, contribute ideas and help shape the project.

## Take a look

| Find your WLED controller | Set up your LED layout |
| --- | --- |
| ![WLED connection setup](docs/screenshots/setup-connect.png) | ![LED layout and calibration](docs/screenshots/calibration.png) |

| Fine-tune the colours | Connect your smart home |
| --- | --- |
| ![Gamma adjustment at 1.6](docs/screenshots/gamma.png) | ![Home Assistant broker setup](docs/screenshots/home-assistant.png) |

| Choose a saved device | Adjust your settings |
| --- | --- |
| ![GlowSync device selection](docs/screenshots/devices.png) | ![GlowSync settings](docs/screenshots/settings.png) |

These are real screenshots from the [Android TV emulator](https://github.com/Robonavigators/GlowSync/actions/runs/53148912441), not app mockups. The development screenshots show the upcoming 2.0 update, which is newer than the currently downloadable APK.

## What you'll need

- An Android TV or Google TV running Android 8 or later. Compatibility varies by device and TV firmware.
- A WLED controller connected to an addressable RGB LED strip, with a suitable power supply.
- Both the TV and controller on a reachable local network.

Already using WLED? Great! There's no need to replace your controller just to try GlowSync. Make sure the controller is set up for your actual strip and supports realtime DDP input. If you need help preparing it, see the [WLED guide](docs/wled.md).

## Quick start

### 1. Install GlowSync

Visit [GitHub Releases](https://github.com/Robonavigators/GlowSync/releases/latest) and download **GlowSync-TV-verified-debug.apk**. Transfer the APK to your TV and open it using your TV's file installer. If Android requests permission to install from that source, follow the on-screen instructions. You can turn that permission off again after installing.

If an older debug APK was signed with a different key, Android may refuse to install an update over it. Make a note of your settings before uninstalling the older version.

### 2. Find your WLED

Open GlowSync. Let the app look for WLED controllers on your local network, or enter the controller's IP address or hostname yourself. Use **Test connection** to check that GlowSync can communicate with it.

If the app can't find your controller, check that both devices are connected to the same reachable network. Enable WLED's realtime DDP input if necessary.

![Get connected using the setup wizard](docs/screenshots/setup-welcome.png)

### 3. Match your LED strip to your screen

Tell GlowSync how many LEDs you have along each edge of your TV: top, right, bottom and left. If your strip only covers three sides, set the missing side to zero.

Choose your starting corner, direction and offset. Use the marker test to see whether the colours correspond to the correct side of your TV. You can adjust the layout until it matches your actual wiring.

### 4. Start syncing!

Select **Start Sync** and approve Android's screen capture prompt. GlowSync extracts colours from permitted screen content and sends them to WLED. You can stop at any time from the app or its notification.

If something isn't quite right, you can return to Calibration and adjust your settings. Need a hand? The [troubleshooting guide](docs/TROUBLESHOOTING.md) walks through common problems.

## Make it yours

The following controls are already part of GlowSync's downloadable build, unless marked as new in 2.0.

### Colour and atmosphere

Want a soft glow for a film or more vivid colours for a game? You can make the lighting suit your room without changing your physical LEDs:

- **Brightness:** how bright the outgoing colours should be.
- **Saturation:** make colours softer or more vivid.
- **RGB balance:** fine-tune the red, green and blue channels.
- **Per-side correction:** compensate for how each side of the TV reflects onto your wall.
- **Transition smoothing:** choose how gradually the lighting follows a colour change.
- **Gamma (new in 2.0):** adjust the curve between dark and bright colours, with 1.0 as the neutral setting.

### LED layout and preview

Match the strip to your TV using the number of LEDs on each side, direction, starting corner and offset. The marker and computed colour preview help you understand the layout. You can save several controller addresses and choose the one you want to use. Currently, GlowSync streams to **one controller at a time**.

More detailed individual LED mapping, simultaneous controllers and custom zones are on the [roadmap](docs/ROADMAP.md).

### Screen sampling

Choose the edge sampling method and depth to decide how much of the picture affects your lighting. Average and weighted colour sampling give you different ways to blend the colours. Conservative black-bar detection and dark-screen settings help with different types of content, although genuinely dark scenes may sometimes look like unavailable capture.

Choose a frame-rate target that suits your TV. A higher target may produce smoother changes but does not guarantee that your device can sustain that speed.

## Your screen. Your glow. Your smart home.

### Home Assistant in GlowSync 2.0

Optional native Home Assistant integration is part of the upcoming 2.0 update. It uses MQTT Discovery, which lets your Home Assistant installation discover GlowSync through your existing MQTT broker. There's no extra HACS integration to install, and it stays disabled unless you enable it.

Once the 2.0 APK is released:

1. Make sure Home Assistant has its official MQTT integration set up and your broker is running.
2. Open GlowSync's **Settings**, then **Home Assistant settings**.
3. Enter the broker's address and credentials, if required. Advanced options include the port and TLS.
4. Test the connection, then save and enable the integration.

You can adjust brightness, saturation, gamma, colour balance and smoothing, select the dark-screen response, stop lighting and see capture or streaming status from Home Assistant. Remote start requests still require the TV user to approve Android's screen capture prompt.

GlowSync publishes actual state back to the broker and stores credentials using Android Keystore. It can reconnect after network interruptions. The integration works while the app is visible or an authorized capture session is active. It does not operate as an always-on background agent.

![Optional Home Assistant settings on Android TV](docs/screenshots/home-assistant.png)

The integration was tested on the Android TV emulator and with a real local Mosquitto broker. A full Home Assistant installation and physical TV remain untested. See the [Home Assistant setup guide](docs/HOME_ASSISTANT.md) for the available entities and an automation example.

## Lightweight by design

GlowSync processes permitted screen content on the TV, using only the latest relevant frames for ambient lighting. The capture and streaming pipeline uses adaptive policies to help keep the workload manageable.

We run repeatable performance tests on Android TV emulators, covering several LED counts and frame-rate targets as well as continuous 30-minute capture sessions. The measured results and reproducible hardware test guide are in [BENCHMARKS.md](BENCHMARKS.md).

We want GlowSync to work well on everyday TVs, not just powerful development machines. Physical hardware testing is still needed, and no universal FPS, temperature or latency claims are made.

## Privacy matters

Your actual screen frames stay in memory during capture and are not saved or uploaded. Only computed colours are sent to WLED over your local network. If you enable Home Assistant, the configured broker receives supported settings and status information, not screen frames.

There are no accounts, advertisements or analytics services required by GlowSync. WLED's local HTTP and DDP traffic is unencrypted, so use a trusted network. MQTT supports optional TLS in 2.0.

Read the [privacy information](docs/privacy.md) for more details.

## A few things to know

**Will it work on every TV?** Android 8 is the minimum supported target, but TV manufacturers can handle capture differently. We need more physical-device reports before making a broad compatibility claim.

**What about Netflix, other protected videos, or HDMI sources?** Android can prevent screen capture of secure content or external inputs. GlowSync respects those limits and does not bypass DRM.

**Can I use several WLED controllers?** You can save multiple devices and select one. Simultaneous streaming to multiple controllers is a planned feature.

**Why does the app ask for screen capture permission?** Android requires explicit permission for a new MediaProjection session. This is a normal system dialog, not a cloud-account request. Stopping a session, changing controllers, sleep or revocation may mean you need to approve a new one.

**What if I get flickering or the wrong colours?** Start with the layout marker test and check the direction, offset, WLED settings and connection diagnostics. The [troubleshooting guide](docs/TROUBLESHOOTING.md) has more suggestions.

## Where we're going

We'd love to make GlowSync more flexible without making it harder to use. The roadmap includes:

- Richer per-LED mapping and interactive configuration.
- Multiple simultaneous WLED devices and custom screen zones.
- Better detection of letterbox and pillarbox bars.
- More lighting presets and per-device smart-home controls as support expands.
- Ongoing work on performance, device compatibility and remote navigation.

These are development goals, not claims that every feature is already available. See the full [roadmap](docs/ROADMAP.md) and [release notes](https://github.com/Robonavigators/GlowSync/releases) to follow progress.

## Want to help?

If you have a TV and a WLED strip, we'd genuinely love to hear how GlowSync works for you! Screenshots, small bug reports and suggestions all help. You don't have to be a developer to contribute.

- [Share feedback or report an issue](https://github.com/Robonavigators/GlowSync/issues)
- [Tell us about your TV setup](docs/devices/README.md)
- [See the project roadmap](docs/ROADMAP.md)
- [Read the contribution guide](CONTRIBUTING.md)

## Build from source

Interested in developing GlowSync yourself? You'll find the complete Android Studio project in this repository. See the [developer and testing guide](docs/VALIDATION.md) for build instructions and technical details. The [contribution guide](CONTRIBUTING.md) explains how to get involved. No development tools are needed to use the downloadable APK.

## More help

[WLED setup](docs/wled.md) · [Calibration](docs/calibration.md) · [TV remote controls](docs/REMOTE.md) · [Screen capture](docs/capture.md) · [Troubleshooting](docs/TROUBLESHOOTING.md) · [FAQ](docs/faq.md)

For developers: [Architecture](docs/architecture.md) · [Performance](docs/performance.md) · [Testing](docs/VALIDATION.md) · [Agent instructions](AGENTS.md)

---

Made by [Robonavigators](https://robonavigators-io.vercel.app/). Free and open source under the [MIT license](LICENSE).

[Contributors](CONTRIBUTORS.md) · [Security](SECURITY.md) · [Project website](https://robonavigators-io.vercel.app/Projects/GlowSync/)
