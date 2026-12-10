package com.robonavigators.glowsync.network

/** Optional WLED /json/info fields. A live stream is not evidence that our UDP reached the LEDs. */
enum class WledRealtime(val protocol: String? = null) {
    UNKNOWN, IDLE, ACTIVE, DDP("DDP"), UDP("UDP"), HYPERION("Hyperion"),
    E131("E1.31"), ARTNET("Art-Net"), DMX("DMX");

    fun warning(): String = when (this) {
        UNKNOWN, IDLE -> ""
        ACTIVE -> " WLED is already in live mode. Check for another sender if sync flickers."
        else -> " WLED is already in live mode ($protocol). Check for another sender if sync flickers."
    }
}

fun decodeWledRealtime(live: Boolean?, mode: String?): WledRealtime = when (live) {
    null -> WledRealtime.UNKNOWN // Older or alternate firmware can omit the field.
    false -> WledRealtime.IDLE
    true -> WledRealtime.entries.firstOrNull { it.protocol != null && it.protocol == mode } ?: WledRealtime.ACTIVE
}

/** WLED reports -1 for whole-strip realtime. Older builds may omit the field. */
internal fun decodeWledRealtimeSegment(value: Any?): Int? = (value as? Int)?.takeIf { it >= 0 }
