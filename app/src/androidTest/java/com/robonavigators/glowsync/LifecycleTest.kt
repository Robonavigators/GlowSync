package com.robonavigators.glowsync

import android.content.Context
import android.content.Intent
import com.robonavigators.glowsync.capture.LiveStatus
import com.robonavigators.glowsync.capture.ProjectionService
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.view.accessibility.AccessibilityNodeInfo
import android.view.KeyEvent
import com.robonavigators.glowsync.data.ControllerStore
import com.robonavigators.glowsync.network.WledDevice
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifecycleTest {
    @Test fun remoteSelectAdvancesWelcome() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE); val previous=prefs.all.toMap()
        prefs.edit().putBoolean("setup",false).putInt("setupStep",0).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
                fun hasWelcome(node:AccessibilityNodeInfo?):Boolean {
                    if(node==null) return false
                    if(node.text?.toString()=="Start setup") return true
                    for(i in 0 until node.childCount) if(hasWelcome(node.getChild(i))) return true
                    return false
                }
                var ready=false
                repeat(40) { if(!ready) { Thread.sleep(250); ready=hasWelcome(automation.rootInActiveWindow) } }
                assertTrue("Welcome button did not appear",ready)
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                var advanced=false
                repeat(30) { if(!advanced) { Thread.sleep(100); advanced=prefs.getInt("setupStep",0)==1 } }
                assertTrue("D-pad select did not advance setup",advanced)
            }
        } finally {
            val edit=prefs.edit().clear(); previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }; edit.commit()
        }
    }
    @Test fun activitySurvivesBackgroundAndRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.recreate()
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }
    @Test fun userCanDenyRealCapturePrompt() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        val previous=prefs.all.toMap()
        prefs.edit().putBoolean("setup",false).putInt("setupStep",3).putString("host","127.0.0.1").commit()
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node:AccessibilityNodeInfo?, text:String): AccessibilityNodeInfo? {
            if(node==null) return null
            if(node.text?.toString()==text) return node
            for(i in 0 until node.childCount) { val result=find(node.getChild(i),text); if(result!=null) return result }
            return null
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                var node:AccessibilityNodeInfo?=null
                repeat(40) { if(node==null) { Thread.sleep(250); node=find(automation.rootInActiveWindow,"Allow Screen Capture") } }
                assertNotNull("Capture button missing",node)
                var target=node
                while(target!=null && !target!!.isClickable) target=target!!.parent
                assertTrue("Could not open the capture request",target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
                var systemVisible=false
                repeat(40) { if(!systemVisible) { Thread.sleep(250); val pkg=automation.rootInActiveWindow?.packageName?.toString(); systemVisible=pkg!=null && pkg!=context.packageName } }
                assertTrue("Android capture consent prompt did not appear",systemVisible)
                automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                var denied=false
                repeat(40) { if(!denied) { Thread.sleep(250); denied=LiveStatus.text=="Screen capture denied" } }
                assertTrue("Denial was not handled",denied)
                assertFalse(LiveStatus.active)
            }
        } finally {
            val edit=prefs.edit().clear()
            previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }
            edit.commit()
        }
    }
    @Test fun acceptedProjectionSendsDdpToLoopbackAndStops() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE); val previous=prefs.all.toMap()
        prefs.edit().putBoolean("setup",false).putInt("setupStep",3).putString("host","127.0.0.1").commit()
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node:AccessibilityNodeInfo?, text:String): AccessibilityNodeInfo? {
            if(node==null) return null
            if(node.text?.toString()==text) return node
            for(i in 0 until node.childCount) { val result=find(node.getChild(i),text); if(result!=null) return result }
            return null
        }
        fun click(vararg labels:String) {
            var node:AccessibilityNodeInfo?=null
            repeat(40) { if(node==null) { Thread.sleep(250); node=labels.firstNotNullOfOrNull { find(automation.rootInActiveWindow,it) } } }
            assertNotNull("Missing button ${labels.joinToString(" or ")}",node)
            var target=node
            while(target!=null && !target!!.isClickable) target=target!!.parent
            assertTrue("Cannot click ${labels.joinToString(" or ")}",target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
        }
        try {
            java.net.DatagramSocket(4048,java.net.InetAddress.getByName("127.0.0.1")).use { receiver ->
                receiver.soTimeout=10000
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    click("Allow Screen Capture"); click("Share screen", "Start now")
                    val packet=java.net.DatagramPacket(ByteArray(1500),1500); receiver.receive(packet)
                    assertTrue(LiveStatus.active)
                    assertTrue(packet.length>10)
                    assertEquals(0x40,packet.data[0].toInt() and 0xfe)
                    assertEquals(0x0b,packet.data[2].toInt() and 255)
                    prefs.edit().putFloat("brightness",.8f).putFloat("depth",.15f).putInt("fps",15).apply()
                    Thread.sleep(500)
                    assertTrue("Capture stopped while applying calibration",LiveStatus.active)
                    scenario.onActivity { it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                    Thread.sleep(1000)
                    assertTrue("Projection stopped after orientation request",LiveStatus.active)
                    scenario.recreate()
                    assertTrue("Projection should survive activity recreation",LiveStatus.active)
                    scenario.moveToState(Lifecycle.State.CREATED)
                    assertTrue("Projection should survive activity backgrounding",LiveStatus.active)
                    val stop=android.app.PendingIntent.getService(context,1,Intent(context,ProjectionService::class.java).setAction("stop"),android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                    stop.send()
                    var stopped=false; repeat(40) { if(!stopped) { Thread.sleep(100); stopped=!LiveStatus.active } }
                    assertTrue("Service did not stop",stopped)
                }
            }
        } finally {
            if (automation.rootInActiveWindow?.packageName?.toString() == "com.android.systemui") automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            context.stopService(Intent(context,ProjectionService::class.java))
            val edit=prefs.edit().clear()
            previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }; edit.commit()
        }
    }
    @Test fun dashboardSectionsAndBackNavigation() {
        val context=ApplicationProvider.getApplicationContext<Context>(); val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE); val previous=prefs.all.toMap()
        prefs.edit().putBoolean("setup",true).putString("host","127.0.0.1")
            .putInt("top",30).putInt("right",18).putInt("bottom",30).putInt("left",18).commit()
        ControllerStore(prefs).save(WledDevice("Test strip", "127.0.0.1", 60, "16.1.0"))
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun findLabel(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
            if (node == null || node.text?.toString() == label) return node
            for (i in 0 until node.childCount) {
                findLabel(node.getChild(i), label)?.let { return it }
            }
            return null
        }
        fun awaitLabel(label: String): AccessibilityNodeInfo {
            repeat(40) {
                findLabel(ui.rootInActiveWindow, label)?.let { return it }
                Thread.sleep(150)
            }
            throw AssertionError("Expected $label in ${ui.rootInActiveWindow?.packageName}")
        }

        fun recordBackState(stage: String, scenario: ActivityScenario<MainActivity>) {
            val root = ui.rootInActiveWindow
            val knownLabels = setOf("Home", "● Home", "Calibration", "● Calibration", "Devices", "Settings", "Start sync", "Map your LED strip")
            fun focusedLabel(node: AccessibilityNodeInfo?): String? {
                if (node == null) return null
                val label = node.text?.toString()?.takeIf { it in knownLabels }
                if (label != null) return label
                for (i in 0 until node.childCount) {
                    focusedLabel(node.getChild(i))?.let { return it }
                }
                return null
            }
            var hasWindowFocus = false
            scenario.onActivity { hasWindowFocus = it.hasWindowFocus() }
            val focused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            // Keep output to known UI markers, never a raw tree or a screen frame.
            android.util.Log.i("GlowSyncTvBack", "$stage activity=${scenario.state} windowFocus=$hasWindowFocus " +
                "appWindow=${root?.packageName?.toString() == context.packageName} " +
                "homeTab=${findLabel(root, "● Home") != null} homeContent=${findLabel(root, "Ready to sync") != null} " +
                "calibrationTab=${findLabel(root, "● Calibration") != null} " +
                "calibrationContent=${findLabel(root, "Map your LED strip") != null} " +
                "inputFocus=${focusedLabel(focused) ?: if (focused == null) "none" else "other"}")
        }

        // This test checks page transitions in the lifecycle suite. The ADB
        // smoke script independently checks D-pad focus and repeated Back.
        try { ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitLabel("● Home")
            awaitLabel("Ready to sync")
            var button: AccessibilityNodeInfo? = awaitLabel("Calibration")
            while (button != null && !button.isClickable) button = button.parent
            assertTrue("Could not open Calibration", button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
            awaitLabel("● Calibration")
            awaitLabel("Map your LED strip")
            awaitLabel("Layout: 96 LEDs. WLED last reported 60. Check the side counts or WLED output size.")
            recordBackState("before", scenario)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                ui.executeShellCommand("input keyevent KEYCODE_BACK")
            ).use { it.readBytes() }
            recordBackState("injected", scenario)
            try {
                awaitLabel("● Home")
                awaitLabel("Ready to sync")
            } catch (failure: AssertionError) {
                recordBackState("failed", scenario)
                throw failure
            }
            recordBackState("passed", scenario)
        } } finally { val edit=prefs.edit().clear(); previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }; edit.commit() }
    }
    @Test fun responseDiagnosticSendsReferencePattern() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("glowsync", Context.MODE_PRIVATE)
        val previous = prefs.all.toMap()
        check(prefs.edit().putBoolean("setup", true).putString("host", "127.0.0.1")
            .putInt("top", 3).putInt("right", 0).putInt("bottom", 0).putInt("left", 0).commit())
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation

        fun find(node: AccessibilityNodeInfo?, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser && matches(node)) return node
            for (index in 0 until node.childCount) {
                find(node.getChild(index), matches)?.let { return it }
            }
            return null
        }

        fun label(text: String) = find(ui.rootInActiveWindow) { it.text?.toString() == text }

        fun awaitLabel(text: String): AccessibilityNodeInfo {
            repeat(40) {
                label(text)?.let { return it }
                Thread.sleep(250)
            }
            throw AssertionError("Expected visible label: $text")
        }

        fun click(node: AccessibilityNodeInfo, name: String) {
            var target: AccessibilityNodeInfo? = node
            while (target?.isClickable == false) target = target.parent
            assertTrue("Could not activate $name",
                target?.isEnabled == true && target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }

        fun revealResponseTest(): AccessibilityNodeInfo {
            var scrollAccepted = 0
            repeat(24) {
                label("Open response test")?.let { return it }
                val scroll = find(ui.rootInActiveWindow) { node ->
                    node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }
                }
                if (scroll?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true) {
                    scrollAccepted++
                }
                Thread.sleep(450)
            }
            throw AssertionError("Response diagnostic not visible after $scrollAccepted accepted forward scrolls")
        }

        try {
            java.net.DatagramSocket(4048, java.net.InetAddress.getByName("127.0.0.1")).use { receiver ->
                receiver.soTimeout = 10000
                ActivityScenario.launch(MainActivity::class.java).use {
                    click(awaitLabel("Settings"), "Settings")
                    awaitLabel("● Settings")
                    click(revealResponseTest(), "Open response test")
                    awaitLabel("Close diagnostic")
                    var sent = false
                    for (attempt in 1..40) {
                        val trigger = label("Switch to white")
                        var button = trigger
                        while (button?.isClickable == false) button = button.parent
                        if (trigger != null && button?.isEnabled == true) {
                            click(trigger, "Switch to white")
                            sent = true
                            break
                        }
                        Thread.sleep(250)
                    }
                    assertTrue("White response test never became ready", sent)
                    val packet = java.net.DatagramPacket(ByteArray(1500), 1500)
                    receiver.receive(packet)
                    assertEquals(19, packet.length)
                    assertEquals(180, packet.data[10].toInt() and 255)
                }
            }
        } finally {
            val edit = prefs.edit().clear()
            previous.forEach { (key, value) ->
                when (value) {
                    is String -> edit.putString(key, value)
                    is Int -> edit.putInt(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                    is Float -> edit.putFloat(key, value)
                    is Long -> edit.putLong(key, value)
                    is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            edit.commit()
        }
    }
    @Test fun missingConsentDoesNotStartCapture() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.startService(Intent(it,ProjectionService::class.java)) }
            Thread.sleep(500)
            assertFalse(LiveStatus.active)
        }
        context.stopService(Intent(context,ProjectionService::class.java))
    }
    @Test fun controllerProfilesSurviveStoreRecreation() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("controller-test",Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            val first=ControllerStore(prefs)
            first.save(WledDevice("Desk","192.168.1.2",30,"0.14"))
            first.save(WledDevice("TV","192.168.1.3",96,"0.15"))
            val restored=ControllerStore(prefs)
            assertEquals(2,restored.all().size)
            restored.remove("192.168.1.2")
            assertEquals("TV",ControllerStore(prefs).all().single().name)
        } finally { prefs.edit().clear().commit() }
    }
}
