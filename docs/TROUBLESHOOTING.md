# Troubleshooting GlowSync

## WLED does not appear

Ensure the TV and WLED controller can reach each other. Multicast discovery can be blocked by Wi-Fi isolation or router configuration; enter the controller's IP or hostname manually and use **Test connection**. A successful `/json/info` response verifies HTTP reachability, not DDP delivery. Check WLED's real-time configuration, UDP port 4048, LED count and local firewall. Use a trusted network: WLED HTTP and DDP are unencrypted.

## Connection test passes, but the LEDs keep showing a WLED effect

1. Stop GlowSync sync and run **Test connection**. If WLED still reports realtime input, pause any other sender you control (for example, another screen-sync app). Allow its realtime session to time out, then test again. The status is a snapshot; it doesn't identify the sender.
2. With sync still stopped, choose **Send LED test** and watch the strip. If the test pattern appears, at least that manual frame made it to the strip. If manual output works but screen sync doesn't, move to the capture checks below instead of changing networking settings.
3. If the test pattern never appears, check whether WLED's [live data override](https://kno.wled.ge/interfaces/json-api/#contents-of-the-state-object) is active. If it isn't, check the local path from the TV to the controller for [DDP on UDP 4048](https://kno.wled.ge/interfaces/ddp/). HTTP verification and a successful UDP send do not confirm visible output. Don't open the port to the internet.

## Connection test passes, but only part of the strip responds

1. Stop GlowSync capture and run **Test connection**. If GlowSync reports that WLED applies realtime input to the main segment only, check that segment's range in WLED. The warning describes the controller's reported configuration; it does not prove a packet reached the strip.
2. In Calibration, compare the total side counts against the last verified WLED count. Test the connection again if WLED's setup changed. Fewer mapped LEDs can be intentional; the comparison is a hint, not a physical measurement. With sync still stopped, use GlowSync's one-LED marker to compare the first and last expected LEDs. If the whole span responds but the order is wrong, check GlowSync's edge counts, offset and direction. If the span is short, compare the expected LED count with WLED's configured output and segment range before changing anything.
3. If the warning is absent, don't rule out segment configuration: some firmware omits the relevant field. A successful HTTP check does not confirm [DDP delivery](https://kno.wled.ge/interfaces/ddp/) or visible output.

## LEDs are in the wrong place

Set counts for top, right, bottom and left; use zero for an absent edge. With sync stopped, send the one-LED marker and step through the strip. Adjust starting corner, offset and reverse until the physical path agrees with the preview. A UDP test frame is not an acknowledgement; inspect the strip itself.

## Screen is black or capture stops

Android may prevent capture of protected video, secure windows and HDMI inputs. A dark scene and blocked content may look alike. Select a dark-frame fallback if appropriate, or use the standalone LED test. If projection is stopped, revoked or the TV sleeps, start a new session and accept the system prompt. Android TV implementations vary; test on the actual device.

## Flicker or lag

1. Stop screen sync and send one **LED test** frame. If the test pattern never appears, follow the [connection checks above](#connection-test-passes-but-the-leds-keep-showing-a-wled-effect) before changing frame-rate settings.
2. If **Test connection** reports low WLED Wi-Fi signal, try improving the controller’s Wi-Fi connection, then retest the same scene. The reading is a controller-side snapshot, not the TV’s signal or a packet-loss measurement; ignore the Wi-Fi hint if the controller uses Ethernet.
3. If the test pattern appears but moving video flickers, replay the same scene in **Balanced** with a lower GlowSync FPS cap. Keep the WLED configuration and smoothing unchanged while comparing. Improvement points to a rate-sensitive problem; it doesn't distinguish TV load, Wi-Fi, or the controller. Use smoothing separately to tune how quickly colors change.
4. Don't raise the cap just because newer WLED builds advertise faster realtime updates. The [upstream refresh-rate change](https://github.com/wled/WLED/pull/5967) shipped in [WLED 16.1.0](https://github.com/wled/WLED/releases/tag/v16.1.0) and applies to DDP frames marked ready to display (PUSH). It doesn't guarantee a particular frame rate on your controller or strip. See the README's external measurement procedure for actual screen-to-LED latency; GlowSync's UDP-call timing measures local work only.

## WLED stops responding when sync starts

Open the controller's WLED page from another device on your local network. Check whether it responds before starting GlowSync, while the problem is occurring, and after stopping sync. If only the LEDs stop changing but the WLED page still responds, use the [connection checks above](#connection-test-passes-but-the-leds-keep-showing-a-wled-effect). If the page itself becomes unreachable, note whether it recovers after sync stops; an unreachable page alone does not distinguish a firmware hang from a network or power problem.

When comparing reports of stutter, note the **WLED FPS at check** before and after the problem. The value describes a snapshot of controller activity; it is not evidence of missed DDP packets or actual visible refresh, and idle effects may have a low or zero rate.

Check the reported **WLED uptime at check** before starting sync and again after the controller becomes reachable. A much shorter uptime can suggest that the controller restarted; a normal first boot or manual restart can also explain it. This snapshot is not proof of a crash, inadequate power or network failure.

If **Test connection** reports low free RAM, the controller reported less than 10,000 bytes of available heap in its [read-only info snapshot](https://kno.wled.ge/interfaces/json-api/#info-object). This is not a measurement of the TV's memory, nor proof that memory caused a stall. Stop sync, retest and note the readings and firmware version. GlowSync does not change the controller's settings or reboot it automatically.

For an ESP32-C3 controller, record the WLED firmware version and whether a single LED test frame or only continuous sync triggers the problem. WLED lists a [C3 DDP deadlock fix](https://github.com/wled/WLED/pull/5984) in its [16.1.0 stable release notes](https://github.com/wled/WLED/releases/tag/v16.1.0). This release also includes security fixes; back up WLED configuration and presets and verify the appropriate firmware for your controller before upgrading. The release does not prove the cause on your hardware, and is not required by GlowSync. Include the firmware version and these observations in a bug report; leave out controller addresses and credentials.

## Build or install fails

Install JDK 17 or newer and Android SDK 35, then run `./gradlew testDebugUnitTest lintDebug assembleDebug`. Confirm ADB sees an authorized device with `adb devices` before installing. Android Studio can manage the SDK and open the project directly.
