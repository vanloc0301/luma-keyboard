package dev.luma.keyboard.translation

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class OnlineTranslationSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("online_translation", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    var provider: OnlineTranslationProvider
        get() = OnlineTranslationProvider.entries.firstOrNull { it.name == prefs.getString("provider", null) }
            ?: OnlineTranslationProvider.GOOGLE
        set(value) = prefs.edit().putString("provider", value.name).apply()

    fun hasKey(provider: OnlineTranslationProvider) = prefs.contains("${provider.name}_key")
    fun region(provider: OnlineTranslationProvider) = prefs.getString("${provider.name}_region", "").orEmpty()

    fun credentials(): OnlineTranslationCredentials? {
        if (!enabled) return null
        val provider = provider
        val stored = prefs.getString("${provider.name}_key", null) ?: return null
        val key = decrypt(provider, stored)
        return if (enabled) OnlineTranslationCredentials(provider, key, region(provider)) else null
    }

    /** The plaintext is never persisted. Run these Keystore operations off the main thread. */
    fun saveKey(provider: OnlineTranslationProvider, key: String, region: String) {
        require(key.length in 1..256 && key.all { it in '!'..'~' })
        require(region.length <= 40 && region.all { it in 'a'..'z' || it in '0'..'9' })
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey(create = true))
            updateAAD(provider.name.toByteArray(Charsets.UTF_8))
        }
        val encrypted = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        check(prefs.edit().putString("${provider.name}_key", encoded)
            .putString("${provider.name}_region", region).commit())
    }

    fun deleteKey(provider: OnlineTranslationProvider) {
        check(prefs.edit().remove("${provider.name}_key").remove("${provider.name}_region").commit())
    }

    private fun decrypt(provider: OnlineTranslationProvider, stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        require(bytes.size > IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(create = false), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            updateAAD(provider.name.toByteArray(Charsets.UTF_8))
        }
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).toString(Charsets.UTF_8)
    }

    private fun secretKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "iBBKey.onlineTranslation"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
