package com.remote360.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialVault {
    fun storeSecret(refId: String, plaintext: String)
    fun retrieveSecret(refId: String): String?
    fun deleteSecret(refId: String)
    fun hasSecret(refId: String): Boolean
}

interface SecretCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertextWithIv: ByteArray): ByteArray
}

/**
 * Android Keystore-backed AES-256-GCM cipher.
 * Hardware-backed on devices with TEE/StrongBox.
 */
class AndroidKeystoreCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : SecretCipher {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertextWithIv: ByteArray): ByteArray {
        require(ciphertextWithIv.size > 13) { "Invalid encrypted payload" }
        val ivLen = ciphertextWithIv[0].toInt() and 0xFF
        require(ciphertextWithIv.size > 1 + ivLen) { "Corrupted encrypted payload" }
        val iv = ciphertextWithIv.copyOfRange(1, 1 + ivLen)
        val payload = ciphertextWithIv.copyOfRange(1 + ivLen, ciphertextWithIv.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(payload)
    }

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "remote360_master_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

/**
 * Stores pairing credentials (tokens, client keys, PSKs, MQTT passwords) encrypted with AES-256-GCM.
 * Raw secrets are never written to Room, logs, or unencrypted preferences.
 */
class KeystoreCredentialVault(
    context: Context,
    private val cipher: SecretCipher = AndroidKeystoreCipher()
) : CredentialVault {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun storeSecret(refId: String, plaintext: String) {
        val encrypted = cipher.encrypt(plaintext.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(refId, encoded).apply()
    }

    override fun retrieveSecret(refId: String): String? {
        val encoded = prefs.getString(refId, null) ?: return null
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            String(cipher.decrypt(bytes), Charsets.UTF_8)
        } catch (e: Exception) {
            SecureLogger.w("Vault", "Failed to decrypt credential ref=$refId")
            null
        }
    }

    override fun deleteSecret(refId: String) {
        prefs.edit().remove(refId).apply()
    }

    override fun hasSecret(refId: String): Boolean = prefs.contains(refId)

    companion object {
        private const val PREFS_NAME = "remote360_encrypted_vault"
    }
}
