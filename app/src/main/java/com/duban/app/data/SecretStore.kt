package com.duban.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the API key on the device, encrypted with a key that never leaves the Android Keystore. */
class SecretStore(context: Context) {
    private val sp = context.getSharedPreferences("duban_secret", Context.MODE_PRIVATE)

    var apiKey: String?
        get() = runCatching { sp.getString(ENTRY, null)?.let(::decrypt) }.getOrNull()
        set(value) {
            val clean = value?.trim().orEmpty()
            if (clean.isEmpty()) sp.edit().remove(ENTRY).apply() else sp.edit().putString(ENTRY, encrypt(clean)).apply()
        }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val sealed = cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(cipher.iv + sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM).apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        }
        return String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH))
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "duban_api_key"
        const val ENTRY = "api_key"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
