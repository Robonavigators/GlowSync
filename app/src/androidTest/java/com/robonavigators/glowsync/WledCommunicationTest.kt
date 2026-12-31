package com.robonavigators.glowsync

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robonavigators.glowsync.network.DdpSender
import com.robonavigators.glowsync.network.InvalidWledInfoException
import com.robonavigators.glowsync.network.WledDevice
import com.robonavigators.glowsync.network.WledDiscovery
import com.robonavigators.glowsync.network.WledRealtime
import com.robonavigators.glowsync.network.WledHttpStatusException
import com.robonavigators.glowsync.network.verificationHelp
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WledCommunicationTest {
    private val loopback = InetAddress.getByName("127.0.0.1")

    private fun readMockInfo(body: String, status: Int = 200): WledDevice {
        val worker = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, loopback).use { server ->
                server.soTimeout = 3000
                val exchange = worker.submit<String> {
                    server.accept().use { socket ->
                        socket.soTimeout = 2500
                        val reader = socket.getInputStream().bufferedReader()
                        val request = reader.readLine()
                        while (true) if (reader.readLine().isNullOrEmpty()) break

                        val redirect = if (status in 300..399) "Location: /different-address\r\n" else ""
                        val reply = "HTTP/1.1 $status Mock\r\n${redirect}Content-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                        socket.getOutputStream().write(reply.toByteArray(Charsets.US_ASCII))
                        request
                    }
                }
                val result = runCatching {
                    WledDiscovery.readInfo(URL("http://127.0.0.1:${server.localPort}/json/info"), "127.0.0.1")
                }
                assertEquals("GET /json/info HTTP/1.1", exchange.get(3, TimeUnit.SECONDS))
                return result.getOrThrow()
            }
        } finally {
            worker.shutdownNow()
        }
    }

    @Test fun verifiesMockWledAndReadsLiveModeWithoutWritingState() {
        val result = readMockInfo(
            """{"name":"Test strip","ver":"0.16.0","leds":{"count":60,"lc":2,"seglc":[6,0,2]},"live":true,"lm":"DDP","liveseg":0}"""
        )
        assertEquals(60, result.ledCount)
        assertEquals(WledRealtime.DDP, result.realtime)
        assertTrue(result.whiteOnlySegments)
        assertEquals(0, result.realtimeSegment)
        assertTrue(result.verificationWarnings().contains("only to its main segment"))
        assertTrue(result.verificationWarnings().contains("need an RGB-capable segment"))
    }

    @Test fun olderAndMixedColorControllersDoNotShowFalseWarnings() {
        val legacy = readMockInfo("""{"ver":"0.15.0","leds":{"count":30}}""")
        assertEquals(30, legacy.ledCount)
        assertEquals(WledRealtime.UNKNOWN, legacy.realtime)
        assertNull(legacy.realtimeSegment)
        assertEquals("", legacy.verificationWarnings())

        val mixed = readMockInfo(
            """{"ver":"16.0.1","leds":{"count":60,"seglc":[1,2]},"live":false,"liveseg":-1}"""
        )
        assertEquals(60, mixed.ledCount)
        assertEquals(WledRealtime.IDLE, mixed.realtime)
        assertNull(mixed.realtimeSegment)
        assertEquals("", mixed.verificationWarnings())
    }

    @Test fun weakWifiSignalIsAReadOnlyHintNotAVerificationFailure() {
        for (signal in listOf(0, 29, 30, 100)) {
            val result = readMockInfo(
                """{"ver":"16.0.1","leds":{"count":60},"wifi":{"signal":$signal}}"""
            )
            assertEquals(signal, result.wifiSignalPercent)
            assertEquals(signal < 30, result.verificationWarnings().contains("$signal%"))
            if (signal < 30) assertTrue(result.verificationWarnings().contains("If using Wi-Fi"))
        }
    }

    @Test fun missingMalformedOrDisconnectedWifiDoesNotWarn() {
        val objects = listOf(
            """{}""", """{"signal":null}""", """{"signal":"12"}""",
            """{"signal":12.5}""", """{"signal":true}""", """{"signal":-1}""",
            """{"signal":101}""", """{"signal":0,"band":"not connected"}"""
        )
        for (wifi in objects) {
            val result = readMockInfo("""{"ver":"16.0.1","leds":{"count":60},"wifi":$wifi}""")
            assertNull(result.wifiSignalPercent)
            assertEquals("", result.verificationWarnings())
        }
    }

    @Test fun lowFreeHeapIsAnAdvisorySnapshot() {
        for (bytes in listOf(0L, 9999L, 10000L, 64000L, 4294967295L)) {
            val result = readMockInfo(
                """{"ver":"16.1.0","leds":{"count":60},"freeheap":$bytes}"""
            )
            assertEquals(bytes, result.freeHeapBytes)
            assertEquals(bytes < 10_000L, result.verificationWarnings().contains("low free RAM"))
            if (bytes < 10_000L) assertTrue(result.verificationWarnings().contains("$bytes bytes"))
        }
    }

    @Test fun absentOrMalformedFreeHeapDoesNotWarn() {
        for (field in listOf("", ",\"freeheap\":null", ",\"freeheap\":\"9999\"", ",\"freeheap\":9999.5",
            ",\"freeheap\":true", ",\"freeheap\":-1", ",\"freeheap\":4294967296")) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60}$field}""")
            assertNull(result.freeHeapBytes)
            assertEquals("", result.verificationWarnings())
        }
    }

    @Test fun uptimeIsAnOptionalControllerSnapshotInSeconds() {
        val samples = listOf(
            0L to "0s", 59L to "59s", 60L to "1m 0s",
            3_661L to "1h 1m 1s", 90_061L to "1d 1h 1m 1s",
            4_294_967_295L to "49710d 6h 28m 15s"
        )
        for ((seconds, expected) in samples) {
            val result = readMockInfo(
                """{"ver":"16.1.0","leds":{"count":60},"uptime":$seconds}"""
            )
            assertEquals(seconds, result.uptimeSeconds)
            assertEquals(" WLED uptime at check: $expected.", result.verificationDetails())
            assertEquals("", result.verificationWarnings())
        }
        val warned = readMockInfo("""{"ver":"16.1.0","leds":{"count":0},"uptime":20}""")
        assertTrue(warned.verificationDetails().contains("20s."))
        assertTrue(warned.verificationDetails().contains("no LEDs configured"))
    }

    @Test fun absentOrMalformedUptimeDoesNotInventAReading() {
        for (field in listOf("", ",\"uptime\":null", ",\"uptime\":\"10\"", ",\"uptime\":1.5",
            ",\"uptime\":true", ",\"uptime\":-1", ",\"uptime\":4294967296")) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60}$field}""")
            assertNull(result.uptimeSeconds)
            assertEquals("", result.verificationDetails())
        }
    }

    @Test fun currentEstimateIsReportedWithoutClaimingMeasuredPower() {
        for ((current, limit) in listOf(1 to 1, 850 to 1000, 1100 to 1000, 65000 to 65000)) {
            val result = readMockInfo(
                """{"ver":"16.1.0","leds":{"count":60,"pwr":$current,"maxpwr":$limit}}"""
            )
            assertEquals(current, result.estimatedCurrentMa)
            assertEquals(limit, result.reportedCurrentLimitMa)
            assertEquals(" WLED estimated LED current at check: $current mA; reported limit: $limit mA.", result.verificationDetails())
            assertEquals("", result.verificationWarnings())
        }
        val warned = readMockInfo("""{"ver":"16.1.0","leds":{"count":60,"pwr":800,"maxpwr":1000},"freeheap":9999}""")
        assertTrue(warned.verificationDetails().contains("800 mA"))
        assertTrue(warned.verificationDetails().contains("low free RAM"))
    }

    @Test fun missingDisabledOrMalformedCurrentEstimateIsNotInvented() {
        for (field in listOf("", ",\"pwr\":0,\"maxpwr\":0", ",\"pwr\":0,\"maxpwr\":1000",
            ",\"pwr\":800,\"maxpwr\":0", ",\"pwr\":800", ",\"maxpwr\":1000",
            ",\"pwr\":\"800\",\"maxpwr\":1000", ",\"pwr\":800,\"maxpwr\":\"1000\"",
            ",\"pwr\":null,\"maxpwr\":1000", ",\"pwr\":1.5,\"maxpwr\":1000",
            ",\"pwr\":true,\"maxpwr\":1000", ",\"pwr\":-1,\"maxpwr\":1000",
            ",\"pwr\":65001,\"maxpwr\":1000", ",\"pwr\":800,\"maxpwr\":65001")) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60$field}}""")
            assertEquals("", result.verificationDetails())
        }
    }

    @Test fun controllerFpsIsReportedAsAnOptionalSnapshotNotSyncFps() {
        for (fps in listOf(0, 1, 30, 255)) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60,"fps":$fps}}""")
            assertEquals(fps, result.controllerFps)
            assertEquals(" WLED reports $fps FPS at check (not sync FPS).", result.verificationDetails())
            assertEquals("", result.verificationWarnings())
        }
    }

    @Test fun reportsMatrixMappingWithoutRejectingMixedMatrixAndStrip() {
        val result = readMockInfo(
            """{"ver":"16.1.0","leds":{"count":100,"matrix":{"w":8,"h":8}}}"""
        )
        assertEquals(100, result.ledCount)
        assertEquals(8 to 8, result.matrixSize)
        assertTrue(result.verificationWarnings().contains("8×8 matrix"))
        assertTrue(result.verificationWarnings().contains("check WLED's LED mapping"))
    }

    @Test fun missingOrMalformedMatrixDoesNotInventMappingWarning() {
        for (field in listOf("", ",\"matrix\":null", ",\"matrix\":{}", ",\"matrix\":true",
            ""","matrix":{"w":8}""", ""","matrix":{"w":"8","h":8}""",
            ""","matrix":{"w":8,"h":0}""", ""","matrix":{"w":-1,"h":8}""",
            ""","matrix":{"w":8.5,"h":8}""", ""","matrix":{"w":65536,"h":8}""")) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60$field}}""")
            assertNull(result.matrixSize)
            assertEquals("", result.verificationWarnings())
        }
    }

    @Test fun missingOrMalformedControllerFpsDoesNotInventAReading() {
        for (field in listOf("", ",\"fps\":null", ",\"fps\":\"30\"", ",\"fps\":30.5",
            ",\"fps\":true", ",\"fps\":-1", ",\"fps\":256")) {
            val result = readMockInfo("""{"ver":"16.1.0","leds":{"count":60$field}}""")
            assertNull(result.controllerFps)
            assertEquals("", result.verificationDetails())
        }
    }

    @Test fun rejectsIncompleteOrMalformedWledInfoInsteadOfVerifyingIt() {
        val invalid = listOf(
            """{"ver":null,"leds":{"count":60}}""",
            """{"ver":"","leds":{"count":60}}""",
            """{"ver":16,"leds":{"count":60}}""",
            """{"ver":"16.0.1","leds":{}}""",
            """{"ver":"16.0.1","leds":{"count":"60"}}""",
            """{"ver":"16.0.1","leds":{"count":1.5}}""",
            """{"ver":"16.0.1","leds":{"count":-1}}"""
        )
        for (body in invalid) {
            try {
                readMockInfo(body)
                fail("Accepted incomplete or malformed WLED info: $body")
            } catch (_: InvalidWledInfoException) {
                // Verified HTTP response, not a valid WLED info object.
            }
        }
    }

    @Test fun rejectsNonSuccessHttpEvenWithAValidLookingInfoBody() {
        val body = """{"ver":"16.1.0","leds":{"count":60}}"""
        for (status in listOf(201, 204, 301, 302, 401, 403, 404, 429, 500, 503)) {
            try {
                readMockInfo(body, status)
                fail("Accepted HTTP $status as verified WLED")
            } catch (error: WledHttpStatusException) {
                assertEquals(status, error.status)
                assertTrue(verificationHelp(error).contains("HTTP $status"))
            }
        }
    }

    @Test fun invalidJsonOrHtmlDoesNotVerifyAController() {
        for (body in listOf("", "not JSON", "<html>Sign in</html>", "{", "[]")) {
            try {
                readMockInfo(body)
                fail("Accepted invalid info response")
            } catch (error: InvalidWledInfoException) {
                assertTrue(verificationHelp(error).contains("WLED information was incomplete"))
            }
        }
    }

    @Test fun explicitZeroLedCountHasAConfigurationWarning() {
        val result = readMockInfo("""{"ver":"16.0.1","leds":{"count":0}}""")
        assertEquals(0, result.ledCount)
        assertTrue(result.verificationWarnings().contains("no LEDs configured"))
    }

    @Test fun sendsACompleteDdpFrameToTheEmulatorLoopback() {
        DatagramSocket(4048, loopback).use { sink ->
            sink.soTimeout = 2500
            DdpSender("127.0.0.1").use { it.send(byteArrayOf(12, 34, 56)) }
            val packet = DatagramPacket(ByteArray(64), 64)
            sink.receive(packet)
            assertArrayEquals(byteArrayOf(0x41, 1, 11, 1, 0, 0, 0, 0, 0, 3, 12, 34, 56), packet.data.copyOf(packet.length))
        }
    }

    @Test fun sendsAFragmentedDdpFrameWithOnePushAndResetsTheNextFrame() {
        val pixels = ByteArray(1443) { (it % 251).toByte() } // 481 RGB pixels
        DatagramSocket(4048, loopback).use { sink ->
            sink.soTimeout = 2500
            fun receivePacket(): ByteArray {
                val packet = DatagramPacket(ByteArray(1500), 1500)
                sink.receive(packet)
                return packet.data.copyOf(packet.length)
            }
            DdpSender("127.0.0.1").use { sender ->
                sender.send(pixels)
                val packets = List(2) { receivePacket() }.sortedBy { it[6].toInt() and 0xff }
                val firstHeader = byteArrayOf(0x40, 1, 11, 1, 0, 0, 0, 0, 5, 0xa0.toByte())
                val lastHeader = byteArrayOf(0x41, 1, 11, 1, 0, 0, 5, 0xa0.toByte(), 0, 3)
                assertArrayEquals(firstHeader + pixels.copyOfRange(0, 1440), packets[0])
                assertArrayEquals(lastHeader + pixels.copyOfRange(1440, 1443), packets[1])

                sender.send(byteArrayOf(3, 2, 1))
                assertArrayEquals(byteArrayOf(0x41, 2, 11, 1, 0, 0, 0, 0, 0, 3, 3, 2, 1), receivePacket())
            }
        }
    }
}
