# GlowSync performance measurements

## Baseline in progress

The benchmark uses unchanged production app sources from `aeb5f1de83d1bd2396ef00a7459ca084ed6959a2` (same app sources as the previous verified release). No measurements are claimed until the run completes.

- GitHub Ubuntu 24.04, KVM Android TV API 34 x86, two virtual CPU cores and 3072 MiB AVD RAM.
- Native MediaProjection consent through the disposable emulator's UI; a changing, full-screen synthetic color pattern; local UDP DDP receiver. No captured screen frames are saved.
- Idle: ten seconds. Each of 24, 30 and 60 requested FPS with 60, 150, 300 and 600 LEDs: three-second settling period and twelve-second measurement, sampled every two seconds. Followed by a 30-minute 60 FPS / 600 LED stress workload (ten-second samples).
- CPU: cumulative process CPU milliseconds divided by elapsed milliseconds; 100% means one fully busy core. Includes the instrumentation workload/receiver overhead, so use only matched comparisons. PSS in KiB via Android Debug. Capture and sent rates based on counter deltas, not requested FPS. Loopback push packet count and UDP bytes (DDP header included), not Wi-Fi throughput. Multi-packet frame completeness and real packet loss are not proven by push counts. Window boundaries can differ by one or more frames.
- Processing time, frame queue age and send time are latest observations at sample time, not per-frame distributions or physical screen-to-LED latency.
- Physical LED response, actual TV video playback impact, thermal behavior, multiple controllers and MQTT overhead: unmeasured. The emulator cannot establish those claims.
- The CI run records runner and AVD specifications and raw sample rows. Compare the candidate with exactly the same workload and environment.

Run **TV performance benchmark** in GitHub Actions to reproduce. The existing build and TV smoke gates remain separate. The benchmark never runs on an owner's TV.

## Physical TV: reproduce the test locally

A physical Android TV is not connected to this CI run. For the actual hardware, enable debugging only if you want to run the test; pair or authorize ADB yourself and select **only your own TV** using `adb devices`. Open GlowSync, set your lighting configuration and select Start sync yourself. Use known supported, non-DRM content (same content in all runs). The helper measures local process CPU and memory only; it does not start capture, change settings, read credentials, collect screen frames or upload anything.

```sh
bash tools/benchmark-tv-adb.sh YOUR_AUTHORIZED_SERIAL idle 60 5
bash tools/benchmark-tv-adb.sh YOUR_AUTHORIZED_SERIAL 30fps_150led 60 5
bash tools/benchmark-tv-adb.sh YOUR_AUTHORIZED_SERIAL 60fps_600led_stress 1800 10
```

For a full comparison, repeat 24/30/60 requested FPS at 60/150/300/600 LEDs with the same content and screen configuration, only if your actual strip and controller support those counts. Never configure more physical LEDs than are safely powered. Record capture and output FPS and latest timings in the app's Session details; physical LED latency requires an external measurement. Keep test environment and settings identical for both APKs. Review the saved local CSV before sharing. No hardware results are claimed here.
