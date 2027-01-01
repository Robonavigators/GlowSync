package com.robonavigators.glowsync.mqtt

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** No credential is written as plaintext or saved in UI instance state. */
class MqttSettingsStore(context:Context) {
    class Config(val host:String,val port:Int,val tls:Boolean,val username:String,val password:String) {
        override fun toString()="MQTT configuration (redacted)"
        fun valid():Boolean = host.matches(Regex("[A-Za-z0-9.:-]{1,253}")) && port in 1..65535 &&
            username.length<=128 && password.length<=256 &&
            (password.isEmpty() || username.isNotBlank()) &&
            username.none { it.isISOControl() }
    }
    private val prefs=context.applicationContext.getSharedPreferences("glowsync_mqtt",Context.MODE_PRIVATE)
    private val alias="glowsync_mqtt_aes_v1"
    fun enabled()=prefs.getBoolean("enabled",false)
    fun installationId():String {
        synchronized(lock) {
            val previous=prefs.getString("installation",null)
            if(previous!=null && previous.matches(Regex("[a-z0-9]{12,32}"))) return previous
            val id=UUID.randomUUID().toString().replace("-","")
            check(prefs.edit().putString("installation",id).commit())
            return id
        }
    }
    private fun key(create:Boolean):SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        check(create) { "Stored credential key is unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").also {
            it.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    fun save(config:Config,enabled:Boolean) {
        require(config.valid())
        synchronized(lock) {
            val content=JSONObject().put("host",config.host).put("port",config.port).put("tls",config.tls)
                .put("username",config.username).put("password",config.password).toString().toByteArray(Charsets.UTF_8)
            try {
                val cipher=Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE,key(true))
                val payload=cipher.doFinal(content)
                check(prefs.edit().putString("nonce",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
                    .putString("encrypted",Base64.encodeToString(payload,Base64.NO_WRAP))
                    .putBoolean("enabled",enabled).commit())
            } finally { content.fill(0) }
        }
    }
    fun load():Config? = synchronized(lock) {
        val iv=prefs.getString("nonce",null) ?: return@synchronized null
        val payload=prefs.getString("encrypted",null) ?: return@synchronized null
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
        val content=cipher.doFinal(Base64.decode(payload,Base64.NO_WRAP))
        try {
            val j=JSONObject(content.toString(Charsets.UTF_8))
            Config(j.getString("host"),j.getInt("port"),j.getBoolean("tls"),j.getString("username"),j.getString("password"))
                .takeIf { it.valid() }
        } finally { content.fill(0) }
    }
    fun disable() { check(prefs.edit().putBoolean("enabled",false).commit()) }
    fun forget() { synchronized(lock) {
        check(prefs.edit().putBoolean("enabled",false).remove("nonce").remove("encrypted").commit())
    } }
    companion object { private val lock=Any() }
}
