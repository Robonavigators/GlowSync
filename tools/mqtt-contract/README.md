# Native Home Assistant MQTT contract (development)

This is an isolated JVM validation project, **not an available GlowSync app setting yet**. The Android production APK does not include the MQTT library. It tests the discovery and command contract against a real loopback Mosquitto broker using HiveMQ's official 1.4.2 Java client (Apache-2.0, published November 2026). The Android integration must still validate dependency size, API/ABI support, TLS hostname verification, credentials stored using Android Keystore, Last Will, reconnect backoff and UI/service lifecycle before enabling the feature.

The proposed entities use installation-specific IDs and distinguish actual reported state from commands. Retained commands and invalid ranges are rejected. An ON command requests local capture consent rather than granting permission; only the resident Android app can start a permitted capture. No physical WLED or Home Assistant instance is contacted by the test.

Run **MQTT broker contract** in Actions. A disposable loopback Mosquitto broker is used; no external broker, account or keys. Discovery follows [official Home Assistant MQTT docs](https://www.home-assistant.io/integrations/mqtt/). Client details: [HiveMQ MQTT Client v1.4.2](https://github.com/hivemq/hivemq-mqtt-client/releases/tag/v1.4.2).
