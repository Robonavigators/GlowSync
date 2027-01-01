# Privacy and networking

GlowSync analyzes permitted screen frames locally in memory. It does not save screen recordings or screenshots, upload frames, require a cloud account, or include analytics. Device and calibration settings are stored locally in app-private preferences; Settings can clear them.

Screen capture always uses Android's system consent flow. Protected content, secure windows and some inputs can be unavailable; GlowSync does not bypass those restrictions. The foreground service displays an active synchronization notification and stops when requested or when the display sleeps.

WLED discovery and controller information use local HTTP, and RGB output uses unencrypted DDP over UDP. Use a trusted network. A successful UDP send does not confirm receipt or LED output.

## Optional Home Assistant integration (2.0 development)

The optional MQTT integration is disabled by default. A user explicitly supplies the broker address, port and optional credentials; GlowSync does not scan for MQTT brokers or connect to cloud services automatically. Broker configuration is encrypted locally using Android Keystore-backed AES-GCM; app backup is disabled. Resetting local app data removes the saved broker configuration. A broker test sends only a connection attempt, not discovery or WLED screen values.

When enabled, the user-selected broker receives the random installation's discovery identifiers, availability, numeric lighting settings, dark-screen response mode, actual capture/streaming status, analyzed FPS, single-controller HTTP verification status and the duration of the last successful WLED HTTP check. No screen pixels, WLED addresses, passwords or personal identifiers are published as MQTT state. MQTT broker credentials are used only for authentication. Enable TLS with a trusted certificate and matching hostname to encrypt the connection; otherwise MQTT is unencrypted.

MQTT commands can modify the supported lighting settings or request a stop. A remote ON command cannot start a new capture session without Android's local consent prompt. Retained command replays are rejected; state and discovery are retained for availability and recovery. The session is active only while the app is visible or a permitted capture is active; it disconnects when disabled or inactive. There is no new permanent background service. See [setup and tested entity details](HOME_ASSISTANT.md).
