package com.daisen.voicekeyboard.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.daisen.voicekeyboard.data.SecretCredentialStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class KeystoreCredentialStore(context: Context) : SecretCredentialStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override suspend fun put(reference: String, secret: CharArray) = withContext(Dispatchers.IO) {
        require(reference.isNotBlank())
        require(secret.isNotEmpty())
        val bytes = String(secret).toByteArray(Charsets.UTF_8)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
            val payload = cipher.iv + cipher.doFinal(bytes)
            prefs.edit {
                putString(cipherKey(reference), Base64.encodeToString(payload, Base64.NO_WRAP))
                putString(maskKey(reference), String(secret.takeLast(4).toCharArray()))
            }
        } finally {
            bytes.fill(0)
            secret.fill('\u0000')
        }
    }

    override suspend fun get(reference: String): CharArray? = withContext(Dispatchers.IO) {
        val encoded = prefs.getString(cipherKey(reference), null) ?: return@withContext null
        runCatching {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            require(payload.size > IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES))
            val plain = cipher.doFinal(payload, IV_BYTES, payload.size - IV_BYTES)
            try { plain.toString(Charsets.UTF_8).toCharArray() } finally { plain.fill(0) }
        }.getOrNull()
    }

    override suspend fun delete(reference: String) {
        prefs.edit {
            remove(cipherKey(reference))
            remove(maskKey(reference))
        }
    }

    override fun masked(reference: String): String? = prefs.getString(maskKey(reference), null)
        ?.let { "••••••••••••$it" }

    private fun encryptionKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }

    private fun cipherKey(reference: String) = "credential.$reference.ciphertext"
    private fun maskKey(reference: String) = "credential.$reference.last4"

    companion object {
        private const val PREFS = "encrypted_provider_credentials"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "voice_keyboard_provider_credentials_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
