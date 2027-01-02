package com.robonavigators.glowsync

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robonavigators.glowsync.data.ControllerStore
import com.robonavigators.glowsync.network.WledDevice
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupInteractionTest {
    private val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun find(node: AccessibilityNodeInfo?, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && predicate(node)) return node
        for (i in 0 until node.childCount) find(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun key(code: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            ui.executeShellCommand("input keyevent $code")
        ).use { it.readBytes() }
    }
    private fun awaitLabel(label: String, scroll: Boolean = false): AccessibilityNodeInfo {
        repeat(28) { attempt ->
            val root=ui.rootInActiveWindow
            find(root) { it.text?.toString() == label || it.contentDescription?.toString() == label }?.let { return it }
            if(scroll) {
                // Compose scroll semantics on TV do not always bring a clipped child into
                // view. Move the real remote focus after allowing the first layout to settle.
                if(attempt > 1) key("KEYCODE_DPAD_DOWN")
                Thread.sleep(400)
            } else Thread.sleep(250)
        }
        // Record only the presence of known, synthetic fixture labels, never a raw UI tree.
        val root=ui.rootInActiveWindow
        val markers=listOf("● Devices","Saved controllers (last verified information)","Test strip · 127.0.0.1","Remove","Open network settings")
        throw AssertionError("Missing visible label: $label; visible markers="+markers.filter { marker ->
            find(root) { it.text?.toString() == marker } != null
        })
    }
    private fun awaitFocus(label: String) {
        repeat(24) {
            val focused=find(ui.rootInActiveWindow) { it.isFocused }
            if(find(focused) { it.text?.toString()==label || it.contentDescription?.toString()==label }!=null) return
            Thread.sleep(250)
        }
        throw AssertionError("Remote focus did not reach $label")
    }

    private fun click(label: String, scroll: Boolean=false) {
        var node: AccessibilityNodeInfo? = awaitLabel(label,scroll)
        while(node!=null && !node.isClickable) node=node.parent
        assertTrue("Unable to click $label", node?.isEnabled==true && node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private fun withPrefs(block: (Context, android.content.SharedPreferences) -> Unit) {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        val before=prefs.all.toMap()
        try {
            prefs.edit().clear().commit()
            block(context,prefs)
        } finally {
            val edit=prefs.edit().clear()
            before.forEach { (k,v) -> when(v) {
                is String -> edit.putString(k,v); is Int -> edit.putInt(k,v)
                is Boolean -> edit.putBoolean(k,v); is Float -> edit.putFloat(k,v)
                is Long -> edit.putLong(k,v); is Set<*> -> edit.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            edit.commit()
        }
    }

    @Test fun selectedControllerPersistsAndRemovalClearsIt() = withPrefs { _,prefs ->
        prefs.edit().putBoolean("setup",true).commit()
        ControllerStore(prefs).save(WledDevice("Test strip","127.0.0.1",60,"16.1.0"))
        assertEquals("Test strip",ControllerStore(prefs).all().single().name)
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitLabel("Connect your controller")
            click("Devices")
            awaitLabel("● Devices")
            click("Test strip · 127.0.0.1",scroll=true)
            assertEquals("127.0.0.1",prefs.getString("host",""))
        }
        // Close and launch a fresh activity rather than relying on a transient window
        // focus during recreation. The selection must come from persistent storage.
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitLabel("Ready to sync")
            click("Devices")
            awaitLabel("● Devices")
            click("Remove",scroll=true)
            assertNull(prefs.getString("host",null))
            assertTrue(ControllerStore(prefs).all().isEmpty())
        }
    }

    @Test fun devicesPageRemoteFocusAndAddressDialog() = withPrefs { _,prefs ->
        prefs.edit().putBoolean("setup",true).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitFocus("● Home")
            key("KEYCODE_DPAD_RIGHT")
            key("KEYCODE_DPAD_CENTER")
            awaitFocus("● Devices")
            key("KEYCODE_DPAD_DOWN")
            awaitFocus("Discover WLED")
            key("KEYCODE_DPAD_DOWN")
            awaitFocus("Enter controller address")
            key("KEYCODE_DPAD_CENTER")
            awaitLabel("Controller address")
            key("KEYCODE_BACK")
            // Back may dismiss the TV keyboard before the dialog.
            Thread.sleep(400)
            val stillOpen=find(ui.rootInActiveWindow) { it.text?.toString()=="Controller address" }
            if(stillOpen!=null) key("KEYCODE_BACK")
            awaitFocus("Enter controller address")
            key("KEYCODE_DPAD_UP")
            awaitFocus("Discover WLED")
            key("KEYCODE_BACK")
            awaitFocus("● Home")
        }
    }

    @Test fun setupNetworkSettingsReturnsToSameStep() = withPrefs { context,prefs ->
        prefs.edit().putBoolean("setup",false).putInt("setupStep",1).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitLabel("Connect your lights")
            click("Open network settings",scroll=true)
            var opened=false
            repeat(40) {
                val window=ui.rootInActiveWindow?.packageName?.toString()
                if(window!=null && window!=context.packageName && window.contains("settings",ignoreCase=true)) opened=true
                if(!opened) Thread.sleep(250)
            }
            assertTrue("System settings did not open",opened)
            ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            awaitLabel("Connect your lights")
            assertEquals(1,prefs.getInt("setupStep",-1))
        }
    }
}
