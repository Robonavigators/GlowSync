package com.robonavigators.glowsync.network

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** The HTTP endpoint responded, but did not identify a valid WLED device. */
class InvalidWledInfoException : IllegalArgumentException()

/** Gives testers actionable guidance without exposing internal exception names. */
fun verificationHelp(error: Exception): String = when (error) {
    is UnknownHostException -> "Address not found. Check the IP address or hostname and your local network."
    is SocketTimeoutException -> "Connection timed out. Check that the TV and WLED are on the same reachable network."
    is ConnectException -> "Could not reach WLED. Check its address, power, and network connection."
    is InvalidWledInfoException -> "The address responded, but WLED information was incomplete. Check the controller address and firmware."
    is IllegalArgumentException -> "Check the address (without http:// or a port) and confirm the device is running WLED."
    else -> "Could not verify WLED. Check its address and open its web interface from another device."
}

/** Reject URL syntax before constructing the fixed /json/info verification endpoint. */
fun validateWledHost(host: String) {
    require(host.isNotBlank() && host.none {
        it.isWhitespace() || it.code < 32 || it.code == 127 || it in "/\\@:#?%"
    }) { "Enter a plain IP address or hostname without URL components" }
}

/** Compare valid local layout counts with the last verified controller count, not physical LEDs. */
fun layoutCountHint(sides: List<String>, reportedCount: Int?): String? {
    if (reportedCount == null || reportedCount <= 0 || sides.size != 4) return null
    val counts = sides.map { it.toIntOrNull()?.takeIf { n -> n in 0..1000 } ?: return null }
    val total = counts.sum()
    if (total !in 1..2000 || total == reportedCount) return null
    val summary = "Layout: $total LEDs. WLED last reported $reportedCount."
    return if (total > reportedCount) "$summary Check the side counts or WLED output size."
    else "$summary If syncing the whole strip, check the side counts."
}
