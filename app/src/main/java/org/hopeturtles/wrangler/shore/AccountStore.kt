package org.hopeturtles.wrangler.shore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The hopeturtles.org login: the app token (encrypted with an AES-GCM key
 * that never leaves the Android Keystore) and who it belongs to. Buwana's
 * own tokens are never stored; they're traded for the app token at login.
 * Backups are off (`allowBackup="false"`), and a token that won't decrypt
 * (e.g. the key was wiped) just means logged out.
 */
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("shore_account", Context.MODE_PRIVATE)

    fun load(): ShoreSession? {
        val sealed = prefs.getString(K_TOKEN, null) ?: return null
        val token = runCatching { open(sealed) }.getOrElse {
            Log.w(TAG, "stored token unreadable; logged out", it)
            clear()
            return null
        }
        return ShoreSession(
            token = token,
            expiresAt = prefs.getLong(K_EXPIRES, 0),
            user = ShoreUser(
                buwanaId = prefs.getLong(K_ID, 0),
                firstName = prefs.getString(K_NAME, null),
                emoji = prefs.getString(K_EMOJI, null),
                admin = prefs.getBoolean(K_ADMIN, false),
            ),
        )
    }

    fun save(s: ShoreSession) {
        prefs.edit()
            .putString(K_TOKEN, seal(s.token))
            .putLong(K_EXPIRES, s.expiresAt)
            .putLong(K_ID, s.user.buwanaId)
            .putString(K_NAME, s.user.firstName)
            .putString(K_EMOJI, s.user.emoji)
            .putBoolean(K_ADMIN, s.user.admin)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    /** IV (12 bytes) + ciphertext, base64. */
    private fun seal(plain: String): String {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun open(sealed: String): String {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        return String(c.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }

    private companion object {
        const val TAG = "Shore"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "wrangler_shore_token"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val K_TOKEN = "token"
        const val K_EXPIRES = "expires_at"
        const val K_ID = "buwana_id"
        const val K_NAME = "first_name"
        const val K_EMOJI = "emoji"
        const val K_ADMIN = "admin"
    }
}
