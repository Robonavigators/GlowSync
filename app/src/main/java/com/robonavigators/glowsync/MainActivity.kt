package com.robonavigators.glowsync

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.ActivityNotFoundException
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import com.robonavigators.glowsync.mqtt.HomeAssistantManager
import com.robonavigators.glowsync.mqtt.MqttSettingsStore
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.robonavigators.glowsync.diagnostics.DiagnosticPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.robonavigators.glowsync.capture.*
import com.robonavigators.glowsync.processing.bottomCenterOffset
import com.robonavigators.glowsync.network.DdpSender
import com.robonavigators.glowsync.network.WledDiscovery
import com.robonavigators.glowsync.network.verificationHelp
import com.robonavigators.glowsync.network.layoutCountHint
import com.robonavigators.glowsync.network.VerificationRequestGuard
import com.robonavigators.glowsync.network.WledDevice
import com.robonavigators.glowsync.data.ControllerStore
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlin.concurrent.thread

// Pearl glass surfaces: static gradients, no expensive backdrop blur.
private val TvBackground = Color(0xFFF0F1F7)
private val TvInk = Color(0xFF202439)
private val TvSecondary = Color(0xFF4D5367)
private val TvBlue = Color(0xFF4D4691)
private val TvFocus = Color(0xFF282455)
private val TvBorder = Color(0xFFCDD0DF)
private val TvGlass = Color(0xF5FFFFFF)
private val TvPanelShape = RoundedCornerShape(24.dp)
private val TvBackdrop = Brush.linearGradient(listOf(Color(0xFFE3EAF5), Color(0xFFF7F5F6), Color(0xFFE9E5F6)))
private val TvSurface = Brush.verticalGradient(listOf(Color.White, TvGlass, Color(0xEAF3F4FA)))
private fun Modifier.glassPanel() = background(TvSurface,TvPanelShape)
    .border(1.dp,Color.White,TvPanelShape)
    .padding(22.dp)

private val TvColors = lightColorScheme(
    primary = TvBlue, onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE6FB), onPrimaryContainer = TvFocus,
    background = TvBackground, onBackground = TvInk,
    surface = Color.White, onSurface = TvInk, onSurfaceVariant = TvSecondary,
    surfaceVariant = Color(0xFFECECF5), outline = TvSecondary, outlineVariant = TvBorder
)

@Composable
private fun RequestInitialTvFocus(requester: FocusRequester, enabled: Boolean) {
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(requester, enabled, windowInfo) {
        if (!enabled) return@LaunchedEffect
        // The launcher can still own window focus during a cold TV start.
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        withFrameNanos { }
        requester.requestFocus()
    }
}

@Composable
private fun GlowButton(onClick: () -> Unit, enabled: Boolean = true, autoFocus: Boolean = false, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val requester=remember { FocusRequester() }
    RequestInitialTvFocus(requester, autoFocus && enabled)
    Button(onClick=onClick, enabled=enabled,
        shape=RoundedCornerShape(18.dp),
        colors=ButtonDefaults.buttonColors(containerColor=if(focused) TvFocus else TvBlue),
        modifier=modifier.focusRequester(requester).onFocusChanged { focused=it.isFocused }
            .heightIn(min = 48.dp).border(if(focused) 3.dp else 1.dp, if(focused) TvFocus else Color.Transparent, RoundedCornerShape(18.dp)),
        content=content)
}
@Composable
private fun GlowOutlinedButton(onClick: () -> Unit, enabled: Boolean = true, autoFocus: Boolean = false, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val requester=remember { FocusRequester() }
    RequestInitialTvFocus(requester, autoFocus && enabled)
    OutlinedButton(onClick=onClick, enabled=enabled,
        shape=RoundedCornerShape(18.dp),
        colors=ButtonDefaults.outlinedButtonColors(containerColor=if(focused) Color(0xFFE6E2F8) else TvGlass,contentColor=TvFocus),
        border=BorderStroke(1.dp,TvBorder),
        modifier=modifier.focusRequester(requester).onFocusChanged { focused=it.isFocused }.heightIn(min = 48.dp)
            .border(if(focused) 3.dp else 1.dp, if(focused) TvFocus else Color.Transparent, RoundedCornerShape(18.dp)),content=content)
}

// Address editing is a deliberate action, not a text field in the remote's navigation path.
@Composable
private fun WledAddressEditor(address: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var value by remember { mutableStateOf(address) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val inputFocus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("WLED IP address or hostname") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter the address displayed in WLED. Use Back to close the keyboard.")
                OutlinedTextField(
                    value = value, onValueChange = { value = it }, singleLine = true,
                    label = { Text("Controller address") },
                    modifier = Modifier.fillMaxWidth().focusRequester(inputFocus).onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                            keyboard?.hide()
                            focusManager.moveFocus(FocusDirection.Down)
                        } else false
                    }
                )
                RequestInitialTvFocus(inputFocus, true)
            }
        },
        confirmButton = {
            GlowButton(onClick = { keyboard?.hide(); onSave(value.trim()) }, enabled = value.isNotBlank()) { Text("Use address") }
        },
        dismissButton = { GlowOutlinedButton(onClick = { keyboard?.hide(); onClose() }) { Text("Cancel") } }
    )
}

@Composable
private fun ResponseDiagnostic(host:String, count:Int, close:()->Unit) {
    var lit by remember { mutableStateOf(false) }
    var sender by remember { mutableStateOf<DdpSender?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("Preparing UDP destination…") }
    val scope=rememberCoroutineScope()
    val disposed=remember { AtomicBoolean(false) }
    LaunchedEffect(host) {
        try {
            withContext(Dispatchers.IO) {
                val candidate=DdpSender(host)
                var assigned=false
                try {
                    withContext(Dispatchers.Main) {
                        if(!disposed.get()) { sender=candidate; assigned=true; result="Ready. Film the screen and LEDs together, then toggle the pattern." }
                    }
                } finally { if(!assigned) candidate.close() }
            }
        } catch(e:Exception) { if(!disposed.get()) result="Destination unavailable: ${e.javaClass.simpleName}" }
    }
    // The effect is installed before the asynchronous sender is ready; read the latest
    // sender at disposal time so closing the diagnostic cannot leak its UDP socket.
    val currentSender = rememberUpdatedState(sender)
    DisposableEffect(Unit) { onDispose { disposed.set(true); currentSender.value?.close() } }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().background(if(lit) Color.White else Color.Black)) {
            Column(Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Color(0xff101b32).copy(alpha=.95f),RoundedCornerShape(18.dp)).padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Physical response diagnostic",color=Color.White,fontSize=22.sp)
                Text("This direct UDP pattern bypasses capture. Film the screen and LEDs together with a high-speed camera; compare transitions frame by frame. For sync latency, film a test pattern in another app while GlowSync is active.",color=Color.White)
                Text(result,color=Color(0xff74d5ff))
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    GlowButton(enabled=sender!=null && !busy,onClick={
                        val target=!lit; lit=target; busy=true
                        scope.launch {
                            try {
                                val timing=withContext(Dispatchers.IO) { sender!!.send(DiagnosticPattern.frame(count,target)) }
                                result="UDP send call ${"%.2f".format(timing.sendNanos/1_000_000.0)} ms; delivery and physical output are unconfirmed."
                            } catch(e:Exception) { result="Send failed: ${e.javaClass.simpleName}" }
                            finally { busy=false }
                        }
                    }) { Text(if(lit) "Switch to black" else "Switch to white") }
                    GlowOutlinedButton(onClick=close) { Text("Close diagnostic") }
                }
            }
        }
    }
}


@Composable
private fun HomeAssistantDialog(close:()->Unit) {
    val context=LocalContext.current.applicationContext
    val store=remember { MqttSettingsStore(context) }
    val scope=rememberCoroutineScope()
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("1883") }
    var tls by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var enabled by remember { mutableStateOf(store.enabled()) }
    var note by remember { mutableStateOf("") }
    val status by HomeAssistantManager.status.collectAsState()
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { store.load() }?.let {
                host=it.host; port=it.port.toString(); tls=it.tls; username=it.username; password=it.password
                advanced=tls || port!="1883"
            }
        } catch(_:Exception) { note="Saved credentials could not be opened. Enter them again." }
        finally { busy=false }
    }
    val config=MqttSettingsStore.Config(host.trim(),port.toIntOrNull() ?: 0,tls,username,password)
    Dialog(onDismissRequest={ if(!busy) close() },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(modifier=Modifier.widthIn(max=720.dp).fillMaxWidth(.86f).fillMaxHeight(.90f),shape=RoundedCornerShape(24.dp),color=TvBackground) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Home Assistant", fontSize=30.sp,fontWeight=FontWeight.SemiBold,color=TvInk)
                Text("Connect your existing MQTT broker. GlowSync stays local; no HACS or cloud account is needed.",color=TvSecondary)
                Text(status,color=TvFocus,fontWeight=FontWeight.Medium)
                OutlinedTextField(host,{host=it.take(253)},singleLine=true,label={Text("Broker IP or hostname")},enabled=!busy,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(username,{username=it.take(128)},singleLine=true,label={Text("Username (optional)")},enabled=!busy,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(password,{password=it.take(256)},singleLine=true,label={Text("Password (optional)")},
                    visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=Modifier.fillMaxWidth())
                GlowOutlinedButton(enabled=!busy,onClick={advanced=!advanced}) { Text(if(advanced) "Hide advanced options" else "Advanced options") }
                if(advanced) {
                    OutlinedTextField(port,{port=it.filter(Char::isDigit).take(5)},singleLine=true,label={Text("Port")},
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),enabled=!busy,modifier=Modifier.width(200.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=tls,enabled=!busy,onCheckedChange={ value -> tls=value; if(port=="1883" || port=="8883") port=if(value) "8883" else "1883" })
                        Text("Use TLS (certificate and hostname validation)")
                    }
                }
                if(!tls) Text("Unencrypted MQTT may expose credentials on your network. Use a trusted local network or enable TLS.",color=TvSecondary,fontSize=13.sp)
                Text("Remote start requests still require you to approve Android screen capture on this TV.",color=TvSecondary,fontSize=13.sp)
                if(note.isNotBlank()) Text(note,color=TvInk)
                GlowOutlinedButton(enabled=!busy && config.valid(),onClick={
                    busy=true; note="Testing connection…"
                    scope.launch {
                        try { note=if(withContext(Dispatchers.IO){ HomeAssistantManager.testConnection(config) }) "Broker connection succeeded." else "Connection failed. Check the address, credentials and TLS certificate." }
                        finally { busy=false }
                    }
                }) { Text("Test connection") }
                GlowButton(enabled=!busy && config.valid(),onClick={
                    busy=true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.save(config,true) }
                            enabled=true; HomeAssistantManager.refresh(context,replace=true); note="Settings saved. Connecting to your broker."
                        } catch(_:Exception) { note="Could not securely save broker settings." }
                        finally { busy=false }
                    }
                }) { Text("Save and enable") }
                if(enabled) GlowOutlinedButton(enabled=!busy,onClick={
                    busy=true
                    scope.launch {
                        try { withContext(Dispatchers.IO) { store.disable() }; enabled=false; HomeAssistantManager.refresh(context,replace=true); note="Home Assistant disabled." }
                        catch(_:Exception){ note="Could not change saved settings." } finally { busy=false }
                    }
                }) { Text("Disable Home Assistant") }
                GlowOutlinedButton(enabled=!busy,onClick=close) { Text("Close") }
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private var connectedToLan by mutableStateOf(false)
    override fun onStart() { super.onStart(); HomeAssistantManager.activityVisible(this,true) }
    override fun onStop() { HomeAssistantManager.activityVisible(this,false); super.onStop() }
    override fun onResume() {
        super.onResume()
        val manager = getSystemService(ConnectivityManager::class.java)
        val network = manager.getNetworkCapabilities(manager.activeNetwork)
        connectedToLan = network?.let { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) } == true
    }

    private fun openNetworkSettings(): Boolean {
        for (action in listOf(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)) {
            try { startActivity(Intent(action)); return true }
            catch (_: ActivityNotFoundException) { }
            catch (_: SecurityException) { }
        }
        return false
    }

    private fun captureIntent(): Intent {
        val manager=getSystemService(MediaProjectionManager::class.java)
        return if(Build.VERSION.SDK_INT>=34) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else manager.createScreenCaptureIntent()
    }
    private val permission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val host = getSharedPreferences("glowsync",MODE_PRIVATE).getString("host", "").orEmpty()
            try {
                startForegroundService(Intent(this,ProjectionService::class.java).putExtra("result",result.resultCode).putExtra("consent",result.data).putExtra("host",host))
            } catch (e: RuntimeException) { LiveStatus.text="Could not start capture service: ${e.javaClass.simpleName}" }
        } else { LiveStatus.text = "Screen capture denied" }
    }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent {
        var complete by remember { mutableStateOf(getSharedPreferences("glowsync", MODE_PRIVATE).getBoolean("setup", false)) }
        if (complete) Screen { complete = false } else SetupWizard { complete = true }
    } }
    @Composable fun SetupWizard(done: () -> Unit) {
        val prefs = remember { getSharedPreferences("glowsync",MODE_PRIVATE) }
        var step by remember { mutableIntStateOf(prefs.getInt("setupStep",0).coerceIn(0,5)) }
        var host by remember { mutableStateOf(prefs.getString("host", "").orEmpty()) }
        var message by remember { mutableStateOf("") }
        var verified by remember { mutableStateOf(false) }
        val verificationGuard = remember { VerificationRequestGuard() }
        val setupStore=remember { ControllerStore(prefs) }
        var setupFound by remember { mutableStateOf<List<WledDevice>>(emptyList()) }
        var setupEditAddress by rememberSaveable { mutableStateOf(false) }
        val setupAddressFocus = remember { FocusRequester() }
        var setupRestoreAddressFocus by remember { mutableStateOf(false) }
        var setupDiscovery by remember { mutableStateOf<WledDiscovery?>(null) }
        val activeDiscovery by rememberUpdatedState(setupDiscovery)
        DisposableEffect(Unit) { onDispose { verificationGuard.invalidate(); activeDiscovery?.close() } }
        var counts by remember { mutableStateOf(listOf("top","right","bottom","left").map { prefs.getInt(it, if(it=="top" || it=="bottom") 30 else 18).toString() }) }
        var setupBrightness by remember { mutableFloatStateOf(prefs.getFloat("brightness",1f)) }
        var setupSaturation by remember { mutableFloatStateOf(prefs.getFloat("saturation",1f)) }
        var setupGamma by remember { mutableFloatStateOf(com.robonavigators.glowsync.processing.ColorAdjust.normalizeGamma(prefs.getFloat("gamma",1f))) }
        var setupDepth by remember { mutableFloatStateOf(prefs.getFloat("depth",.1f)) }
        var setupSmoothing by remember { mutableIntStateOf(prefs.getInt("smoothing",80)) }
        var setupFps by remember { mutableIntStateOf(prefs.getInt("fps",25)) }
        var setupBars by remember { mutableStateOf(prefs.getBoolean("bars",false)) }
        val setupWhite=remember { mutableStateListOf<Float>().apply { listOf("whiteRed","whiteGreen","whiteBlue").forEach { add(prefs.getFloat(it,1f)) } } }
        var setupOffset by remember { mutableStateOf(prefs.getInt("offset",0).toString()) }
        var setupReverse by remember { mutableStateOf(prefs.getBoolean("reverse",false)) }
        var setupMarker by remember { mutableIntStateOf(0) }
        DisposableEffect(prefs) {
            val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
                when(key) {
                    "brightness" -> setupBrightness=prefs.getFloat("brightness",1f)
                    "saturation" -> setupSaturation=prefs.getFloat("saturation",1f)
                    "gamma" -> setupGamma=com.robonavigators.glowsync.processing.ColorAdjust.normalizeGamma(prefs.getFloat("gamma",1f))
                    "whiteRed" -> setupWhite[0]=prefs.getFloat("whiteRed",1f)
                    "whiteGreen" -> setupWhite[1]=prefs.getFloat("whiteGreen",1f)
                    "whiteBlue" -> setupWhite[2]=prefs.getFloat("whiteBlue",1f)
                    "smoothing" -> setupSmoothing=prefs.getInt("smoothing",80)
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        var previewTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(step) {
            if (step < 3) return@LaunchedEffect
            var previous = LiveStatus.active to LiveStatus.text
            while (true) {
                kotlinx.coroutines.delay(1000)
                val current = LiveStatus.active to LiveStatus.text
                if (current.first || current != previous) previewTick++
                previous = current
            }
        }
        fun go(next: Int) { verificationGuard.invalidate(); setupDiscovery?.close(); setupDiscovery=null; setupEditAddress=false; setupRestoreAddressFocus=false; step=next; prefs.edit().putInt("setupStep",next).apply() }
        BackHandler(enabled=step>0) { go(step-1) }
        MaterialTheme(colorScheme = TvColors) {
            CompositionLocalProvider(LocalContentColor provides TvInk) {
            Column(Modifier.fillMaxSize().background(TvBackdrop).verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 20.dp).glassPanel(),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Text("GlowSync", color = TvInk, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Text("STEP ${step + 1} OF 6", color = TvSecondary, fontSize=13.sp, fontWeight=FontWeight.Medium)
                LinearProgressIndicator(progress={ (step+1)/6f },modifier=Modifier.widthIn(max = 420.dp).fillMaxWidth())
                when(step) {
                    0 -> {
                        Text("Set up your TV lighting", fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
                        Text("Connect a WLED controller and tell GlowSync where the LEDs sit around your TV.", color = TvSecondary)
                        Canvas(Modifier.width(360.dp).height(140.dp)) {
                            val inset=18f; drawRoundRect(Color(0xff0a1223),Offset(inset,inset),Size(size.width-inset*2,size.height-inset*2),androidx.compose.ui.geometry.CornerRadius(10f))
                            for(i in 0..20) { val x=inset+i*(size.width-inset*2)/20; drawCircle(if(i%2==0) Color(0xff4da8ff) else Color(0xff9369f8),4f,Offset(x,inset)); drawCircle(Color(0xff74d5ff),3f,Offset(x,size.height-inset)) }
                        }
                        Text("Light strip layout example", color = TvSecondary, fontSize = 13.sp)
                        GlowButton(onClick={go(1)},autoFocus=true) { Text("Start setup") }
                    }
                    1 -> {
                        Text("Connect your lights", fontSize = 30.sp)
                        Text("Find WLED on your network or enter the controller’s address.", color = TvSecondary)
                        if(!connectedToLan) Text("No Wi-Fi or Ethernet connection detected. Connect your TV to the same network as WLED.",color=TvSecondary)
                        GlowOutlinedButton(autoFocus=true,onClick={ setupDiscovery?.close(); setupFound=emptyList(); message="Scanning local network…"; setupDiscovery=WledDiscovery(this@MainActivity,{ device -> runOnUiThread { if(setupFound.none { it.host==device.host }) setupFound=setupFound+device } }, { error -> runOnUiThread { message=error } }).also { it.start() } }) { Text("Discover WLED") }
                        setupFound.forEach { device -> key(device.host) { GlowOutlinedButton(onClick={ verificationGuard.invalidate(); host=device.host; verified=true; message="Verified ${device.name}: ${device.ledCount} LEDs, firmware ${device.version}"+device.verificationDetails(); prefs.edit().putString("host",host).apply(); setupStore.save(device); setupDiscovery?.close(); setupDiscovery=null }) { Text("${device.name} · ${device.host} · ${device.ledCount} LEDs") } } }
                        Text("IP address or hostname",color=TvSecondary)
                        GlowOutlinedButton(onClick={setupRestoreAddressFocus=false; setupEditAddress=true},modifier=Modifier.focusRequester(setupAddressFocus)) { Text(if(host.isBlank()) "Enter controller address" else "Edit address: $host") }
                        RequestInitialTvFocus(setupAddressFocus,setupRestoreAddressFocus && !setupEditAddress)
                        if(setupEditAddress) WledAddressEditor(host,onSave={ verificationGuard.invalidate(); host=it; verified=false; message=""; setupEditAddress=false; setupRestoreAddressFocus=true },onClose={setupEditAddress=false; setupRestoreAddressFocus=true})
                        GlowButton(enabled=host.isNotBlank(), onClick={ val h=host.trim(); val request=verificationGuard.next(); verified=false; message="Checking connection…"; thread { try { val d=WledDiscovery.verify(h); runOnUiThread { if(verificationGuard.isCurrent(request)) { verified=true; message="Verified ${d.name}: ${d.ledCount} LEDs, firmware ${d.version}"+d.verificationDetails(); prefs.edit().putString("host",h).apply(); setupStore.save(d) } } } catch(e:Exception) { runOnUiThread { if(verificationGuard.isCurrent(request)) { verified=false; message=verificationHelp(e) } } } } }) { Text("Test connection") }
                        Text(message)
                        GlowButton(enabled=verified,onClick={setupDiscovery?.close(); setupDiscovery=null; go(2)}) { Text("Continue") }
                        GlowOutlinedButton(onClick={ if(!openNetworkSettings()) message="Open your TV’s network settings manually." }) { Text("Open network settings") }
                    }
                    2 -> {
                        Text("Map your LED strip", fontSize = 30.sp); Text("Enter LED counts clockwise from the top-left. Use zero for an absent side. Offset and reversal can be adjusted on the dashboard.")
                        val reportedCount = remember(host, step) { setupStore.all().firstOrNull { it.host.equals(host.trim(), ignoreCase = true) }?.ledCount }
                        layoutCountHint(counts, reportedCount)?.let { Text(it, color = TvSecondary) }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Top","Right","Bottom","Left").forEachIndexed { i,label -> OutlinedTextField(value=counts[i],onValueChange={ value -> counts=counts.toMutableList().also { it[i]=value.filter(Char::isDigit).take(4) } },label={Text(label)},singleLine=true,modifier=Modifier.width(110.dp)) } }
                        Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=setupReverse,onCheckedChange={setupReverse=it}); Text("Reverse direction") }
                        OutlinedTextField(value=setupOffset,onValueChange={setupOffset=it.filter(Char::isDigit).take(4)},label={Text("LED offset")},singleLine=true,modifier=Modifier.width(160.dp))
                        val bottomStart=bottomCenterOffset(counts[0].toIntOrNull() ?: 0,counts[1].toIntOrNull() ?: 0,counts[2].toIntOrNull() ?: 0,counts[3].toIntOrNull() ?: 0,setupReverse)
                        GlowOutlinedButton(enabled=bottomStart!=null,onClick={bottomStart?.let { setupOffset=it.toString() }}) { Text("Bottom center") }
                        GlowOutlinedButton(enabled=host.isNotBlank() && !LiveStatus.active,onClick={ val count=counts.sumOf { it.toIntOrNull() ?: 0 }.coerceIn(1,2000); val selected=setupMarker%count; thread { try { DdpSender(host.trim()).use { sender -> val frame=ByteArray(count*3); frame[selected*3]=100; sender.send(frame) }; runOnUiThread { message="Sent marker at physical LED $selected; verify its position visually."; setupMarker=(selected+1)%count } } catch(e:Exception) { runOnUiThread { message="Marker failed: ${e.javaClass.simpleName}" } } } }) { Text("Test next LED ($setupMarker)") }
                        GlowButton(onClick={ val n=counts.map { it.toIntOrNull() ?: 0 }; if(n.all { it in 0..1000 } && n.sum() in 1..2000) { prefs.edit().putInt("top",n[0]).putInt("right",n[1]).putInt("bottom",n[2]).putInt("left",n[3]).putInt("offset",setupOffset.toIntOrNull() ?: 0).putBoolean("reverse",setupReverse).apply(); go(3) } else message="Enter 1–2000 LEDs total, up to 1000 per side." }) { Text("Save and continue") }; Text(message)
                    }
                    3 -> {
                        Text("Allow screen capture", fontSize = 30.sp); Text("GlowSync analyzes permitted screen colours locally. Android will ask for your consent; protected content may be unavailable.")
                        GlowButton(onClick={ permission.launch(captureIntent()) },autoFocus=true) { Text("Allow Screen Capture") }
                        Text(if(LiveStatus.active.also { previewTick }) "Capture is active for this session." else "Capture inactive: ${LiveStatus.text}")
                        GlowButton(onClick={go(4)}) { Text(if(LiveStatus.active.also { previewTick }) "Continue" else "Continue without capture") }
                    }
                    4 -> {
                        Text("Tune the lighting", fontSize = 30.sp)
                        Text("Adjust the active session. Open supported content to judge the lights; protected content can appear black.")
                        Text("Brightness ${"%.0f".format(setupBrightness*100)}%")
                        Slider(value=setupBrightness,onValueChange={setupBrightness=it; prefs.edit().putFloat("brightness",it).apply()},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                        Text("Saturation ${"%.0f".format(setupSaturation*100)}%")
                        Slider(value=setupSaturation,onValueChange={setupSaturation=it; prefs.edit().putFloat("saturation",it).apply()},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                        Text("Gamma ${"%.1f".format(setupGamma)}",color=TvInk)
                        Text("Lower values brighten midtones; 1.0 keeps the original response.",color=TvSecondary,fontSize=13.sp)
                        Slider(value=setupGamma,onValueChange={setupGamma=it; prefs.edit().putFloat("gamma",it).apply()},valueRange=.5f..2.5f,steps=19,modifier=Modifier.width(400.dp))
                        GlowOutlinedButton(onClick={setupGamma=1f; prefs.edit().putFloat("gamma",1f).apply()}) { Text("Reset gamma") }
                        Text("Edge depth ${"%.0f".format(setupDepth*100)}%")
                        Slider(value=setupDepth,onValueChange={setupDepth=it; prefs.edit().putFloat("depth",it).apply()},valueRange=.01f..0.5f,modifier=Modifier.width(400.dp))
                        Text("White balance")
                        listOf("Red","Green","Blue").forEachIndexed { index,label ->
                            val key=listOf("whiteRed","whiteGreen","whiteBlue")[index]
                            Text("$label ${"%.0f".format(setupWhite[index]*100)}%")
                            Slider(value=setupWhite[index],onValueChange={setupWhite[index]=it; prefs.edit().putFloat(key,it).apply()},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                        }
                        Text("Smoothing ${setupSmoothing} ms")
                        Slider(value=setupSmoothing.toFloat(),onValueChange={setupSmoothing=it.toInt(); prefs.edit().putInt("smoothing",setupSmoothing).apply()},valueRange=0f..1000f,modifier=Modifier.width(400.dp))
                        Text("Target $setupFps FPS; 60 FPS may not be available on all devices")
                        Slider(value=setupFps.toFloat(),onValueChange={setupFps=it.toInt().coerceIn(10,60); prefs.edit().putInt("fps",setupFps).apply()},valueRange=10f..60f,steps=49,modifier=Modifier.width(400.dp))
                        Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=setupBars,onCheckedChange={setupBars=it; prefs.edit().putBoolean("bars",it).apply()}); Text("Conservative black-bar detection") }
                        val colors=LiveStatus.preview.also { previewTick }
                        Text(if(LiveStatus.active && colors!=null) "Live computed LED colours" else "Preview unavailable — capture inactive")
                        Canvas(Modifier.width(400.dp).height(16.dp)) { if(colors!=null && colors.isNotEmpty()) { val n=colors.size/3; repeat(n) { i -> drawRect(Color(colors[i*3].toInt() and 255,colors[i*3+1].toInt() and 255,colors[i*3+2].toInt() and 255),Offset(i*size.width/n,0f),Size(size.width/n+1,size.height)) } } }
                        GlowButton(onClick={go(5)}) { Text("Continue") }
                    }
                    else -> { Text("Setup complete", fontSize = 30.sp); Text("Controller: ${prefs.getString("host", "Not configured")}\nLEDs: ${listOf("top","right","bottom","left").sumOf { prefs.getInt(it,0) }}\nCapture: ${if(LiveStatus.active.also { previewTick }) "active" else "inactive"}\nPerformance: ${prefs.getInt("fps",25)} FPS target")
                        GlowButton(onClick={ prefs.edit().putBoolean("setup",true).apply(); done() }) { Text("Enter GlowSync") } }
                }
                if(step>0) GlowOutlinedButton(onClick={go(step-1)}) { Text("Back") }
            }
            }
        }
    }
    @OptIn(ExperimentalLayoutApi::class)
    @Composable fun Screen(reset: () -> Unit) {
        val prefs = remember { getSharedPreferences("glowsync",MODE_PRIVATE) }
        var host by remember { mutableStateOf(prefs.getString("host", "").orEmpty()) }
        var top by remember { mutableStateOf(prefs.getInt("top",30).toString()) }; var right by remember { mutableStateOf(prefs.getInt("right",18).toString()) }
        var bottom by remember { mutableStateOf(prefs.getInt("bottom",30).toString()) }; var left by remember { mutableStateOf(prefs.getInt("left",18).toString()) }
        var offset by remember { mutableStateOf(prefs.getInt("offset",0).toString()) }; var reverse by remember { mutableStateOf(prefs.getBoolean("reverse",false)) }
        val controllerStore=remember { ControllerStore(prefs) }
        val verificationGuard=remember { VerificationRequestGuard() }
        var saved by remember { mutableStateOf(controllerStore.all()) }
        var found by remember { mutableStateOf<List<WledDevice>>(emptyList()) }
        val discoverFocus = remember { FocusRequester() }
        val addressFocus = remember { FocusRequester() }
        var editAddress by rememberSaveable { mutableStateOf(false) }
        var restoreAddressFocus by remember { mutableStateOf(false) }
        var discovery by remember { mutableStateOf<WledDiscovery?>(null) }
        val currentDiscovery by rememberUpdatedState(discovery)
        DisposableEffect(Unit) { onDispose { verificationGuard.invalidate(); currentDiscovery?.close() } }
        var brightness by remember { mutableFloatStateOf(prefs.getFloat("brightness",1f)) }
        var saturation by remember { mutableFloatStateOf(prefs.getFloat("saturation",1f)) }
        var gamma by remember { mutableFloatStateOf(com.robonavigators.glowsync.processing.ColorAdjust.normalizeGamma(prefs.getFloat("gamma",1f))) }
        var depth by remember { mutableFloatStateOf(prefs.getFloat("depth",.1f)) }
        val sideGain=remember { mutableStateListOf<Float>().apply { repeat(12) { add(prefs.getFloat("sideGain$it",1f)) } } }
        var weighted by remember { mutableStateOf(prefs.getBoolean("weighted",false)) }
        var whiteRed by remember { mutableFloatStateOf(prefs.getFloat("whiteRed",1f)) }
        var whiteGreen by remember { mutableFloatStateOf(prefs.getFloat("whiteGreen",1f)) }
        var whiteBlue by remember { mutableFloatStateOf(prefs.getFloat("whiteBlue",1f)) }
        var bars by remember { mutableStateOf(prefs.getBoolean("bars",false)) }
        var smoothing by remember { mutableIntStateOf(prefs.getInt("smoothing",80)) }
        var fallback by remember { mutableStateOf(prefs.getString("fallback","PASS_THROUGH") ?: "PASS_THROUGH") }
        DisposableEffect(prefs) {
            val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
                when(key) {
                    "brightness" -> brightness=prefs.getFloat("brightness",1f)
                    "saturation" -> saturation=prefs.getFloat("saturation",1f)
                    "gamma" -> gamma=com.robonavigators.glowsync.processing.ColorAdjust.normalizeGamma(prefs.getFloat("gamma",1f))
                    "whiteRed" -> whiteRed=prefs.getFloat("whiteRed",1f)
                    "whiteGreen" -> whiteGreen=prefs.getFloat("whiteGreen",1f)
                    "whiteBlue" -> whiteBlue=prefs.getFloat("whiteBlue",1f)
                    "smoothing" -> smoothing=prefs.getInt("smoothing",80)
                    "fallback" -> fallback=prefs.getString("fallback","PASS_THROUGH") ?: "PASS_THROUGH"
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        var showHomeAssistant by rememberSaveable { mutableStateOf(false) }
        val haStatus by HomeAssistantManager.status.collectAsState()
        val captureRequested by HomeAssistantManager.captureRequest.collectAsState()
        var marker by remember { mutableIntStateOf(0) }
        var fps by remember { mutableIntStateOf(prefs.getInt("fps",25)) }
        var showDiagnostic by remember { mutableStateOf(false) }
        var externalLatency by remember { mutableStateOf(prefs.getString("externalLatency", "").orEmpty()) }
        var info by remember { mutableStateOf("Enter a WLED IP address or hostname, then test the connection.") }
        var page by rememberSaveable { mutableIntStateOf(0) }
        val scroll=rememberScrollState()
        LaunchedEffect(page) { scroll.scrollTo(0); if(page!=1) { discovery?.close(); discovery=null; editAddress=false; restoreAddressFocus=false } }
        BackHandler(enabled=page!=0) { page=0 }
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            var previous = LiveStatus.active to LiveStatus.text
            while (true) {
                kotlinx.coroutines.delay(1000)
                val current = LiveStatus.active to LiveStatus.text
                // No recurring recomposition when capture and its status are idle.
                if (current.first || current != previous) tick++
                previous = current
            }
        }
        val active = LiveStatus.active.also { tick }
        var showSessionStats by rememberSaveable { mutableStateOf(false) }
        MaterialTheme(colorScheme = TvColors) {
            CompositionLocalProvider(LocalContentColor provides TvInk) {
            Box(Modifier.fillMaxSize().background(TvBackdrop)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal=32.dp, vertical=20.dp).glassPanel(), verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                        Column {
                            Text("GlowSync", color=TvInk, fontSize=34.sp, fontWeight=FontWeight.SemiBold)
                            Text("Your screen, your glow.", color=TvSecondary, fontSize=14.sp)
                        }
                        Text(if(active) "SYNC ON" else "SYNC OFF",color=if(active) Color(0xFF236344) else TvSecondary,
                            fontSize=13.sp,fontWeight=FontWeight.SemiBold,
                            modifier=Modifier.background(if(active) Color(0xFFE1F4E9) else Color(0xFFE9EBF2),RoundedCornerShape(18.dp)).padding(horizontal=16.dp,vertical=9.dp))
                    }
                    FlowRow(modifier=Modifier.fillMaxWidth().background(Color(0x99E4E5F0),RoundedCornerShape(23.dp)).padding(6.dp), horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        listOf("Home","Devices","Calibration","Settings").forEachIndexed { index,label ->
                            GlowOutlinedButton(onClick={page=index},autoFocus=index==page,modifier=if(index==1 && page==1) Modifier.focusProperties { down=discoverFocus } else Modifier) { Text(if(page==index) "● $label" else label) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if(page==0) {
                    val preview = LiveStatus.preview.takeIf { active }
                    val sideCounts = listOf(prefs.getInt("top",30),prefs.getInt("right",18),prefs.getInt("bottom",30),prefs.getInt("left",18))
                    val total = sideCounts.sum().coerceAtLeast(1)
                    val shift = prefs.getInt("offset",0)
                    val reversed = prefs.getBoolean("reverse",false)
                    val title = when {
                        active -> "Sync is on"
                        host.isBlank() -> "Connect your controller"
                        else -> "Ready to sync"
                    }
                    HorizontalDivider(color = TvBorder)
                    BoxWithConstraints(Modifier.fillMaxWidth().background(Color.White.copy(alpha=.70f),RoundedCornerShape(20.dp)).padding(18.dp)) {
                        val availableWidth = maxWidth
                        val wide = availableWidth >= 640.dp
                        val controlWidth = if (wide) availableWidth * .48f else availableWidth
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            Column(Modifier.width(controlWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(title, color = TvInk, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                                Text(when {
                                    active -> "GlowSync is sampling screen colours on this TV."
                                    host.isBlank() -> "Choose a WLED controller before starting sync."
                                    else -> "Start sync and approve Android’s screen capture prompt."
                                }, color = TvSecondary, fontSize = 16.sp)
                                when {
                                    active -> GlowButton(onClick = {
                                        stopService(Intent(this@MainActivity, ProjectionService::class.java))
                                        LiveStatus.text = "Capture stopped"
                                    }) { Text("Stop sync") }
                                    host.isBlank() -> GlowButton(onClick = { page = 1 }) { Text("Connect WLED") }
                                    else -> GlowButton(onClick = {
                                        prefs.edit().putString("host", host.trim()).apply()
                                        HomeAssistantManager.dismissRequest()
                                        permission.launch(captureIntent())
                                    }) { Text("Start sync") }
                                }
                                Text(if (host.isBlank()) "No controller selected" else "WLED · ${host.trim()}", color = TvSecondary, fontSize = 14.sp)
                                if (active || host.isNotBlank()) Text(LiveStatus.text, color = TvSecondary, fontSize = 14.sp)
                                if(captureRequested && !active) {
                                    Text("Home Assistant requested sync. Choose Start sync and approve Android’s prompt.",color=TvFocus)
                                    GlowOutlinedButton(onClick={HomeAssistantManager.dismissRequest()}) { Text("Dismiss request") }
                                }
                            }
                            Column(Modifier.width(if (wide) availableWidth - controlWidth - 20.dp else availableWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (preview != null) "Live colour preview" else "Layout preview", color = TvInk, fontWeight = FontWeight.SemiBold)
                                Canvas(Modifier.fillMaxWidth().height(144.dp).background(Brush.linearGradient(listOf(Color(0xFFE2E5F4),Color(0xFFF3EDF8))), RoundedCornerShape(16.dp)).padding(12.dp)) {
                                    val inset = 14.dp.toPx()
                                    val w = (size.width - inset * 2).coerceAtLeast(0f)
                                    val h = (size.height - inset * 2).coerceAtLeast(0f)
                                    drawRoundRect(TvInk, Offset(inset, inset), Size(w, h), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
                                    var canonical = 0
                                    sideCounts.forEachIndexed { side, count -> repeat(count) { i ->
                                        val physical = Math.floorMod((if (reversed) (total - canonical) % total else canonical) + shift, total)
                                        val color = if (preview != null && preview.size >= physical * 3 + 3) Color(preview[physical * 3].toInt() and 255, preview[physical * 3 + 1].toInt() and 255, preview[physical * 3 + 2].toInt() and 255) else Color(0xFF9BADC5)
                                        val t = (i + .5f) / count
                                        val point = when (side) { 0 -> Offset(inset + t * w, inset); 1 -> Offset(inset + w, inset + t * h); 2 -> Offset(inset + (1 - t) * w, inset + h); else -> Offset(inset, inset + (1 - t) * h) }
                                        drawCircle(color, 2.dp.toPx(), point)
                                        canonical++
                                    } }
                                }
                                Text(if (preview != null) "Computed colours · physical output not verified" else if (active) "Waiting for a preview frame" else "Preview — sync inactive", color = TvSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                    HorizontalDivider(color = TvBorder)
                    GlowOutlinedButton(onClick = { showSessionStats = !showSessionStats }) {
                        Text(if (showSessionStats) "Hide session details" else "Session details")
                    }
                    if (showSessionStats) {
                        Text("Frames · analysed ${LiveStatus.analyzed} · dropped ${LiveStatus.dropped} · sent ${LiveStatus.sent}", color = TvSecondary)
                        Text("Rates · capture ${"%.1f".format(LiveStatus.callbackFps)} · analysed ${"%.1f".format(LiveStatus.captureFps)} · sent ${"%.1f".format(LiveStatus.outputFps)} / ${LiveStatus.cap} fps", color = TvSecondary)
                        Text("Timing · process ${"%.1f".format(LiveStatus.processingMs)} ms · encode ${"%.2f".format(LiveStatus.encodeMs)} ms · UDP call ${"%.2f".format(LiveStatus.sendMs)} ms · frame age at send ${"%.1f".format(LiveStatus.frameAgeMs)} ms", color = TvSecondary)
                        Text("Controller: ${LiveStatus.controller}. UDP does not confirm delivery.", color = TvSecondary)
                        LiveStatus.controllerCheckMs?.let { Text("Last WLED HTTP check: ${"%.1f".format(it)} ms (not screen-to-light latency)", color=TvSecondary) }
                        Text("Screen colours are processed locally. Protected video and HDMI inputs may be unavailable.", color = TvSecondary)
                    }
                    }
                    if(page==1) {
                    Text("Connect your lights",fontSize=26.sp,color=TvInk,fontWeight=FontWeight.SemiBold)
                    if(!connectedToLan) Text("Connect this TV and WLED to the same Wi-Fi or Ethernet network.",color=TvSecondary)
                     GlowButton(modifier=Modifier.fillMaxWidth().focusRequester(discoverFocus),onClick={ discovery?.close(); found=emptyList(); info="Scanning local network; devices are verified before listing."; discovery=WledDiscovery(this@MainActivity, { device -> runOnUiThread { if(found.none { it.host == device.host }) found=found+device } }, { error -> runOnUiThread { info=error } }).also { it.start() } }) { Text("Discover WLED") }
                     if(found.isNotEmpty()) Text("Discovered controllers",color=TvInk)
                     found.forEach { device -> key(device.host) { GlowOutlinedButton(enabled=!active,modifier=Modifier.fillMaxWidth(),onClick={ verificationGuard.invalidate(); host=device.host; controllerStore.save(device); saved=controllerStore.all(); prefs.edit().putString("host",device.host).apply(); info="Selected ${device.name}, ${device.ledCount} LEDs, firmware ${device.version}."+device.verificationDetails() }) { Text("${device.name} · ${device.host} · ${device.ledCount} LEDs") } } }
                     Text("WLED IP address or hostname",color=TvSecondary)
                     GlowOutlinedButton(enabled=!active,modifier=Modifier.fillMaxWidth().focusRequester(addressFocus),onClick={restoreAddressFocus=false; editAddress=true}) { Text(if(host.isBlank()) "Enter controller address" else "Edit address: $host") }
                     RequestInitialTvFocus(addressFocus,restoreAddressFocus && !editAddress && !active)
                     if(editAddress) WledAddressEditor(host,onSave={ verificationGuard.invalidate(); host=it; info="Address changed. Test the new connection to verify this controller."; editAddress=false; restoreAddressFocus=true },onClose={editAddress=false; restoreAddressFocus=true})
                     GlowButton(modifier=Modifier.fillMaxWidth(),enabled=host.isNotBlank() && !active, onClick={ val h=host.trim(); val request=verificationGuard.next(); info="Checking connection…"; thread { try { val d=WledDiscovery.verify(h); runOnUiThread { if(verificationGuard.isCurrent(request)) { controllerStore.save(d); saved=controllerStore.all(); prefs.edit().putString("host",h).apply(); info="Verified: ${d.name} · ${d.version} · ${d.ledCount} LEDs"+d.verificationDetails() } } } catch(e:Exception) { runOnUiThread { if(verificationGuard.isCurrent(request)) info=verificationHelp(e) } } } }) { Text("Test connection") }
                     Text(info,color=TvSecondary,fontSize=14.sp)
                    if(saved.isNotEmpty()) Text("Saved controllers (last verified information)",color=TvInk)
                    saved.forEach { device -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        GlowOutlinedButton(enabled=!active,onClick={ verificationGuard.invalidate(); host=device.host; prefs.edit().putString("host",device.host).apply(); info="Selected ${device.name}." }) { Text("${device.name} · ${device.host}") }
                        GlowOutlinedButton(enabled=!active,onClick={ controllerStore.remove(device.host); saved=controllerStore.all(); if(host==device.host) { host=""; prefs.edit().remove("host").apply(); info="Controller removed. Choose another to start sync." } }) { Text("Remove") }
                    } }
                     GlowOutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=!active && host.isNotBlank(),onClick={ val h=host.trim(); val count=listOf(top,right,bottom,left).sumOf { it.toIntOrNull() ?: 0 }.coerceIn(1,2000); thread { try { DdpSender(h).use { sender -> val rgb=ByteArray(count*3); for(i in 0 until count) rgb[i*3+ i%3]=100; sender.send(rgb) }; runOnUiThread { info="Test frame sent via UDP; check the LEDs." } } catch(e:Exception) { runOnUiThread { info="Test failed: ${e.javaClass.simpleName}" } } } }) { Text("Send LED test") }
                     GlowOutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=!active && host.isNotBlank(),onClick={ val h=host.trim(); val count=listOf(top,right,bottom,left).sumOf { it.toIntOrNull() ?: 0 }.coerceIn(1,2000); val selected=marker%count; thread { try { DdpSender(h).use { sender -> val rgb=ByteArray(count*3); rgb[selected*3]=100; sender.send(rgb) }; runOnUiThread { info="Sent marker at physical index $selected; UDP delivery is unconfirmed."; marker=(selected+1)%count } } catch(e:Exception) { runOnUiThread { info="Marker failed: ${e.javaClass.simpleName}" } } } }) { Text("Send next LED marker ($marker)") }
                     if(active) Text("Stop sync before sending a manual LED test.",color=TvSecondary)
                     GlowOutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={ if(!openNetworkSettings()) info="Open your TV’s network settings manually." }) { Text("Open network settings") }
                     }
                    if(page==2) {
                    Text("Map your LED strip", fontSize = 24.sp, color = TvInk, fontWeight = FontWeight.SemiBold)
                    Text("Clockwise from top-left. Set bottom to 0 for a three-sided strip; use offset and reverse to match physical wiring.",color=TvSecondary)
                     val reportedCount = saved.firstOrNull { it.host.equals(host.trim(), ignoreCase = true) }?.ledCount
                     layoutCountHint(listOf(top, right, bottom, left), reportedCount)?.let { Text(it, color = TvSecondary) }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        @Composable fun number(label:String,value:String,change:(String)->Unit) { OutlinedTextField(value=value,onValueChange={ change(it.filter(Char::isDigit).take(4)) },label={Text(label)},singleLine=true,modifier=Modifier.width(110.dp)) }
                        number("Top",top){top=it}; number("Right",right){right=it}; number("Bottom",bottom){bottom=it}; number("Left",left){left=it}; number("Offset",offset){offset=it}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=reverse,onCheckedChange={reverse=it}); Text("Reverse strip direction") }
                    Text("Starting position (sets physical LED 0)")
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        listOf("Top left","Top right","Bottom right","Bottom left").forEachIndexed { corner,label ->
                            GlowOutlinedButton(onClick={ val counts=listOf(top,right,bottom,left).map { it.toIntOrNull() ?: 0 }; val total=counts.sum(); if(total>0) { val canonical=when(corner) { 0 -> 0; 1 -> counts[0]; 2 -> counts[0]+counts[1]; else -> counts[0]+counts[1]+counts[2] } % total; val path=if(reverse) (total-canonical)%total else canonical; offset=Math.floorMod(-path,total).toString() } }) { Text(label) }
                        }
                    }
                    val bottomStart=bottomCenterOffset(top.toIntOrNull() ?: 0,right.toIntOrNull() ?: 0,bottom.toIntOrNull() ?: 0,left.toIntOrNull() ?: 0,reverse)
                    GlowOutlinedButton(enabled=bottomStart!=null,onClick={bottomStart?.let { offset=it.toString() }}) { Text("Bottom center") }
                    Text("Colour and response",fontSize=22.sp,color=TvInk)
                    Text("Brightness ${"%.0f".format(brightness*100)}%")
                    Slider(value=brightness,onValueChange={brightness=it},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                    Text("Saturation ${"%.0f".format(saturation*100)}%")
                    Slider(value=saturation,onValueChange={saturation=it},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                    Text("Gamma ${"%.1f".format(gamma)}",color=TvInk)
                    Text("Lower values brighten midtones, higher values darken them.",color=TvSecondary,fontSize=13.sp)
                    Slider(value=gamma,onValueChange={gamma=it},valueRange=.5f..2.5f,steps=19,modifier=Modifier.width(400.dp))
                    GlowOutlinedButton(onClick={gamma=1f}) { Text("Reset gamma") }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { GlowOutlinedButton(onClick={saturation=1f; weighted=false}) { Text("Natural") }; GlowOutlinedButton(onClick={saturation=1.4f; weighted=true}) { Text("Vibrant") } }
                    Text("Edge depth ${"%.0f".format(depth*100)}%")
                    Slider(value=depth,onValueChange={depth=it},valueRange=.01f..0.5f,modifier=Modifier.width(400.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=weighted,onCheckedChange={weighted=it}); Text("Weight pixels nearer the screen edge") }
                    Text("White balance — red ${"%.0f".format(whiteRed*100)}%")
                    Slider(value=whiteRed,onValueChange={whiteRed=it},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                    Text("White balance — green ${"%.0f".format(whiteGreen*100)}%")
                    Slider(value=whiteGreen,onValueChange={whiteGreen=it},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                    Text("White balance — blue ${"%.0f".format(whiteBlue*100)}%")
                    Slider(value=whiteBlue,onValueChange={whiteBlue=it},valueRange=0f..2f,modifier=Modifier.width(400.dp))
                    Text("Per-side RGB correction (100% is neutral)")
                    listOf("Top","Right","Bottom","Left").forEachIndexed { side,label ->
                        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text(label,modifier=Modifier.width(65.dp))
                            listOf("R","G","B").forEachIndexed { channel,channelLabel ->
                                val index=side*3+channel
                                Column(Modifier.width(120.dp)) { Text("$channelLabel ${"%.0f".format(sideGain[index]*100)}%",fontSize=12.sp); Slider(value=sideGain[index],onValueChange={ sideGain[index]=it },valueRange=0f..2f) }
                            }
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=bars,onCheckedChange={bars=it}); Text("Conservative black-bar detection") }
                    Text("When the captured image is completely dark")
                    Text("Dark scenes and blocked content can look identical. Choose how the lights respond.",color=TvSecondary)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Follow screen" to "PASS_THROUGH", "Hold 2 seconds" to "HOLD_THEN_DARK", "Static warm" to "STATIC").forEach { (label,value) -> GlowOutlinedButton(onClick={ fallback=value }) { Text(if(fallback==value) "✓ $label" else label) } } }
                    Text("Smoothing: ${smoothing} ms")
                    Slider(value=smoothing.toFloat(),onValueChange={smoothing=it.toInt()},valueRange=0f..1000f,modifier=Modifier.width(400.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Ultra Fast" to 0, "Balanced" to 80, "Cinematic" to 250).forEach { (label,value) -> GlowOutlinedButton(onClick={ smoothing=value }) { Text(label) } } }
                    }
                    if(page==3) {
                    Text("Performance target: $fps FPS (adaptive; up to 60 may not be sustainable)",color=TvInk)
                    Slider(value=fps.toFloat(),onValueChange={fps=it.toInt().coerceIn(10,60)},valueRange=10f..60f,steps=49,modifier=Modifier.width(400.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Eco" to 15, "Balanced" to 25, "Fast" to 30, "Ultra" to 60).forEach { (label,value) -> GlowOutlinedButton(onClick={ fps=value }) { Text(label) } } }
                    }
                    if(page==2 || page==3) {
                    GlowButton(onClick={ val counts=listOf(top,right,bottom,left).map { it.toIntOrNull() ?: 0 }; if(counts.all { it in 0..1000 } && counts.sum() in 1..2000) { prefs.edit().also { editor -> sideGain.forEachIndexed { index,value -> editor.putFloat("sideGain$index",value) } }.putString("host",host.trim()).putInt("top",counts[0]).putInt("right",counts[1]).putInt("bottom",counts[2]).putInt("left",counts[3]).putInt("offset",offset.toIntOrNull() ?: 0).putBoolean("reverse",reverse).putInt("fps",fps).putFloat("brightness",brightness).putFloat("saturation",saturation).putFloat("gamma",gamma).putFloat("depth",depth).putBoolean("bars",bars).putBoolean("weighted",weighted).putFloat("whiteRed",whiteRed).putFloat("whiteGreen",whiteGreen).putFloat("whiteBlue",whiteBlue).putInt("smoothing",smoothing).putString("fallback",fallback).apply(); info="Settings saved and applied to capture. Restart sync if the controller address changed." } else info="Use 1–2000 LEDs total, with no more than 1000 per side." }) { Text("Save configuration") }
                    Text(info,color=TvSecondary,fontSize=14.sp)
                    }
                    if(page==3) {
                    Text("Home Assistant",fontSize=24.sp,color=TvInk,fontWeight=FontWeight.SemiBold)
                    Text("Optional local MQTT integration · $haStatus",color=TvSecondary)
                    GlowOutlinedButton(onClick={showHomeAssistant=true}) { Text("Home Assistant settings") }
                    if(showHomeAssistant) HomeAssistantDialog { showHomeAssistant=false }
                    HorizontalDivider(color=TvBorder)
                    Text("Physical response diagnostic",fontSize=22.sp,color=TvInk)
                    Text("This direct UDP test bypasses screen capture. Film both transitions together or use photodiodes; the app does not measure visible LED response.",color=TvSecondary)
                    GlowOutlinedButton(enabled=!active && host.isNotBlank(),onClick={showDiagnostic=true}) { Text("Open response test") }
                    if(active) Text("Stop sync before running the response test.",color=TvSecondary)
                    OutlinedTextField(value=externalLatency,onValueChange={ externalLatency=it.filter { c -> c.isDigit() || c=='.' }.take(8) },label={Text("Externally measured latency (ms)")},singleLine=true,modifier=Modifier.width(320.dp))
                    GlowOutlinedButton(onClick={ val value=externalLatency.toDoubleOrNull(); if(externalLatency.isBlank() || (value != null && value in 0.0..10000.0)) { prefs.edit().putString("externalLatency",externalLatency).apply(); info=if(externalLatency.isBlank()) "External measurement cleared." else "External measurement saved: $externalLatency ms." } else info="Enter a valid measurement from 0 to 10000 ms." }) { Text("Save external measurement") }
                    Text(info,color=TvSecondary,fontSize=14.sp)
                    if(showDiagnostic) ResponseDiagnostic(host.trim(),listOf(top,right,bottom,left).sumOf { it.toIntOrNull() ?: 0 }.coerceIn(1,2000)) { showDiagnostic=false }
                    Text("Privacy: screen frames stay on this device and are not saved. DDP uses unencrypted UDP; use a trusted network.",color=TvSecondary,fontSize=13.sp)
                    var confirmClear by remember { mutableStateOf(false) }
                    GlowOutlinedButton(onClick={ confirmClear=true }) { Text("Clear local data and reset setup") }
                    if(confirmClear) AlertDialog(onDismissRequest={confirmClear=false},title={Text("Clear GlowSync data?")},text={Text("Saved controllers and calibration will be removed and active sync will stop.")},confirmButton={GlowButton(onClick={stopService(Intent(this@MainActivity,ProjectionService::class.java)); prefs.edit().clear().apply(); runCatching { MqttSettingsStore(this@MainActivity).forget() }; HomeAssistantManager.refresh(this@MainActivity,replace=true); confirmClear=false; reset()}) { Text("Clear data") }},dismissButton={GlowOutlinedButton(onClick={confirmClear=false}) { Text("Cancel") }})
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            }
        }
    }
}
