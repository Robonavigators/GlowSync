# Home Assistant (development build)

GlowSync 2.0.0 includes the optional native MQTT integration. It was verified using an Android TV emulator and an authenticated local MQTT broker; a complete Home Assistant installation still requires validation. The integration is disabled by default, needs no HACS, and does not contact a cloud service.

## Get connected

1. Set up the official [MQTT integration](https://www.home-assistant.io/integrations/mqtt/) with your own broker, such as Mosquitto. Create a limited broker account for GlowSync if credentials are required.
2. On your TV, open GlowSync, select **Settings**, then **Home Assistant settings**.
3. Enter the broker's local hostname or address. Enter username and password if required. Open **Advanced options** for the port (1883 by default) and TLS. Use a trusted broker certificate with a matching hostname; the client does not bypass certificate checks. MQTT without TLS is unencrypted.
4. Select **Test connection**, then **Save and enable**. Home Assistant should discover the GlowSync device automatically once the broker session connects. No extra integration download is needed.
5. To stop MQTT activity, select **Disable Home Assistant**. Saved broker credentials are encrypted using Android Keystore. Clearing the app's local data also removes the saved MQTT configuration.

The session runs while the GlowSync UI is visible or a permitted capture session is active. When neither is true, the integration disconnects and the device becomes unavailable. Unexpected connection loss uses a retained Last Will, and reconnects restore discovery and state. Android may terminate an idle app; availability is not a promise of a permanent background agent.

## Controls and actual state

| Entity | Behavior |
|---|---|
| Ambient lighting | OFF stops capture. ON requests consent locally; the TV user still approves Android's capture prompt. |
| Brightness, saturation | 0–200%, synced with the same local settings. |
| Gamma | 0.5–2.5, neutral 1.0. |
| Red, green, blue balance | 0–200% per channel. |
| Transition smoothing | 0–1000 ms. |
| Dark screen response | Follow screen, Hold 2 seconds, Static warm. |
| Screen capture, streaming | Actual session status and observed outgoing activity, not commanded or assumed LED output. |
| Capture rate | Analyzed frames per second. |
| HTTP-verified WLED controllers | 0 or 1 for the existing single-controller stream, based on the last actual verification. |
| Last WLED HTTP check | Duration of the existing verification request, including response parsing. Unknown if no successful check. Not UDP RTT or physical LED latency. |
| Availability | MQTT online/offline from the broker session. |

The Home Assistant entity IDs may differ on your installation; use the actual entities shown under the discovered GlowSync device. WLED device-specific multiple simultaneous outputs, individual LEDs and custom zones are still planned, not part of this implementation.

For example, you can use an automation to reduce brightness in the evening once the device is available:

```yaml
actions:
  - action: number.set_value
    target:
      entity_id: number.glowsync_brightness # Replace with your discovered entity ID.
    data:
      value: 65
```

Do not configure retained command messages. GlowSync rejects retained commands on subscription replay, validates numeric ranges and known modes, and never reports a remote start as successful until Android actually permits capture. Changed local values are published to state topics, not back to command topics.

## Privacy and verification

Screen pixels stay in the capture pipeline and are never included in MQTT. Only the listed settings and numeric/status diagnostics leave the TV for the user-configured broker. The integration is independent of WLED's HTTP/DDP stream. No automatic discovery of MQTT brokers or credentials; the user chooses the endpoint. The transport is tested independently using a disposable loopback Mosquitto broker; Android emulator tests and actual APK behavior are being verified. Real Home Assistant discovery and physical Android TV/WLED compatibility must still be checked. Don't interpret broker acknowledgement or a UDP send as proof of visible LED response.

Technical implementation: [MQTT contract and fixture](../tools/mqtt-contract/README.md). Performance: [BENCHMARKS.md](../BENCHMARKS.md).
