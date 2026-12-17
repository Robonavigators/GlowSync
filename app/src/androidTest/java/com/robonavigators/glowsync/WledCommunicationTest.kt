package com.robonavigators.glowsync

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robonavigators.glowsync.network.DdpSender
import com.robonavigators.glowsync.network.WledDiscovery
import com.robonavigators.glowsync.network.WledRealtime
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

    @Test fun verifiesMockWledAndReadsLiveModeWithoutWritingState() {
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
                        val body = """{"name":"Test strip","ver":"0.16.0","leds":{"count":60,"lc":2,"seglc":[6,0,2]},"live":true,"lm":"DDP","liveseg":0}"""
                        val reply = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                        socket.getOutputStream().write(reply.toByteArray(Charsets.US_ASCII))
                        request
                    }
                }
                val result = WledDiscovery.readInfo(URL("http://127.0.0.1:${server.localPort}/json/info"), "127.0.0.1")
                assertEquals("GET /json/info HTTP/1.1", exchange.get(3, TimeUnit.SECONDS))
                assertEquals(60, result.ledCount)
                assertEquals(WledRealtime.DDP, result.realtime)
                assertTrue(result.whiteOnlySegments)
                assertEquals(0, result.realtimeSegment)
                assertTrue(result.verificationWarnings().contains("only to its main segment"))
                assertTrue(result.verificationWarnings().contains("need an RGB-capable segment"))
            }
        } finally {
            worker.shutdownNow()
        }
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
