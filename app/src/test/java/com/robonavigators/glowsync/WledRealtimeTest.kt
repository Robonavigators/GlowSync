package com.robonavigators.glowsync

import com.robonavigators.glowsync.network.WledRealtime
import com.robonavigators.glowsync.network.decodeWledRealtime
import com.robonavigators.glowsync.network.decodeWledRealtimeSegment
import org.junit.Assert.*
import org.junit.Test

class WledRealtimeTest {
    @Test fun missingOrIdleLiveFieldDoesNotWarn() {
        assertEquals(WledRealtime.UNKNOWN, decodeWledRealtime(null, "DDP"))
        assertEquals("", decodeWledRealtime(false, "DDP").warning())
    }

    @Test fun onlyRecognizesExplicitNonnegativeRealtimeSegmentIds() {
        assertEquals(0, decodeWledRealtimeSegment(0))
        assertEquals(2, decodeWledRealtimeSegment(2))
        for (unrestrictedOrUnknown in listOf(null, -1, -2, "0", true, 1.5)) {
            assertNull(decodeWledRealtimeSegment(unrestrictedOrUnknown))
        }
    }

    @Test fun reportsKnownProtocolsAndDoesNotExposeArbitraryText() {
        assertEquals(WledRealtime.DDP, decodeWledRealtime(true, "DDP"))
        assertTrue(decodeWledRealtime(true, "Art-Net").warning().contains("Art-Net"))
        val arbitrary = "untrusted-source.local"
        assertEquals(WledRealtime.ACTIVE, decodeWledRealtime(true, arbitrary))
        assertFalse(decodeWledRealtime(true, arbitrary).warning().contains(arbitrary))
    }
}
