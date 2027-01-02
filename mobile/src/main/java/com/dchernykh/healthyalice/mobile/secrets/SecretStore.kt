package com.dchernykh.healthyalice.mobile.secrets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The keys the owner typed in, and those that came with the app.
 *
 * What is typed is sealed with a key that never leaves the phone's own key store, so a copy of the app's files is
 * worth nothing on another device. It is left out of every backup, never sent to the watch and never shown again:
 * the screen only knows whether there is one.
 */
class SecretStore(
    context: Context,
    /** What came with the app, by name. Whoever has the app file has these; a typed key goes before them. */
    private val builtIn: Map<String, String> = emptyMap(),
) {
    private val sealed = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    fun has(name: String) = isTyped(name) || name in builtIn

    fun isTyped(name: String) = sealed.contains(name)

    fun read(name: String): String? = typed(name) ?: builtIn[name]

    private fun typed(name: String): String? {
        val bytes = sealed.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        } catch (_: AEADBadTagException) {
            // The phone's key is gone, and what it sealed is noise now: the owner is asked for it again.
            write(name, null)
            null
        } catch (_: GeneralSecurityException) {
            // The key store does not answer at this moment, which is no reason to throw the key away.
            null
        }
    }

    /** Null or a blank value forgets the key. */
    fun write(
        name: String,
        value: String?,
    ) {
        if (value.isNullOrBlank()) {
            sealed.edit { remove(name) }
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        // A key pasted from a web page often brings a space or a line break along.
        val bytes = cipher.iv + cipher.doFinal(value.trim().toByteArray())
        sealed.edit { putString(name, Base64.encodeToString(bytes, Base64.NO_WRAP)) }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEY_STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val purpose = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(ALIAS, purpose)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        /** The GitHub token that lets the app see the releases of a private copy. */
        const val UPDATES = "updates"

        /** The language model's key. It is for one service, and the next one the owner chooses must not see it. */
        fun ofModel(host: String) = "model:$host"

        /** A tool names its key itself. Were it to say "updates", it would be handed the app's. */
        fun ofTool(name: String) = "tool:$name"

        private const val KEY_STORE = "AndroidKeyStore"
        private const val ALIAS = "secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
