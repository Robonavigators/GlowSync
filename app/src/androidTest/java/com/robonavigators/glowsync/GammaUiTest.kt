package com.robonavigators.glowsync

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GammaUiTest {
    @Test fun gammaControlPersistsAndShowsActualSetting() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        val previous=prefs.all.toMap()
        val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node: AccessibilityNodeInfo?, predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
            if(node==null) return null
            if(node.isVisibleToUser && predicate(node)) return node
            for(i in 0 until node.childCount) find(node.getChild(i),predicate)?.let { return it }
            return null
        }
        fun gammaSlider():AccessibilityNodeInfo? = find(ui.rootInActiveWindow) { node ->
            val range=node.rangeInfo
            range!=null && range.min==.5f && range.max==2.5f
        }
        fun key(code:String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("input keyevent $code")).use { it.readBytes() }
        }
        prefs.edit().clear().putBoolean("setup",false).putInt("setupStep",4).putFloat("gamma",1f).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                var slider:AccessibilityNodeInfo?=null
                repeat(32) {
                    if(slider==null) {
                        slider=gammaSlider()
                        if(slider==null) {
                            key("KEYCODE_DPAD_DOWN")
                            Thread.sleep(350)
                        }
                    }
                }
                assertNotNull("Gamma slider not reachable using D-pad",slider)
                val args=Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,1.6f) }
                assertTrue("Gamma slider did not accept adjustment",slider!!.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,args))
                repeat(20) { if(kotlin.math.abs(prefs.getFloat("gamma",1f)-1.6f)>.02f) Thread.sleep(100) }
                assertEquals(1.6f,prefs.getFloat("gamma",1f),.02f)
                repeat(12) {
                    if(find(ui.rootInActiveWindow) { it.text?.toString()=="Gamma 1.6" }==null) Thread.sleep(150)
                }
                assertNotNull("Gamma label did not update",find(ui.rootInActiveWindow) { it.text?.toString()=="Gamma 1.6" })
                // Captured on disposable CI emulator only. No active projection or user data.
                assertFalse(com.robonavigators.glowsync.capture.LiveStatus.active)
                val screenshot=ui.takeScreenshot() ?: error("Could not capture gamma controls")
                File(context.filesDir,"gamma-tv.png").outputStream().use { stream ->
                    check(screenshot.compress(Bitmap.CompressFormat.PNG,100,stream))
                }
                screenshot.recycle()
            }
        } finally {
            val edit=prefs.edit().clear()
            previous.forEach { (k,v) -> when(v) {
                is String -> edit.putString(k,v); is Int -> edit.putInt(k,v); is Boolean -> edit.putBoolean(k,v)
                is Float -> edit.putFloat(k,v); is Long -> edit.putLong(k,v); is Set<*> -> edit.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            edit.commit()
        }
    }
}
