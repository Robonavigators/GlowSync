package com.robonavigators.glowsync

import com.robonavigators.glowsync.network.verificationHelp
import com.robonavigators.glowsync.network.layoutCountHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import com.robonavigators.glowsync.network.InvalidWledInfoException
import com.robonavigators.glowsync.network.WledHttpStatusException
import com.robonavigators.glowsync.network.validateWledHost
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VerificationHelpTest {
    @Test fun failuresSuggestRelevantNextSteps() {
        assertTrue(verificationHelp(UnknownHostException()).contains("Address not found"))
        assertTrue(verificationHelp(SocketTimeoutException()).contains("timed out"))
        assertTrue(verificationHelp(ConnectException()).contains("power"))
        assertTrue(verificationHelp(IllegalArgumentException()).contains("without http://"))
        assertTrue(verificationHelp(InvalidWledInfoException()).contains("WLED information was incomplete"))
        assertTrue(verificationHelp(Exception()).contains("web interface"))
        assertTrue(verificationHelp(WledHttpStatusException(302)).contains("direct local address"))
        assertTrue(verificationHelp(WledHttpStatusException(403)).contains("Access denied"))
        assertTrue(verificationHelp(WledHttpStatusException(404)).contains("not found"))
        assertTrue(verificationHelp(WledHttpStatusException(503)).contains("busy"))
    }

    @Test fun comparesOnlyValidCountsAgainstPreviouslyVerifiedController() {
        val layout = listOf("30", "18", "30", "18")
        assertEquals("Layout: 96 LEDs. WLED last reported 60. Check the side counts or WLED output size.", layoutCountHint(layout, 60))
        assertEquals("Layout: 96 LEDs. WLED last reported 120. If syncing the whole strip, check the side counts.", layoutCountHint(layout, 120))
        assertNull(layoutCountHint(layout, 96))
        assertNull(layoutCountHint(layout, null))
        assertNull(layoutCountHint(layout, 0))
        assertNull(layoutCountHint(listOf("0", "0", "0", "0"), 60))
        assertNull(layoutCountHint(listOf("30", "", "30", "18"), 60))
        assertNull(layoutCountHint(listOf("30", "-1", "30", "18"), 60))
        assertNull(layoutCountHint(listOf("1001", "18", "30", "18"), 60))
        assertNull(layoutCountHint(listOf("1000", "1000", "30", "18"), 60))
        assertNull(layoutCountHint(listOf("30", "18"), 60))
    }

    @Test fun acceptsPlainControllerAddresses() {
        listOf("192.168.0.42", "wled.local", "WLED-ABC.local", "my_controller.local")
            .forEach(::validateWledHost)
    }

    @Test fun rejectsUrlComponentsAndWhitespaceInControllerAddresses() {
        for (host in listOf(
            "", " ", "http://wled.local", "wled.local:80", "wled.local/path",
            "wled.local?wrong", "wled.local#fragment", "wled.local\\other",
            "wled.local\n", "wled.local%2F"
        )) {
            try {
                validateWledHost(host)
                fail("Accepted invalid controller address: $host")
            } catch (_: IllegalArgumentException) {
                // Expected: verification must not construct a URL from these inputs.
            }
        }
    }
}
