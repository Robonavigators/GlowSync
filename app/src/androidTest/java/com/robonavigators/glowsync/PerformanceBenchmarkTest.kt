package com.robonavigators.glowsync

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robonavigators.glowsync.capture.LiveStatus
import com.robonavigators.glowsync.capture.ProjectionService
import com.robonavigators.glowsync.mqtt.HomeAssistantManager
import com.robonavigators.glowsync.mqtt.MqttSettingsStore
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A disposable emulator workload. No test hook or synthetic capture path in the production APK. */
@RunWith(AndroidJUnit4::class)
class PerformanceBenchmarkTest {
    @Test fun captureAndLoopbackMatrix() {
        assumeTrue("Opt-in benchmark only", InstrumentationRegistry.getArguments().getString("benchmark") == "true")
        assertTrue("Disposable emulator required", Build.FINGERPRINT.contains("generic") ||
            Build.MODEL.contains("sdk", ignoreCase = true) || Build.HARDWARE.contains("ranchu"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("glowsync", Context.MODE_PRIVATE)
        val previous = prefs.all.toMap()
        val ui = instrumentation.uiAutomation
        val frames = AtomicLong()
        val packets = AtomicLong()
        val bytes = AtomicLong()
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val mqttFixture=InstrumentationRegistry.getArguments().getString("mqttFixture")=="true"
        val mqttStore=MqttSettingsStore(context)
        // This test is opt-in and explicitly emulator-only.
        mqttStore.forget()
        val stressSeconds = InstrumentationRegistry.getArguments().getString("stressSeconds")?.toIntOrNull()?.coerceIn(0,1800) ?: 1800
        fun find(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
            if (node == null || node.text?.toString() == label) return node
            for (i in 0 until node.childCount) find(node.getChild(i), label)?.let { return it }
            return null
        }
        fun click(vararg labels: String) {
            repeat(40) {
                var node = labels.firstNotNullOfOrNull { find(ui.rootInActiveWindow,it) }
                if (node != null) {
                    while (node != null && !node.isClickable) node = node.parent
                    if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
                }
                Thread.sleep(250)
            }
            error("Could not click " + labels.joinToString())
        }
        fun status(line: String) {
            android.util.Log.i("GlowSyncBench", line)
            instrumentation.sendStatus(2, Bundle().apply { putString("benchmark",line) })
        }
        fun sample(label: String, seconds: Int, interval: Int) {
            var start = SystemClock.elapsedRealtime()
            var cpu = Process.getElapsedCpuTime()
            var sent = LiveStatus.sent
            var analyzed = LiveStatus.analyzed
            var received = frames.get()
            var packetCount = packets.get()
            var byteCount = bytes.get()
            var dropped = LiveStatus.dropped
            repeat(seconds / interval) {
                Thread.sleep(interval * 1000L)
                val now = SystemClock.elapsedRealtime()
                val span = (now - start).coerceAtLeast(1)
                val cpuNow=Process.getElapsedCpuTime()
                val sentNow=LiveStatus.sent; val analyzedNow=LiveStatus.analyzed
                val receivedNow=frames.get(); val packetNow=packets.get(); val byteNow=bytes.get()
                val dropsNow=LiveStatus.dropped
                status(String.format(Locale.US,
                    "%s,%d,%.2f,%d,%.2f,%.2f,%.2f,%d,%d,%d,%d,%.3f,%.3f,%.3f,%d,%b",
                    label,span,100.0*(cpuNow-cpu)/span,Debug.getPss(),
                    1000.0*(analyzedNow-analyzed)/span,1000.0*(sentNow-sent)/span,
                    1000.0*(receivedNow-received)/span,packetNow-packetCount,byteNow-byteCount,
                    sentNow-sent,receivedNow-received,LiveStatus.processingMs,LiveStatus.frameAgeMs,
                    LiveStatus.sendMs,dropsNow-dropped,LiveStatus.active))
                if(label != "idle") assertTrue("Capture became inactive during $label",LiveStatus.active)
                start=now; cpu=cpuNow; sent=sentNow; analyzed=analyzedNow; received=receivedNow
                packetCount=packetNow; byteCount=byteNow; dropped=dropsNow
            }
        }
        prefs.edit().putBoolean("setup",false).putInt("setupStep",3).putString("host","127.0.0.1")
            .putInt("top",15).putInt("right",15).putInt("bottom",15).putInt("left",15)
            .putInt("fps",24).putBoolean("bars",false).putBoolean("weighted",false)
            .putFloat("brightness",1f).putFloat("saturation",1f).putFloat("gamma",1f).commit()
        try {
            DatagramSocket(4048, InetAddress.getByName("127.0.0.1")).use { receiver ->
                receiver.soTimeout=500
                val worker = Thread {
                    val data=ByteArray(1500)
                    val packet=DatagramPacket(data,data.size)
                    while(active.get()) {
                        try {
                            packet.length=data.size; receiver.receive(packet)
                            if(packet.length >= 10 && (data[0].toInt() and 0xfe)==0x40 &&
                                (data[2].toInt() and 255)==0x0b) {
                                packets.incrementAndGet(); bytes.addAndGet(packet.length.toLong())
                                if((data[0].toInt() and 1)==1) frames.incrementAndGet()
                            }
                        } catch (_: java.net.SocketTimeoutException) {
                        } catch (_: java.net.SocketException) { break }
                    }
                }.apply { start() }
                try {
                    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                        status("label,elapsed_ms,cpu_pct_one_core,pss_kib,capture_fps,send_fps,loopback_push_fps,datagrams,ddp_bytes,sent_frames,push_packets,processing_latest_ms,queue_age_latest_ms,udp_send_latest_ms,app_drops,active")
                        Thread.sleep(3000)
                        sample("idle",10,2)
                        click("Allow Screen Capture")
                        click("Share screen","Start now")
                        repeat(40) { if(!LiveStatus.active) Thread.sleep(250) }
                        assertTrue("Native MediaProjection consent did not start capture",LiveStatus.active)
                        // Identical, deterministic changing color workload for both commits.
                        scenario.onActivity { activity ->
                            val start = SystemClock.elapsedRealtime()
                            val pattern=object: View(activity) {
                                override fun onDraw(canvas: Canvas) {
                                    val phase=((SystemClock.elapsedRealtime()-start)/17L % 360).toInt()
                                    canvas.drawColor(Color.HSVToColor(floatArrayOf(phase.toFloat(),.8f,.8f)))
                                    postInvalidateOnAnimation()
                                }
                            }
                            (activity.findViewById<FrameLayout>(android.R.id.content)).addView(pattern,
                                FrameLayout.LayoutParams(-1,-1))
                        }
                        for(fps in listOf(24,30,60)) for(leds in listOf(60,150,300,600)) {
                            val n=leds/4
                            prefs.edit().putInt("fps",fps).putInt("top",n).putInt("bottom",n)
                                .putInt("right",n).putInt("left",leds-3*n).commit()
                            Thread.sleep(3000)
                            val before=frames.get()
                            sample("${fps}fps_${leds}led",12,2)
                            assertTrue("No DDP push packets in matrix workload",frames.get()>before)
                        }
                        if(stressSeconds>0) {
                            val before=frames.get()
                            sample("stress_60fps_600led",stressSeconds, minOf(10,stressSeconds))
                            assertTrue("No DDP push packets during stress test",frames.get()>before)
                        }
                        // Supplemental non-neutral gamma workload, after the comparable default matrix/stress.
                        prefs.edit().putFloat("gamma",1.6f).commit()
                        Thread.sleep(3000)
                        val gammaBefore=frames.get()
                        sample("gamma_1_6_60fps_600led",12,2)
                        assertTrue("No DDP push packets with gamma enabled",frames.get()>gammaBefore)
                        prefs.edit().putFloat("gamma",1f).commit()
                        if(mqttFixture) {
                            Thread.sleep(3000)
                            sample("mqtt_off_60fps_600led",60,5)
                            mqttStore.save(MqttSettingsStore.Config("10.0.2.2",18884,false,"fixture","fixture-only-password"),true)
                            HomeAssistantManager.refresh(context,replace=true)
                            repeat(80) { if(HomeAssistantManager.status.value!="Connected") Thread.sleep(250) }
                            assertEquals("Connected",HomeAssistantManager.status.value)
                            Thread.sleep(3000)
                            val before=frames.get()
                            sample("mqtt_on_60fps_600led",60,5)
                            assertEquals("Connected",HomeAssistantManager.status.value)
                            assertTrue("No DDP frames during MQTT workload",frames.get()>before)
                            mqttStore.disable(); HomeAssistantManager.refresh(context,replace=true)
                        }
                    }
                } finally { active.set(false); worker.join(1500) }
            }
        } finally {
            mqttStore.forget()
            HomeAssistantManager.refresh(context,replace=true)
            context.stopService(Intent(context,ProjectionService::class.java))
            val edit=prefs.edit().clear()
            previous.forEach { (k,v) -> when(v) {
                is String -> edit.putString(k,v); is Int -> edit.putInt(k,v)
                is Boolean -> edit.putBoolean(k,v); is Float -> edit.putFloat(k,v)
                is Long -> edit.putLong(k,v); is Set<*> -> edit.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            edit.commit()
        }
    }
}
