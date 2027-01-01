package com.robonavigators.glowsync.mqtt

import android.content.Context
import android.content.Intent
import com.hivemq.client.mqtt.mqtt3.Mqtt3Client
import com.robonavigators.glowsync.capture.LiveStatus
import com.robonavigators.glowsync.capture.ProjectionService
import com.robonavigators.glowsync.processing.ColorAdjust
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import kotlin.math.roundToInt
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The optional client lives only while the UI is visible or permitted capture is active.
 * No new background service, no network calls while disabled, no capture data in MQTT.
 */
object HomeAssistantManager {
    val status=MutableStateFlow("Disabled")
    val captureRequest=MutableStateFlow(false)
    private val worker by lazy { Executors.newSingleThreadScheduledExecutor() }
    @Volatile private var foreground=false
    @Volatile private var capturing=false
    @Volatile private var session:BrokerSession?=null
    private var watch:ScheduledFuture<*>?=null

    fun activityVisible(context:Context,visible:Boolean) {
        foreground=visible; refresh(context)
    }
    fun captureActive(context:Context,active:Boolean) {
        capturing=active; if(active) captureRequest.value=false
        refresh(context)
    }

    fun refresh(context:Context,replace:Boolean=false) {
        val app=context.applicationContext
        val store=MqttSettingsStore(app)
        if(!store.enabled() && session==null && !replace) { status.value="Disabled"; return }
        worker.execute {
            if(replace) closeSession()
            if(!store.enabled()) {
                closeSession(); captureRequest.value=false; status.value="Disabled"; return@execute
            }
            if(!foreground && !capturing) {
                closeSession(); captureRequest.value=false; status.value="Offline while app is inactive"; return@execute
            }
            if(session!=null) return@execute
            try {
                val config=store.load() ?: error("Missing broker configuration")
                val topics=DiscoveryContract(store.installationId())
                val newSession=BrokerSession(topics,{ snapshot(app) },{ command -> apply(app,command) })
                session=newSession
                val password=config.password.toByteArray(Charsets.UTF_8)
                try {
                    newSession.start(config.host,config.port,config.tls,config.username.ifBlank { null },
                        password.takeIf { it.isNotEmpty() })
                } finally { password.fill(0) }
                status.value="Connecting to MQTT broker…"
                watch=worker.scheduleWithFixedDelay({
                    if(session===newSession) status.value=if(newSession.isAvailable) "Connected" else "Connecting or reconnecting…"
                },1,1,TimeUnit.SECONDS)
            } catch(_:Exception) {
                closeSession(); status.value="Could not open MQTT connection. Check broker settings."
            }
        }
    }
    private fun closeSession() {
        watch?.cancel(false); watch=null
        val old=session; session=null
        old?.close()
        old?.awaitClosed(12,TimeUnit.SECONDS)
    }
    fun dismissRequest() { captureRequest.value=false }

    /** Test only when the user presses Test connection; never publish discovery or alter the broker. */
    fun testConnection(config:MqttSettingsStore.Config):Boolean {
        if(!config.valid()) return false
        var client:com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient?=null
        val password=config.password.toByteArray(Charsets.UTF_8)
        try {
            val builder=Mqtt3Client.builder().identifier("glowsync_test_"+UUID.randomUUID().toString().take(12))
                .serverHost(config.host).serverPort(config.port)
            if(config.tls) builder.sslWithDefaultConfig()
            val candidate=builder.buildAsync(); client=candidate
            val connect=candidate.connectWith().cleanSession(true).keepAlive(15)
            if(config.username.isNotBlank()) {
                val auth=connect.simpleAuth().username(config.username)
                if(password.isNotEmpty()) auth.password(password)
                auth.applySimpleAuth()
            }
            connect.send().get(8,TimeUnit.SECONDS)
            return candidate.state.isConnected
        } catch(_:Exception) { return false }
        finally {
            try { client?.disconnect()?.get(3,TimeUnit.SECONDS) } catch(_:Exception) { }
            password.fill(0)
        }
    }

    private fun snapshot(context:Context):Map<String,String> {
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        fun percent(key:String)=((prefs.getFloat(key,1f).takeIf { it.isFinite() } ?: 1f).coerceIn(0f,2f)*100).roundToInt().toString()
        val active=LiveStatus.active
        val fps=if(active) LiveStatus.captureFps else 0.0
        return mapOf(
            "sync" to if(active) "ON" else "OFF",
            "capture" to if(active) "ON" else "OFF",
            "streaming" to if(active && LiveStatus.outputFps>0) "ON" else "OFF",
            "capture_fps" to String.format(Locale.US,"%.1f",fps.takeIf { it.isFinite() } ?: 0.0),
            "brightness" to percent("brightness"),"saturation" to percent("saturation"),
            "red_balance" to percent("whiteRed"),"green_balance" to percent("whiteGreen"),"blue_balance" to percent("whiteBlue"),
            "gamma" to String.format(Locale.US,"%.1f",ColorAdjust.normalizeGamma(prefs.getFloat("gamma",1f))),
            "smoothing" to prefs.getInt("smoothing",80).coerceIn(0,1000).toString(),
            "dark_mode" to when(prefs.getString("fallback","PASS_THROUGH")) { "HOLD_THEN_DARK"->"Hold 2 seconds"; "STATIC"->"Static warm"; else->"Follow screen" },
            "verified_controllers" to if(active && LiveStatus.controllerVerified) "1" else "0",
            "controller_http_ms" to ((if(active) LiveStatus.controllerCheckMs?.let { String.format(Locale.US,"%.1f",it) } else null) ?: "unknown")
        )
    }
    private fun apply(context:Context,command:DiscoveryContract.Command) {
        if(!MqttSettingsStore(context).enabled()) return
        if(command.entity()=="sync") {
            when(command.value()) {
                "STOP" -> { captureRequest.value=false; context.stopService(Intent(context,ProjectionService::class.java)) }
                "REQUEST_CAPTURE_CONSENT" -> if(!LiveStatus.active) captureRequest.value=true
            }
            return
        }
        val prefs=context.getSharedPreferences("glowsync",Context.MODE_PRIVATE)
        if(command.entity()=="dark_mode") {
            val mode=when(command.value()) { "Follow screen"->"PASS_THROUGH"; "Hold 2 seconds"->"HOLD_THEN_DARK"; "Static warm"->"STATIC"; else->return }
            prefs.edit().putString("fallback",mode).apply(); return
        }
        val number=command.value().toFloatOrNull()?.takeIf { it.isFinite() } ?: return
        when(command.entity()) {
            "brightness","saturation","red_balance","green_balance","blue_balance" -> {
                val key=when(command.entity()) {
                    "red_balance"->"whiteRed"; "green_balance"->"whiteGreen"; "blue_balance"->"whiteBlue"; else->command.entity()
                }
                if(number in 0f..200f) prefs.edit().putFloat(key,number/100f).apply()
            }
            "gamma" -> if(number in .5f..2.5f) prefs.edit().putFloat("gamma",number).apply()
            "smoothing" -> if(number in 0f..1000f) prefs.edit().putInt("smoothing",number.toInt()).apply()
        }
    }
}
