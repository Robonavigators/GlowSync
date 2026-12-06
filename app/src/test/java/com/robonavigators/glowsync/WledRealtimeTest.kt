package com.robonavigators.glowsync

import com.robonavigators.glowsync.network.WledRealtime
import com.robonavigators.glowsync.network.decodeWledRealtime
import org.junit.Assert.*
import org.junit.Test

class WledRealtimeTest {
    @Test fun missingOrIdleLiveFieldDoesNotWarn() {
        assertEquals(WledRealtime.UNKNOWN, decodeWledRealtime(null, "DDP"))
        assertEquals("", decodeWledRealtime(false, "DDP").warning())
    }

    @Test fun reportsKnownProtocolsAndDoesNotExposeArbitraryText() {
        assertEquals(WledRealtime.DDP, decodeWledRealtime(true, "DDP"))
        assertTrue(decodeWledRealtime(true, "Art-Net").warning().contains("Art-Net"))
        val arbitrary = "untrusted-source.local"
        assertEquals(WledRealtime.ACTIVE, decodeWledRealtime(true, arbitrary))
        assertFalse(decodeWledRealtime(true, arbitrary).warning().contains(arbitrary))
    }
}
