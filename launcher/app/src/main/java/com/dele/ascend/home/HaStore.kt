package com.dele.ascend.home

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The Home Assistant address and sign-in. [refresh] is true for a normal sign-in, false for a token you pasted. [network] is where you signed in. */
data class HaSignIn(val base: String, val secret: String, val refresh: Boolean, val network: String = "") {
    override fun toString() = "HaSignIn(hidden)" // never let it end up in a log
}

/**
 * Keeps the sign-in encrypted with a key that never leaves this device's secure hardware.
 * The file is left out of Android's backups (res/xml/backup_rules.xml) and of Novrin's own.
 */
class HaStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("home-assistant", Context.MODE_PRIVATE)

    fun load(): HaSignIn? = runCatching {
        val (iv, data) = (sp.getString("signin", null) ?: return null).split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val c = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        val o = JSONObject(String(c.doFinal(data), Charsets.UTF_8))
        HaSignIn(o.getString("base"), o.getString("secret"), o.getBoolean("refresh"), o.optString("network"))
    }.getOrNull()

    fun save(s: HaSignIn) {
        val c = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = c.doFinal(JSONObject().put("base", s.base).put("secret", s.secret).put("refresh", s.refresh).put("network", s.network).toString().toByteArray())
        sp.edit().putString("signin", Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    fun clear() {
        sp.edit().clear().apply()
        runCatching { KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(STORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    private companion object { const val STORE = "AndroidKeyStore"; const val ALIAS = "home-assistant"; const val MODE = "AES/GCM/NoPadding" }
}
