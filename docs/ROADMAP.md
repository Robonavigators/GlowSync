# GlowSync development roadmap

More control. Less complexity. Your screen, your glow.

GlowSync is independently developed for Android TV and Google TV. The goal is a simple everyday experience with deeper control when you need it, using local WLED communication. No competitor code, artwork or UI is copied.

## Where we are

The current preview has local WLED discovery and manual connection, per-side strip layout and direction/offset, brightness and saturation, RGB and per-side correction, smoothing, conservative black-bar detection, a computed LED preview, configurable frame rate and adaptive capture/streaming. Multiple controllers can be saved, but only one is streamed to at a time.

Android unit, lint, build and TV emulator tests have run; real TV and physical WLED output have not yet been validated. See the [README](../README.md) and [Latest preview](https://github.com/Robonavigators/GlowSync/releases/latest) for current release evidence.

## Development status

The upcoming 2.0 build has already passed Android TV emulator and deterministic broker tests for the new pearl-glass interface, gamma, persistent controller selection, and optional single-controller MQTT controls. The final candidate's 30-minute and MQTT on/off benchmarks remain in progress. These features are not yet in the existing downloadable APK.

## Next milestones (not yet released)

| Milestone | Goal | Acceptance |
| --- | --- | --- |
| TV interface | Light, iOS-inspired Liquid Glass surfaces, a clear dashboard and separately accessible advanced controls | Real TV emulator screenshots; readable text, clear focus, D-pad and Back tests; no heavy effects on older devices |
| Home Assistant (initial) | Optional native MQTT Discovery, guided broker setup, existing controls and status sensors | Local broker and discovery/state/reconnect tests; secure credentials and consent preserved |
| Guided setup | Improve local discovery, device selection and guided strip configuration | Discovery and manual fallback tested; mapping validates orientation/count; failures are understandable |
| Colour and mapping | Extend existing controls with gamma, richer color balance, smoothing presets and individual LED mapping | Deterministic mapping/color tests; reset and bounds checks; usable with a remote |
| Devices and zones | Independent streams to multiple selected controllers, custom screen zones and stronger black-bar detection | Per-device failure isolation, correct packet destinations, zone and black-bar fixtures; distinguish dark content from bars |
| Live preview | An interactive preview of the computed LED output and layout | Preview agrees with output mapping; only authorized capture or clearly labelled test data |
| Home Assistant (expanded) | Gamma, presets and per-device control as underlying features become available | Actual entity state and command behavior tested, no synchronization loops |
| Performance | Reduce unnecessary capture, allocations and network work | Repeatable before/after frame-time, CPU and memory benchmarks; preserve visual quality and consent |

Deliver these in small, tested increments. All configuration and screen processing stay local; no account, telemetry, cloud streaming or saved screen frames. Screenshots should come from the tested app, not designs or mockups. Release notes and README must distinguish implemented features, test evidence and known limitations; physical hardware validation is a separate milestone.


## Home Assistant integration (implemented in development, release validation pending)

**GlowSync — Your screen. Your glow. Your smart home.**

Built-in local MQTT support is now implemented as an optional Settings section, off by default. It covers existing single-device controls, gamma, balance, smoothing and dark-screen mode. Further per-device control requires simultaneous multi-controller streaming. No HACS or custom Home Assistant integration is needed; Android emulator/Mosquitto tests passed, but a real Home Assistant installation and physical Android TV have not been tested yet.

- Broker setup: IP/hostname, port, username/password, optional TLS with certificate validation, connection test and secure local credential storage.
- Discovery: stable device/entity IDs, availability and Last Will, reconnect with backoff, publish current state after reconnect and rediscover when Home Assistant restarts.
- Controls: ambient lighting, brightness, saturation, RGB balance, smoothing, gamma, presets/mode and individual device controls as implemented. Commands must be validated and cannot bypass Android capture consent.
- Diagnostics: capture/streaming status, capture FPS, connected device count, measured network latency where available, and MQTT application availability. Measurements must be clearly scoped, not confused with physical LED response.
- Keep MQTT work outside the capture/streaming hot path. Avoid feedback loops, retained commands and frequent redundant state messages. Never send frames, passwords or private device details in telemetry.
- Before release, verify connection, discovery, two-way settings, disconnect/reconnect, Last Will, credential/TLS error handling and TV remote navigation with local test fixtures. Document real Home Assistant and physical-TV test coverage separately. Only then publish setup instructions, tested entities, automation examples and fresh screenshots in the README.

Technical references: [Home Assistant MQTT integration](https://www.home-assistant.io/integrations/mqtt/) · [Android MediaProjection consent and lifecycle](https://developer.android.com/media/grow/media-projection).
