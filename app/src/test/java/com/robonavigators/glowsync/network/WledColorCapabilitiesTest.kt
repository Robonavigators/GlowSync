package com.robonavigators.glowsync.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WledColorCapabilitiesTest {
    @Test fun recognizesWhiteOnlyWithInactiveSegments() {
        assertTrue(reportsWhiteOnlySegments(listOf(0, 2, 6)))
        assertTrue(reportsWhiteOnlySegments(listOf(4)))
    }

    @Test fun doesNotWarnOnMixedOrRgbwSegments() {
        assertFalse(reportsWhiteOnlySegments(listOf(1, 2)))
        assertFalse(reportsWhiteOnlySegments(listOf(3)))
        assertFalse(reportsWhiteOnlySegments(listOf(7)))
    }

    @Test fun treatsMissingOrMalformedCapabilitiesAsUnknown() {
        assertFalse(reportsWhiteOnlySegments(null))
        assertFalse(reportsWhiteOnlySegments(emptyList()))
        assertFalse(reportsWhiteOnlySegments(listOf(0, 0)))
        assertFalse(reportsWhiteOnlySegments(listOf(2, "6")))
        assertFalse(reportsWhiteOnlySegments(listOf(2, 256)))
        assertFalse(reportsWhiteOnlySegments(listOf(2, 8)))
    }
}
