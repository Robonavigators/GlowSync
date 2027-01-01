package com.robonavigators.glowsync

import android.content.Context
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish
import com.robonavigators.glowsync.capture.LiveStatus
import com.robonavigators.glowsync.mqtt.DiscoveryContract
import com.robonavigators.glowsync.mqtt.HomeAssistantManager
import com.robonavigators.glowsync.mqtt.MqttSettingsStore
import java.io.File
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAssistantTest {
    private fun fixtureOnly() {
        assumeTrue("Disposable emulator broker fixture required",InstrumentationRegistry.getArguments().getString("mqttFixture")=="true")
        val hardware=android.os.Build.HARDWARE
        assertTrue(hardware.contains("ranchu") || hardware.contains("goldfish") || android.os.Build.FINGERPRINT.contains("generic"))
    }

    @Test fun realMqttControlsConsentAndSecureStorage() {
        fixtureOnly()
        val context=ApplicationProvider.getApplicationContext<Context>()
        val store=MqttSettingsStore(context)
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        val previous=prefs.all.toMap()
        store.forget()
        // The performance fixture may have already used this installation's broker topics.
        // Its retained offline/state messages are correct MQTT behavior, not activity by
        // a disabled client. Give this disposable fixture an independent installation ID.
        val mqttPrefs = context.getSharedPreferences("glowsync_mqtt", Context.MODE_PRIVATE)
        val originalInstallation = mqttPrefs.getString("installation", null)
        assertTrue(mqttPrefs.edit().putString("installation", UUID.randomUUID().toString().replace("-", "")).commit())
        val config=MqttSettingsStore.Config("10.0.2.2",18884,false,"fixture","fixture-only-password")
        store.save(config,false)
        assertFalse(store.enabled())
        assertEquals("fixture-only-password",store.load()?.password)
        val raw=context.getSharedPreferences("glowsync_mqtt",Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse(raw.contains("fixture-only-password"))
        assertFalse(raw.contains("10.0.2.2"))
        assertTrue("Authorized local broker connection failed",HomeAssistantManager.testConnection(config))
        assertFalse(HomeAssistantManager.testConnection(MqttSettingsStore.Config("10.0.2.2",18884,false,"fixture","wrong")))
        assertFalse("Untrusted TLS unexpectedly accepted",HomeAssistantManager.testConnection(MqttSettingsStore.Config("10.0.2.2",18885,true,"","")))
        val topics=DiscoveryContract(store.installationId())
        val brightness=topics.entities().first { it.id()=="brightness" }
        val sync=topics.entities().first { it.id()=="sync" }
        val ha=Mqtt3Client.builder().identifier("fixture_"+UUID.randomUUID().toString().take(12))
            .serverHost("10.0.2.2").serverPort(18884).buildAsync()
        fun listen(topic:String):LinkedBlockingQueue<Mqtt3Publish> {
            val queue=LinkedBlockingQueue<Mqtt3Publish>()
            ha.subscribeWith().topicFilter(topic).qos(MqttQos.AT_LEAST_ONCE).callback { queue.offer(it) }.send().get(8,TimeUnit.SECONDS)
            return queue
        }
        fun send(topic:String,value:String) {
            ha.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).retain(false).payload(value.toByteArray()).send().get(8,TimeUnit.SECONDS)
        }
        fun receive(queue:LinkedBlockingQueue<Mqtt3Publish>):String =
            queue.poll(12,TimeUnit.SECONDS)?.payloadAsBytes?.toString(Charsets.UTF_8) ?: error("Expected broker message")
        try {
            ha.connectWith().cleanSession(true).simpleAuth().username("fixture").password("fixture-only-password".toByteArray()).applySimpleAuth().send().get(8,TimeUnit.SECONDS)
            val availability=listen(topics.availability())
            val state=listen(topics.state(brightness))
            val syncState=listen(topics.state(sync))
            val discovery=listen(topics.discovery(brightness))
            prefs.edit().putFloat("brightness",1f).putFloat("saturation",1f).putFloat("gamma",1f)
                .putFloat("whiteRed",1f).putFloat("whiteGreen",1f).putFloat("whiteBlue",1f)
                .putInt("smoothing",80).putString("fallback","PASS_THROUGH").commit()
            HomeAssistantManager.activityVisible(context,true)
            assertNull("Disabled integration must not publish",availability.poll(500,TimeUnit.MILLISECONDS))
            store.save(config,true)
            HomeAssistantManager.refresh(context,replace=true)
            assertEquals("online",receive(availability))
            assertEquals("100",receive(state)); assertEquals("OFF",receive(syncState))
            val configJson=org.json.JSONObject(receive(discovery))
            assertEquals(topics.command(brightness),configJson.getString("command_topic"))
            assertEquals(topics.state(brightness),configJson.getString("state_topic"))
            assertFalse(configJson.getBoolean("optimistic"))
            send(topics.command(brightness),"72")
            assertEquals("72",receive(state))
            assertEquals(.72f,prefs.getFloat("brightness",1f),.011f)
            prefs.edit().putFloat("brightness",.91f).commit()
            assertEquals("91",receive(state))
            fun verifyControl(id:String,initial:String,desired:String) {
                val entity=topics.entities().first { it.id()==id }
                val values=listen(topics.state(entity))
                assertEquals(initial,receive(values))
                send(topics.command(entity),desired)
                assertEquals(desired,receive(values))
            }
            verifyControl("saturation","100","80")
            verifyControl("gamma","1.0","1.6")
            verifyControl("red_balance","100","120")
            verifyControl("green_balance","100","90")
            verifyControl("blue_balance","100","110")
            verifyControl("smoothing","80","250")
            verifyControl("dark_mode","Follow screen","Hold 2 seconds")
            assertEquals(1.6f,prefs.getFloat("gamma",1f),.01f)
            assertEquals(250,prefs.getInt("smoothing",0))
            assertEquals("HOLD_THEN_DARK",prefs.getString("fallback",""))
            for ((id,value) in listOf("capture" to "OFF","streaming" to "OFF","capture_fps" to "0.0",
                "verified_controllers" to "0","controller_http_ms" to "unknown")) {
                val entity=topics.entities().first { it.id()==id }
                assertEquals(value,receive(listen(topics.state(entity))))
            }
            send(topics.command(sync),"ON")
            repeat(40) { if(!HomeAssistantManager.captureRequest.value) Thread.sleep(100) }
            assertTrue(HomeAssistantManager.captureRequest.value)
            assertFalse("Remote ON bypassed MediaProjection consent",LiveStatus.active)
            assertNull("Unapproved capture cannot publish ON",syncState.poll(600,TimeUnit.MILLISECONDS))
            send(topics.command(sync),"OFF")
            repeat(40) { if(HomeAssistantManager.captureRequest.value) Thread.sleep(100) }
            assertFalse(HomeAssistantManager.captureRequest.value)
            store.disable(); HomeAssistantManager.refresh(context,replace=true)
            assertEquals("offline",receive(availability))
            // A late subscriber must see the retained offline state, with no further activity.
            val late = listen(topics.availability())
            val offline = late.poll(12, TimeUnit.SECONDS) ?: error("Expected retained offline state")
            assertTrue(offline.isRetain)
            assertEquals("offline", offline.payloadAsBytes.toString(Charsets.UTF_8))
            assertNull("Disabled integration must not publish again", late.poll(500, TimeUnit.MILLISECONDS))
        } finally {
            store.forget()
            HomeAssistantManager.activityVisible(context,false)
            HomeAssistantManager.refresh(context,replace=true)
            if(ha.state.isConnected) ha.disconnect().get(5,TimeUnit.SECONDS)
            val identityEdit = mqttPrefs.edit()
            if (originalInstallation == null) identityEdit.remove("installation") else identityEdit.putString("installation", originalInstallation)
            assertTrue(identityEdit.commit())
            val edit=prefs.edit().clear()
            previous.forEach { (k,v) -> when(v) {
                is String -> edit.putString(k,v); is Int -> edit.putInt(k,v); is Float -> edit.putFloat(k,v)
                is Boolean -> edit.putBoolean(k,v); is Long -> edit.putLong(k,v); is Set<*> -> edit.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            edit.commit()
        }
    }

    @Test fun homeAssistantSettingsOpensOnTvWithBrokerDisabled() {
        fixtureOnly()
        val context=ApplicationProvider.getApplicationContext<Context>()
        MqttSettingsStore(context).forget()
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        val old=prefs.all.toMap()
        val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node:AccessibilityNodeInfo?,label:String):AccessibilityNodeInfo? {
            if(node==null) return null
            if(node.isVisibleToUser && node.text?.toString()==label) return node
            for(i in 0 until node.childCount) find(node.getChild(i),label)?.let { return it }
            return null
        }
        fun locate(label:String,scroll:Boolean=false):AccessibilityNodeInfo {
            repeat(40) {
                find(ui.rootInActiveWindow,label)?.let { return it }
                if(scroll) android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("input keyevent KEYCODE_DPAD_DOWN")).use { it.readBytes() }
                Thread.sleep(250)
            }
            error("Expected visible label: $label")
        }
        fun click(label:String,scroll:Boolean=false) {
            var node:AccessibilityNodeInfo?=locate(label,scroll)
            while(node!=null && !node.isClickable) node=node.parent
            assertTrue(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
        }
        try {
            prefs.edit().putBoolean("setup",true).commit()
            ActivityScenario.launch(MainActivity::class.java).use {
                click("Settings")
                locate("● Settings")
                click("Home Assistant settings",true)
                locate("Broker IP or hostname")
                locate("Password (optional)")
                assertFalse(MqttSettingsStore(context).enabled())
                val bitmap=ui.takeScreenshot() ?: error("No screenshot")
                File(context.filesDir,"home-assistant-tv.png").outputStream().use { stream -> check(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream)) }
                bitmap.recycle()
            }
        } finally {
            val edit=prefs.edit().clear()
            old.forEach { (k,v) -> when(v) {
                is String -> edit.putString(k,v); is Int -> edit.putInt(k,v); is Float -> edit.putFloat(k,v)
                is Boolean -> edit.putBoolean(k,v); is Long -> edit.putLong(k,v); is Set<*> -> edit.putStringSet(k,v.filterIsInstance<String>().toSet())
            } }
            edit.commit()
        }
    }
}
