package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware/Keystore-backed AES-256-GCM encryption vault for sensitive credentials
 * (custom AI provider API keys and MCP server authentication tokens).
 *
 * Keys are stored exclusively inside AndroidKeyStore when available on Android devices.
 * Under JVM unit/Robolectric environments lacking AndroidKeyStore, an ephemeral per-process
 * AES key is used solely for test execution without persisting plaintext secrets to exports.
 */
class CryptoVault(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "m_end_credential_master_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFIX = "v1:"
        private const val PREFS_NAME = "m_end_vault_storage"
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val fallbackTestKey: SecretKey by lazy {
        val gen = KeyGenerator.getInstance("AES")
        gen.init(256)
        gen.generateKey()
    }

    private fun getOrCreateMasterKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                existing
            } else {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
        } catch (_: Exception) {
            fallbackTestKey
        }
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val buffer = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(ciphertext)
        return PREFIX + Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        if (!encoded.startsWith(PREFIX)) return ""
        return try {
            val raw = Base64.decode(encoded.removePrefix(PREFIX), Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(raw)
            val ivSize = buffer.int
            if (ivSize <= 0 || ivSize > 32) return ""
            val iv = ByteArray(ivSize)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun saveSecret(slotKey: String, secretValue: String) {
        if (secretValue.isBlank()) {
            prefs.edit().remove(slotKey).apply()
        } else {
            prefs.edit().putString(slotKey, encrypt(secretValue)).apply()
        }
    }

    fun readSecret(slotKey: String): String {
        val stored = prefs.getString(slotKey, null) ?: return ""
        return decrypt(stored)
    }

    fun deleteSecret(slotKey: String) {
        prefs.edit().remove(slotKey).apply()
    }

    fun hasSecret(slotKey: String): Boolean = !prefs.getString(slotKey, null).isNullOrBlank()

    fun maskSecret(secret: String): String {
        if (secret.isBlank()) return "Not configured"
        if (secret.length <= 8) return "••••••••"
        return "${secret.take(4)}••••${secret.takeLast(4)}"
    }

    fun clearAllSecrets() {
        prefs.edit().clear().apply()
    }

    fun storedKeyCount(): Int = prefs.all.size

    fun isHardwareKeystoreAvailable(): Boolean {
        return try {
            KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            true
        } catch (_: Exception) {
            false
        }
    }
}
