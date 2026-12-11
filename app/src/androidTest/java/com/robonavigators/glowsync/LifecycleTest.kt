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
        prefs.edit().putBoolean("setup",true).putString("host","127.0.0.1").commit()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ui = instrumentation.uiAutomation
        fun matches(node: AccessibilityNodeInfo?, label: String, requireFocus: Boolean, focusedParent: Boolean = false): Boolean {
            if (node == null) return false
            val focused = focusedParent || node.isFocused
            if ((!requireFocus || focused) && node.text?.toString() == label) return true
            for (i in 0 until node.childCount) {
                if (matches(node.getChild(i), label, requireFocus, focused)) return true
            }
            return false
        }
        fun awaitLabel(label: String, requireFocus: Boolean = false) {
            repeat(40) {
                if (matches(ui.rootInActiveWindow, label, requireFocus)) return
                Thread.sleep(150)
            }
            fail("Expected ${if (requireFocus) "focused " else ""}label: $label")
        }
        fun press(key: Int) = instrumentation.sendKeyDownUpSync(key)

        try { ActivityScenario.launch(MainActivity::class.java).use {
            awaitLabel("● Home", requireFocus = true)
            repeat(3) {
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                awaitLabel("Calibration", requireFocus = true)
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                awaitLabel("● Calibration", requireFocus = true)
                awaitLabel("Map your LED strip")
                press(KeyEvent.KEYCODE_BACK)
                awaitLabel("● Home", requireFocus = true)
            }
        } } finally { val edit=prefs.edit().clear(); previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }; edit.commit() }
    }
    @Test fun responseDiagnosticSendsReferencePattern() {
        val context=ApplicationProvider.getApplicationContext<Context>(); val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE); val previous=prefs.all.toMap()
        prefs.edit().putBoolean("setup",true).putString("host","127.0.0.1").putInt("top",3).putInt("right",0).putInt("bottom",0).putInt("left",0).commit()
        val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node:AccessibilityNodeInfo?, label:String):AccessibilityNodeInfo? { if(node==null) return null; for(i in 0 until node.childCount) { val result=find(node.getChild(i),label); if(result!=null) return result }; return if(node.text?.toString()?.contains(label)==true) node else null }
        fun scrollable(node:AccessibilityNodeInfo?):AccessibilityNodeInfo? { if(node==null) return null; if(node.isScrollable) return node; for(i in 0 until node.childCount) { val result=scrollable(node.getChild(i)); if(result!=null) return result }; return null }
        fun click(node:AccessibilityNodeInfo?) { var target=node; while(target!=null && !target!!.isClickable) target=target!!.parent; assertTrue("Could not click",target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true) }
        try { java.net.DatagramSocket(4048,java.net.InetAddress.getByName("127.0.0.1")).use { receiver -> receiver.soTimeout=10000
            ActivityScenario.launch(MainActivity::class.java).use {
                var settings:AccessibilityNodeInfo?=null; repeat(40) { if(settings==null) { Thread.sleep(250); settings=find(ui.rootInActiveWindow,"Settings") } }; assertNotNull(settings); click(settings)
                var open:AccessibilityNodeInfo?=null; repeat(30) { i -> if(open==null) { Thread.sleep(350); open=find(ui.rootInActiveWindow,"Open response test"); if(open==null) scrollable(ui.rootInActiveWindow)?.performAction(if(i < 15) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) } }; assertNotNull("Response diagnostic missing",open); click(open)
                var trigger:AccessibilityNodeInfo?=null; repeat(40) { if(trigger==null || trigger?.isEnabled!=true) { Thread.sleep(250); trigger=find(ui.rootInActiveWindow,"Switch to white") } }; assertNotNull(trigger); click(trigger)
                val packet=java.net.DatagramPacket(ByteArray(1500),1500); receiver.receive(packet); assertEquals(19,packet.length); assertEquals(180,packet.data[10].toInt() and 255)
            }
        } } finally { val edit=prefs.edit().clear(); previous.forEach { (key,value) -> when(value) { is String -> edit.putString(key,value); is Int -> edit.putInt(key,value); is Boolean -> edit.putBoolean(key,value); is Float -> edit.putFloat(key,value); is Long -> edit.putLong(key,value); is Set<*> -> edit.putStringSet(key,value.filterIsInstance<String>().toSet()) } }; edit.commit() }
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
