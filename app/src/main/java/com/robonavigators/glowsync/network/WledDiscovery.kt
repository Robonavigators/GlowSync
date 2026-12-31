package com.robonavigators.glowsync.network

import android.content.Context
import android.net.wifi.WifiManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONException

data class WledDevice(
    val name: String,
    val host: String,
    val ledCount: Int,
    val version: String,
    val realtime: WledRealtime = WledRealtime.UNKNOWN,
    val whiteOnlySegments: Boolean = false,
    val realtimeSegment: Int? = null,
    val wifiSignalPercent: Int? = null,
    val freeHeapBytes: Long? = null,
    val uptimeSeconds: Long? = null,
    val estimatedCurrentMa: Int? = null,
    val reportedCurrentLimitMa: Int? = null,
    val controllerFps: Int? = null,
    val matrixSize: Pair<Int, Int>? = null,
) {
    /** Controller-side snapshot, not a continuously updated timer or a reboot diagnosis. */
    fun verificationDetails(): String = buildString {
        uptimeSeconds?.let { seconds ->
            val days = seconds / 86_400L
            val hours = seconds / 3_600L % 24L
            val minutes = seconds / 60L % 60L
            append(" WLED uptime at check: ")
            if (days > 0) append("${days}d ")
            if (days > 0 || hours > 0) append("${hours}h ")
            if (days > 0 || hours > 0 || minutes > 0) append("${minutes}m ")
            append("${seconds % 60L}s.")
        }
        if (estimatedCurrentMa != null && reportedCurrentLimitMa != null) {
            append(" WLED estimated LED current at check: $estimatedCurrentMa mA; reported limit: $reportedCurrentLimitMa mA.")
        }
        controllerFps?.let { append(" WLED reports $it FPS at check (not sync FPS).") }
        append(verificationWarnings())
    }

    fun verificationWarnings(): String = buildString {
        append(realtime.warning())
        if (ledCount == 0) append(" WLED reports no LEDs configured. Check its LED outputs before syncing.")
        if (whiteOnlySegments) append(" WLED reports only white-capable segments. TV colors need an RGB-capable segment.")
        if (realtimeSegment != null) {
            append(" WLED sends live colors only to its main segment. Check that it covers all the LEDs you want to sync.")
        }
        matrixSize?.let { (width, height) ->
            append(" WLED reports a ${width}×${height} matrix. GlowSync uses a linear TV edge layout; check WLED's LED mapping if colors appear out of order.")
        }
        if (freeHeapBytes != null && freeHeapBytes < 10_000L) {
            append(" WLED reports low free RAM ($freeHeapBytes bytes). If sync stalls, stop sync and recheck.")
        }
        if (wifiSignalPercent != null && wifiSignalPercent < 30) {
            append(" WLED reports low Wi-Fi signal ($wifiSignalPercent%). If using Wi-Fi, check the controller’s connection.")
        }
    }
}
/** mDNS results are candidates only; the WLED JSON API verifies each one. */
class WledDiscovery(context: Context, private val onDevice: (WledDevice) -> Unit, private val onError: (String) -> Unit) : AutoCloseable {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val multicast = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.createMulticastLock("GlowSync discovery")?.apply { setReferenceCounted(false) }
    private val executor = ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,ArrayBlockingQueue(32),ThreadPoolExecutor.DiscardPolicy())
    @Volatile private var running = false
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) { }
        override fun onDiscoveryStopped(type: String) { }
        override fun onStartDiscoveryFailed(type: String, code: Int) { running=false; if (multicast?.isHeld == true) multicast.release(); onError("Discovery failed ($code); enter an address manually") }
        override fun onStopDiscoveryFailed(type: String, code: Int) { }
        override fun onServiceLost(service: NsdServiceInfo) { }
        override fun onServiceFound(service: NsdServiceInfo) {
            synchronized(queue) { if (!running || queue.size >= 32) return; if(queue.none { it.serviceName==service.serviceName && it.serviceType==service.serviceType }) queue.addLast(service) }
            resolveNext()
        }
    }
    private fun resolveNext() {
        val service = synchronized(queue) {
            if (!running || resolving || queue.isEmpty()) return
            resolving=true; queue.removeFirst()
        }
        try {
            @Suppress("DEPRECATION")
            nsd.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(s: NsdServiceInfo, code: Int) { finishResolve() }
                @Suppress("DEPRECATION")
                override fun onServiceResolved(s: NsdServiceInfo) {
                    val host=s.host?.hostAddress
                    if (host != null && running) try { executor.execute { try { val result=verify(host); if(running) onDevice(result) } catch (_: Exception) { } } } catch (_: java.util.concurrent.RejectedExecutionException) { }
                    finishResolve()
                }
            })
        } catch (_: Exception) { finishResolve() }
    }
    private fun finishResolve() { synchronized(queue) { resolving=false }; resolveNext() }

    fun start() { if (!running) { running=true; try { multicast?.acquire(); nsd.discoverServices("_http._tcp.",NsdManager.PROTOCOL_DNS_SD,listener) } catch (e: Exception) { running=false; if (multicast?.isHeld == true) multicast.release(); onError("Discovery unavailable: ${e.javaClass.simpleName}") } } }
    override fun close() { if (running) try { nsd.stopServiceDiscovery(listener) } catch (_: Exception) { }; running=false; synchronized(queue) { queue.clear() }; if (multicast?.isHeld == true) multicast.release(); executor.shutdownNow() }
    companion object {
        fun verify(host: String): WledDevice {
            validateWledHost(host)
            return readInfo(URL("http://$host/json/info"), host)
        }

        /** Read-only JSON info for the verifier; the public entry point fixes the route and disallows redirects. */
        internal fun readInfo(endpoint: URL, host: String): WledDevice {
            val c=endpoint.openConnection() as HttpURLConnection
            c.connectTimeout=2500; c.readTimeout=2500; c.instanceFollowRedirects=false
            try {
                val status = c.responseCode
                if (status != HttpURLConnection.HTTP_OK) throw WledHttpStatusException(status)
                val json = try { JSONObject(c.inputStream.bufferedReader().use { reader ->
                    val text=StringBuilder(); val chunk=CharArray(4096)
                    while(true) { val n=reader.read(chunk); if(n<0) break; if (text.length+n>65536) throw InvalidWledInfoException(); text.append(chunk,0,n) }
                    text.toString()
                }) } catch (_: JSONException) { throw InvalidWledInfoException() }
                // JSONObject's optInt/optString coerce missing or malformed fields into
                // plausible values. Require the documented types before verifying a device.
                val version = (json.opt("ver") as? String)?.takeIf { it.isNotBlank() }
                    ?: throw InvalidWledInfoException()
                val leds = json.optJSONObject("leds") ?: throw InvalidWledInfoException()
                val count = (leds.opt("count") as? Int)?.takeIf { it >= 0 }
                    ?: throw InvalidWledInfoException()
                val masks = leds.optJSONArray("seglc")?.let { values -> List(values.length()) { values.opt(it) } }
                // Optional signal quality is a snapshot, not packet loss or the TV’s signal.
                // Some builds also report that Wi-Fi is disconnected (e.g. wired use).
                val wifi = json.optJSONObject("wifi")
                val signal = (wifi?.opt("signal") as? Int)?.takeIf { it in 0..100 && wifi?.opt("band") != "not connected" }
                // The WLED info API reports free heap in bytes; this is a snapshot.
                val heap = when (val value = json.opt("freeheap")) {
                    is Int -> value.toLong()
                    is Long -> value
                    else -> null
                }?.takeIf { it in 0L..4_294_967_295L }
                // WLED uptime is seconds since boot/reset (uint32); never infer a value.
                val uptime = when (val value = json.opt("uptime")) {
                    is Int -> value.toLong()
                    is Long -> value
                    else -> null
                }?.takeIf { it in 0L..4_294_967_295L }
                // Positive ABL readings only: zero may mean no estimate is available.
                // These are controller estimates, not measured current or a safety assessment.
                val current = (leds.opt("pwr") as? Int)?.takeIf { it in 1..65_000 }
                val limit = (leds.opt("maxpwr") as? Int)?.takeIf { it in 1..65_000 }
                // The info endpoint exposes the controller's current frame-rate snapshot.
                // It is not the TV's rate, a DDP receipt count, or physical LED latency.
                val fps = (leds.opt("fps") as? Int)?.takeIf { it in 0..255 }
                // WLED includes this object for configured 2D matrices. A mixed
                // matrix/strip setup is possible, so don't infer a physical pixel count.
                val matrix = leds.optJSONObject("matrix")
                val width = (matrix?.opt("w") as? Int)?.takeIf { it in 1..65_535 }
                val height = (matrix?.opt("h") as? Int)?.takeIf { it in 1..65_535 }
                val matrixSize = if (width != null && height != null) width to height else null
                return WledDevice(json.optString("name","WLED"), host, count, version,
                    decodeWledRealtime(json.opt("live") as? Boolean, json.opt("lm") as? String),
                    reportsWhiteOnlySegments(masks),
                    decodeWledRealtimeSegment(json.opt("liveseg")),
                    signal, heap, uptime, current, limit, fps, matrixSize)
            } finally { c.disconnect() }
        }
    }
}
