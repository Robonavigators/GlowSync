# GlowSync development roadmap

More control. Less complexity. Your screen, your glow.

GlowSync is independently developed for Android TV and Google TV. The goal is a simple everyday experience with deeper control when you need it, using local WLED communication. No competitor code, artwork or UI is copied.

## Where we are

The current preview has local WLED discovery and manual connection, per-side strip layout and direction/offset, brightness and saturation, RGB and per-side correction, smoothing, conservative black-bar detection, a computed LED preview, configurable frame rate and adaptive capture/streaming. Multiple controllers can be saved, but only one is streamed to at a time.

Android unit, lint, build and TV emulator tests have run; real TV and physical WLED output have not yet been validated. See the [README](../README.md) and [Latest preview](https://github.com/Robonavigators/GlowSync/releases/latest) for current release evidence.

## Next milestones (planned, not released)

| Milestone | Goal | Acceptance |
| --- | --- | --- |
| TV interface | Light, iOS-inspired Liquid Glass surfaces, a clear dashboard and separately accessible advanced controls | Real TV emulator screenshots; readable text, clear focus, D-pad and Back tests; no heavy effects on older devices |
| Guided setup | Improve local discovery, device selection and guided strip configuration | Discovery and manual fallback tested; mapping validates orientation/count; failures are understandable |
| Colour and mapping | Extend existing controls with gamma, richer color balance, smoothing presets and individual LED mapping | Deterministic mapping/color tests; reset and bounds checks; usable with a remote |
| Devices and zones | Independent streams to multiple selected controllers, custom screen zones and stronger black-bar detection | Per-device failure isolation, correct packet destinations, zone and black-bar fixtures; distinguish dark content from bars |
| Live preview | An interactive preview of the computed LED output and layout | Preview agrees with output mapping; only authorized capture or clearly labelled test data |
| Performance | Reduce unnecessary capture, allocations and network work | Repeatable before/after frame-time, CPU and memory benchmarks; preserve visual quality and consent |

Deliver these in small, tested increments. All configuration and screen processing stay local; no account, telemetry, cloud streaming or saved screen frames. Screenshots should come from the tested app, not designs or mockups. Release notes and README must distinguish implemented features, test evidence and known limitations; physical hardware validation is a separate milestone.
