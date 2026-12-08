package com.robonavigators.glowsync.network

/**
 * WLED reports light-capability bits per segment. Its aggregate mask is an
 * intersection, so RGB can be absent there even when some segments support it.
 */
internal fun reportsWhiteOnlySegments(masks: List<Any?>?): Boolean {
    if (masks.isNullOrEmpty()) return false
    var foundWhite = false
    for (raw in masks) {
        val mask = (raw as? Int)?.takeIf { it in 0..255 } ?: return false
        val colorCapabilities = mask and 0b111
        if (mask == 0) continue // Inactive / no overlapping output.
        // RGB or an unrecognized configuration: don't infer white-only operation.
        if (colorCapabilities and 0b001 != 0 || colorCapabilities and 0b110 == 0) return false
        foundWhite = true
    }
    return foundWhite
}
