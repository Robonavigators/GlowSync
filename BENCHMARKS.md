# GlowSync performance measurements

## Baseline measured: January 1, 2027

The benchmark uses unchanged production app sources from `aeb5f1de83d1bd2396ef00a7459ca084ed6959a2` (same app sources as the previous verified release). The baseline passed [GitHub Actions run 53140704031](https://github.com/Robonavigators/GlowSync/actions/runs/53140704031), including every workload and 30 minutes of continuous capture. The post-change comparisons are recorded below as each run completes.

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

## Baseline results

Raw samples: [January 1 baseline CSV](docs/benchmarks/2027-01-01-baseline.csv) (257 samples, extracted from the completed workflow's instrumentation output).

| Workload | Seconds | CPU (one core) | Mean PSS MiB | Capture FPS | Send FPS | Loopback push FPS | DDP kbit/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| idle | 10.0 | 0.34% | 88.2 | 0.00 | 0.00 | 0.00 | 0.0 |
| 24fps 60led | 12.0 | 15.79% | 88.9 | 15.95 | 15.96 | 15.96 | 24.3 |
| 24fps 150led | 12.0 | 16.51% | 88.8 | 19.53 | 19.53 | 19.53 | 71.9 |
| 24fps 300led | 12.0 | 17.71% | 88.9 | 20.02 | 20.02 | 20.02 | 145.8 |
| 24fps 600led | 12.0 | 18.12% | 89.5 | 20.03 | 20.03 | 20.03 | 291.6 |
| 30fps 60led | 12.0 | 17.54% | 89.6 | 23.35 | 23.35 | 23.35 | 35.5 |
| 30fps 150led | 12.0 | 22.69% | 89.6 | 23.34 | 23.34 | 23.34 | 85.9 |
| 30fps 300led | 12.0 | 25.93% | 90.2 | 23.27 | 23.27 | 23.27 | 169.4 |
| 30fps 600led | 12.0 | 29.05% | 88.1 | 23.42 | 23.42 | 23.42 | 341.0 |
| 60fps 60led | 12.1 | 29.37% | 88.2 | 37.67 | 37.59 | 37.59 | 57.1 |
| 60fps 150led | 12.1 | 32.85% | 88.5 | 38.07 | 38.07 | 38.07 | 140.1 |
| 60fps 300led | 12.0 | 25.50% | 88.3 | 37.14 | 37.14 | 37.14 | 270.4 |
| 60fps 600led | 12.0 | 26.28% | 89.2 | 37.48 | 37.48 | 37.48 | 545.7 |
| stress 60fps 600led | 1801.4 | 26.08% | 91.8 | 37.93 | 37.93 | 37.93 | 552.2 |

The 30-minute stress window ran 1801.4 seconds with 180 samples. CPU averaged 26.08% of one core, with PSS 87.4–95.7 MiB (first 89.6, last 93.5). P95 of **sampled latest** processing, queue age and UDP send timings were 5.362 ms, 5.49 ms and 0.237 ms. These are not per-frame latency percentiles. 68,323 sent frames and 68,323 loopback push packets were counted in that window; this does not verify complete multi-packet frames or real network loss. The app dropped/throttled 39,746 callbacks/queued frames according to its existing combined counter, not necessarily network drops.

In particular, the measured 60 FPS target delivered around 38 FPS in the synthetic emulator stress case. A target is not a guaranteed rate. PSS fluctuates and these single-run samples are not proof that the app has no memory leak. A candidate comparison and any identified regressions will be added after completion.

## Initial Liquid Glass comparison (January 1)

The UI candidate `cfe9fb8fdfa3c95c40bf0285b0e677a4503b59d7` passed the equivalent [benchmark run 53142227775](https://github.com/Robonavigators/GlowSync/actions/runs/53142227775) with all 12 workloads and 180 stress samples. [Raw CSV](docs/benchmarks/2027-01-01-glass.csv). Same emulator profile and workload, independent hosted runner; ordinary runner variance is expected.

| Workload | Baseline → UI CPU % (one core) | Baseline → UI mean PSS MiB | Baseline → UI send FPS | UI received push FPS | UI DDP kbit/s |
|---|---:|---:|---:|---:|---:|
| idle | 0.34 → 0.30 | 88.2 → 88.5 | 0.00 → 0.00 | 0.00 | 0.0 |
| 24fps 60led | 15.79 → 16.80 | 88.9 → 88.8 | 15.96 → 20.02 | 20.02 | 30.4 |
| 24fps 150led | 16.51 → 16.32 | 88.8 → 88.5 | 19.53 → 20.02 | 20.02 | 73.7 |
| 24fps 300led | 17.71 → 16.18 | 88.9 → 88.7 | 20.02 → 20.02 | 20.02 | 145.7 |
| 24fps 600led | 18.12 → 16.45 | 89.5 → 89.0 | 20.03 → 20.02 | 20.02 | 291.4 |
| 30fps 60led | 17.54 → 16.42 | 89.6 → 89.4 | 23.35 → 23.11 | 23.11 | 35.1 |
| 30fps 150led | 22.69 → 16.96 | 89.6 → 89.9 | 23.34 → 23.18 | 23.18 | 85.3 |
| 30fps 300led | 25.93 → 16.89 | 90.2 → 89.9 | 23.27 → 23.25 | 23.25 | 169.3 |
| 30fps 600led | 29.05 → 17.51 | 88.1 → 90.3 | 23.42 → 23.52 | 23.52 | 342.4 |
| 60fps 60led | 29.37 → 18.89 | 88.2 → 88.8 | 37.59 → 37.56 | 37.56 | 57.1 |
| 60fps 150led | 32.85 → 22.44 | 88.5 → 89.1 | 38.07 → 37.72 | 37.72 | 138.8 |
| 60fps 300led | 25.50 → 22.91 | 88.3 → 89.9 | 37.14 → 38.05 | 38.05 | 277.0 |
| 60fps 600led | 26.28 → 22.92 | 89.2 → 89.2 | 37.48 → 37.30 | 37.30 | 543.1 |
| stress 60fps 600led | 26.08 → 27.75 | 91.8 → 91.3 | 37.93 → 38.17 | 38.17 | 555.8 |

The updated UI's full stress window lasted 1801.4 seconds, with mean CPU 27.75% vs baseline 26.08% (+1.67 percentage points) and mean PSS 91.3 vs 91.8 MiB. PSS ranged 87.0–95.9 MiB (first 88.6, last 93.0); no conclusive leak finding from one run. Send FPS 38.17 vs 37.93. 68,762 send frames and 68,762 push packets were counted in matched sample windows. Latest-observation P95 processing 4.566 ms, queue age 4.725 ms, UDP send 0.157 ms. The synthetic benchmark does not establish physical LED latency, dropped Wi-Fi packets, low-end TV temperatures, playback impact or MQTT overhead. Initial UI changes did not produce an obvious large FPS or memory regression in this single pair; CPU variance needs repeated physical comparison.

Gamma has been added since this candidate. The separate gamma comparison below is not the final 2.0 build.


## Gamma candidate comparison (January 1)

The gamma candidate `a356354ec75c4e1d60cd13cbdd80c9ec5b076d41` passed [run 53145792311](https://github.com/Robonavigators/GlowSync/actions/runs/53145792311). [Raw CSV](docs/benchmarks/2027-01-01-gamma.csv) (263 samples, including six additional non-neutral-curve samples). The benchmark profile and methodology are the same as above; each run used a separate hosted runner.

| Workload | Seconds | CPU % (one core) | Mean PSS MiB | Capture FPS | Send FPS | Loopback push FPS | DDP kbit/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| idle | 10.0 | 0.32 | 87.5 | 0.00 | 0.00 | 0.00 | 0.0 |
| 24fps 60led | 12.0 | 18.16 | 87.7 | 20.03 | 20.03 | 20.03 | 30.4 |
| 24fps 150led | 12.0 | 18.60 | 87.2 | 20.02 | 19.94 | 19.94 | 73.4 |
| 24fps 300led | 12.0 | 18.83 | 87.8 | 19.95 | 19.95 | 19.95 | 145.2 |
| 24fps 600led | 12.0 | 17.83 | 88.4 | 19.93 | 19.94 | 19.94 | 290.3 |
| 30fps 60led | 12.0 | 17.53 | 88.3 | 23.26 | 23.26 | 23.26 | 35.4 |
| 30fps 150led | 12.0 | 18.15 | 87.4 | 23.00 | 23.00 | 23.00 | 84.7 |
| 30fps 300led | 12.0 | 17.56 | 88.1 | 22.69 | 22.68 | 22.68 | 165.1 |
| 30fps 600led | 12.0 | 17.71 | 88.3 | 22.68 | 22.67 | 22.67 | 330.1 |
| 60fps 60led | 12.0 | 19.71 | 89.0 | 37.81 | 37.81 | 37.81 | 57.5 |
| 60fps 150led | 12.0 | 22.67 | 87.1 | 38.24 | 38.24 | 38.24 | 140.7 |
| 60fps 300led | 12.0 | 21.96 | 87.4 | 38.46 | 38.46 | 38.46 | 280.0 |
| 60fps 600led | 12.0 | 23.69 | 88.2 | 38.80 | 38.80 | 38.80 | 564.9 |
| stress 60fps 600led | 1801.3 | 23.72 | 89.7 | 38.13 | 38.13 | 38.13 | 555.1 |
| gamma 1 6 60fps 600led | 12.0 | 23.90 | 89.5 | 38.22 | 38.22 | 38.22 | 556.5 |

The neutral-gamma 30-minute stress run measured 23.72% of one core, 89.7 MiB mean PSS (86.1–93.6 MiB), and 38.13 send FPS; 68,681 sent frame and loopback push counts matched. Sampled-latest P95 processing, queue age and UDP send were 5.046, 5.195 and 0.165 ms, respectively. First and last PSS were 87.7 and 89.7 MiB; this is not proof of zero leaks. The 12-second gamma 1.6 supplemental workload measured 23.90% CPU, 89.5 MiB PSS and 38.22 send FPS. That is comparable to the short neutral 60 FPS / 600 LED workload (23.69%, 88.2 MiB, 38.80 FPS); a short single-run comparison does not establish precise overhead. The 60 FPS target remains capture-limited in this emulator. The final native MQTT candidate has a separate full benchmark in progress, including the matched MQTT-off/on comparison.


## First native MQTT candidate run (January 1; release gate NOT passed)

The performance instrumentation on `6646e9dc643c06deb6d1e2d56174439df3ac7db2` completed all workloads successfully in [run 53149614835](https://github.com/Robonavigators/GlowSync/actions/runs/53149614835). The overall job failed afterward: the separate native Home Assistant test subscribed to the same installation's retained availability topic after the benchmark, received its retained offline message, and interpreted it as a new disabled-client publication. The test identity is being isolated before rerunning. This is **not** a release-eligible run. Raw [287 samples](docs/benchmarks/2027-01-01-mqtt-first.csv) below are still measurement evidence, not a passing release gate.

| Workload | Seconds | CPU % (one core) | Mean PSS MiB | Capture FPS | Send FPS | Loopback push FPS | DDP kbit/s |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| idle | 10.0 | 0.46 | 99.7 | 0.00 | 0.00 | 0.00 | 0.0 |
| 24fps 60led | 12.1 | 31.24 | 99.3 | 16.11 | 16.11 | 16.11 | 24.5 |
| 24fps 150led | 12.1 | 29.46 | 99.9 | 19.06 | 19.06 | 19.06 | 70.2 |
| 24fps 300led | 12.1 | 32.49 | 100.3 | 19.87 | 19.96 | 19.96 | 145.3 |
| 24fps 600led | 12.1 | 34.19 | 100.4 | 19.97 | 19.97 | 19.97 | 290.7 |
| 30fps 60led | 12.1 | 33.87 | 99.7 | 23.46 | 23.46 | 23.46 | 35.7 |
| 30fps 150led | 12.1 | 33.48 | 99.5 | 23.70 | 23.70 | 23.70 | 87.2 |
| 30fps 300led | 12.1 | 33.23 | 99.4 | 23.62 | 23.62 | 23.62 | 171.9 |
| 30fps 600led | 12.1 | 33.87 | 99.0 | 23.70 | 23.70 | 23.70 | 345.1 |
| 60fps 60led | 12.1 | 36.03 | 99.7 | 39.23 | 39.15 | 39.15 | 59.5 |
| 60fps 150led | 12.1 | 42.58 | 99.6 | 39.57 | 39.49 | 39.49 | 145.3 |
| 60fps 300led | 12.1 | 41.91 | 99.2 | 38.42 | 38.42 | 38.42 | 279.7 |
| 60fps 600led | 12.1 | 42.62 | 100.2 | 35.27 | 35.02 | 34.94 | 508.7 |
| stress 60fps 600led | 1802.7 | 36.48 | 101.5 | 30.88 | 30.87 | 30.87 | 449.4 |
| gamma 1 6 60fps 600led | 12.1 | 30.44 | 102.1 | 33.94 | 33.94 | 33.94 | 494.2 |
| mqtt off 60fps 600led | 60.1 | 30.54 | 102.0 | 34.28 | 34.28 | 34.28 | 499.1 |
| mqtt on 60fps 600led | 60.2 | 36.84 | 104.6 | 36.15 | 36.12 | 36.12 | 525.9 |

The stress workload ran 1802.7 seconds, with 36.48% CPU, 101.5 MiB mean PSS (97.7–105.4 MiB) and 30.87 sent FPS. Against the earlier baseline, that is +10.40 percentage points CPU, +9.7 MiB PSS and about 18.6% lower measured FPS. P95 of sampled-latest processing, queue age and UDP send were 11.520, 13.732 and 2.008 ms. The 55,643 sent frame and push counts matched; this does not prove complete multi-packet receipt or real Wi-Fi loss. Both stress and matrix were run with the MQTT option disabled until the matched connection test. A meaningful slowdown is observed versus the earlier independent runners. Its cause is not established; we will repeat on the same app source and investigate before release.

Within this runner, MQTT off vs on (60 seconds each, same nominal 60 FPS / 600 LED workload) measured 30.54% vs 36.84% CPU, 102.0 vs 104.6 MiB PSS and 34.28 vs 36.12 sent FPS. This indicates an observed CPU increase of 6.30 points and PSS increase of 2.6 MiB; the frame rate variation and sampled-latest timings (processing 5.825 vs 13.481 ms, queue age 6.323 vs 15.572 ms) prevent a confident precise overhead estimate. The comparison is ordered, not interleaved, and both independent and within-run variance need further measurement. The benchmark does not establish physical TV, WLED, Home Assistant UI or playback performance.


## Repeated native MQTT benchmark (January 1; full job passed)

The exact candidate `d6b1b02cf4d2dc53274f08f4e1e02c70bdae6cc6` passed [run 53154950249](https://github.com/Robonavigators/GlowSync/actions/runs/53154950249), including 30-minute stress, all matrix workloads, gamma, MQTT comparison, isolated native integration tests and packaging. [Raw CSV](docs/benchmarks/2027-01-01-mqtt-repeat.csv) (287 samples). The production app sources are unchanged from the first native MQTT run; the test now isolates its installation identity and verifies retained offline availability separately.

| Workload | Seconds | CPU % (one core) | Mean PSS MiB | Capture FPS | Send FPS | Loopback push FPS | DDP kbit/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| idle | 10.0 | 0.30 | 99.8 | 0.00 | 0.00 | 0.00 | 0.0 |
| 24fps 60led | 12.0 | 14.30 | 101.9 | 15.95 | 15.95 | 15.95 | 24.2 |
| 24fps 150led | 12.0 | 14.54 | 101.5 | 19.86 | 19.86 | 19.86 | 73.1 |
| 24fps 300led | 12.0 | 15.71 | 99.4 | 19.94 | 19.94 | 19.94 | 145.2 |
| 24fps 600led | 12.0 | 16.29 | 99.1 | 19.94 | 19.94 | 19.94 | 290.4 |
| 30fps 60led | 12.0 | 15.63 | 99.4 | 22.93 | 22.93 | 22.93 | 34.8 |
| 30fps 150led | 12.0 | 16.69 | 99.9 | 23.27 | 23.27 | 23.27 | 85.6 |
| 30fps 300led | 12.0 | 16.33 | 100.1 | 23.35 | 23.35 | 23.35 | 170.0 |
| 30fps 600led | 12.0 | 17.03 | 100.0 | 23.27 | 23.27 | 23.27 | 338.8 |
| 60fps 60led | 12.0 | 18.73 | 99.3 | 37.49 | 37.49 | 37.49 | 57.0 |
| 60fps 150led | 12.0 | 21.76 | 99.6 | 37.96 | 37.96 | 37.96 | 139.7 |
| 60fps 300led | 12.0 | 21.88 | 99.8 | 38.05 | 38.06 | 38.06 | 277.0 |
| 60fps 600led | 12.0 | 22.42 | 99.9 | 38.14 | 38.14 | 38.14 | 555.3 |
| stress 60fps 600led | 1801.3 | 21.88 | 101.5 | 37.98 | 37.98 | 37.98 | 553.0 |
| gamma 1 6 60fps 600led | 12.0 | 24.02 | 101.4 | 38.47 | 38.47 | 38.47 | 560.2 |
| mqtt off 60fps 600led | 60.1 | 23.43 | 102.2 | 38.15 | 38.15 | 38.15 | 555.4 |
| mqtt on 60fps 600led | 60.1 | 22.72 | 103.8 | 37.68 | 37.68 | 37.68 | 548.6 |

In the repeated 30-minute stress window (1801.3 seconds), send rate was 37.98 FPS, CPU 21.88% of one core and mean PSS 101.5 MiB (97.6–105.0; first 100.8 and last 102.9). 68,418 sent frames and 68,418 loopback push counts matched. Sampled-latest P95 processing/queue/send: 4.701/4.835/0.136 ms. Relative to baseline, measured FPS is comparable (+0.1%), CPU is 4.20 percentage points lower and mean PSS is 9.7 MiB higher. The first run's slowdown did not reproduce on this separate hosted runner. These data do not prove a causal CPU improvement or zero memory leaks. The increased memory footprint is persistent. The verified debug APK is 13,377,671 bytes versus 11,026,096 bytes in the preceding release (+21.3%); the MQTT dependency and new functionality add size.

Within the repeat, MQTT disabled/enabled measured 23.43%/22.72% CPU, 102.2/103.8 MiB PSS and 38.15/37.68 send FPS. The enabled result is about 1.2% lower in sending rate. The two one-minute sequential samples do not prove exact overhead; the first run's higher CPU with MQTT did not reproduce. A supplemental same-host two-version capture comparison is underway. Physical TV, actual LED response, thermal behavior, real network loss, multiple-controller operation and video playback impact remain unmeasured.


## Same-host capture comparison (January 1)

[Run 53158684852](https://github.com/Robonavigators/GlowSync/actions/runs/53158684852) passed. Both exact revisions (gamma `a356354ec75c4e1d60cd13cbdd80c9ec5b076d41`, native `d6b1b02cf4d2dc53274f08f4e1e02c70bdae6cc6`) were built before tests and measured sequentially on the same hosted runner, each using a fresh Android TV emulator; MQTT was disabled in the native comparison. This is supplemental to the full native integration and 30-minute tests, not a substitute for them. The stress window here is two minutes. [Gamma CSV](docs/benchmarks/2027-01-01-paired-gamma.csv) and [native CSV](docs/benchmarks/2027-01-01-paired-native.csv) contain 95 samples each.

| Workload | Gamma → native CPU % of one core | Gamma → native PSS MiB | Gamma → native send FPS |
|---|---:|---:|---:|
| idle | 0.29 → 0.27 | 88.0 → 100.6 | 0.00 → 0.00 |
| 24fps 60led | 18.52 → 17.33 | 89.5 → 100.3 | 13.46 → 15.52 |
| 24fps 150led | 17.08 → 15.55 | 89.5 → 100.2 | 15.12 → 19.86 |
| 24fps 300led | 17.34 → 16.90 | 89.2 → 100.7 | 18.45 → 19.94 |
| 24fps 600led | 19.48 → 19.38 | 89.8 → 100.7 | 19.86 → 19.84 |
| 30fps 60led | 18.49 → 26.01 | 89.4 → 100.5 | 23.27 → 23.10 |
| 30fps 150led | 19.61 → 29.77 | 89.1 → 99.8 | 23.19 → 23.10 |
| 30fps 300led | 18.63 → 28.81 | 89.8 → 100.6 | 23.36 → 23.19 |
| 30fps 600led | 18.94 → 28.34 | 89.5 → 101.1 | 22.77 → 23.32 |
| 60fps 60led | 20.74 → 21.36 | 89.8 → 101.0 | 38.20 → 38.22 |
| 60fps 150led | 24.05 → 25.87 | 90.3 → 101.3 | 38.72 → 37.30 |
| 60fps 300led | 24.32 → 28.01 | 90.4 → 102.1 | 37.65 → 39.31 |
| 60fps 600led | 25.65 → 29.49 | 89.8 → 102.1 | 38.13 → 38.23 |
| stress 60fps 600led | 24.62 → 26.67 | 90.2 → 100.7 | 37.89 → 38.14 |
| gamma 1 6 60fps 600led | 25.57 → 24.69 | 89.0 → 100.5 | 37.29 → 38.40 |

The two-minute stress measurements were 37.89 vs 38.14 send FPS, CPU 24.62% vs 26.67% (+2.05 points), and mean PSS 90.2 vs 100.7 MiB (+10.4 MiB). The 4,550 and 4,580 respective sent frames matched loopback push counts. Sampled-latest P95 processing/queue/send were 5.599/5.708/0.145 ms and 5.488/5.599/0.221 ms. The prior large FPS slowdown was not reproduced. The 30 FPS matrix showed a CPU increase of 7.5–10.2 percentage points over gamma in this comparison; the separate successful native full run measured 15.63–17.03% CPU for the same 30 FPS configurations, so this is variable rather than a demonstrated persistent slowdown. Capture rates and receipt counts were comparable; no causal explanation is established. Memory overhead is repeatable. Investigate frame pacing and CPU variability, and validate on low-end physical hardware before making optimization or performance guarantees. The repeated full native and paired checks support the release as an emulator-tested debug build with these documented limitations, not a claim of zero regression. The actual 60 FPS target was not achieved by the synthetic capture workload.

Earlier paired attempts (53155024106 and 53156924452) failed due to the runner parent-shell ADB path and an unrelated older UI test assertion respectively; neither was treated as a successful comparison. The completed supplemental capture harness reuses the measured workload without the unrelated UI tests; the full native integration independently passed its actual UI/MQTT checks.
