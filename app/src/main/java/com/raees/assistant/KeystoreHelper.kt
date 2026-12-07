package com.raees.assistant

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
 * Step 10 (v0.1.9, merged plan Section 2 G.34, test 75): Android
 * Keystore mein AES key rakh kar bytes encrypt/decrypt karna.
 *
 * PerUserMemory is se SQLCipher wali passphrase ko encrypt karke
 * SharedPreferences mein rakhta hai. Key kabhi code mein hardcode
 * nahi hoti, kabhi log mein nahi aati, sirf phone ke Keystore mein
 * rehti hai. IV har encryption par naya banta hai aur cipher ke
 * saath save hota hai (pehle 12 bytes IV, baaki ciphertext).
 *
 * Koi naya dependency nahi: sirf javax.crypto aur android Keystore.
 */
object KeystoreHelper {

    private const val TAG = "RaeesKeystore"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "raees_peruser_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LEN = 12

    /** Keystore mein key ho to lao, na ho to banao. */
    private fun getOrCreateKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE)
            ks.load(null)
            val existing = ks.getKey(ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
            gen.init(spec)
            gen.generateKey()
        } catch (e: Exception) {
            Log.e(TAG, "key banana nahi hua: ${e.message}")
            null
        }
    }

    /** Bytes encrypt karo, Base64 string do (IV + ciphertext). */
    fun encrypt(plain: ByteArray): String? {
        return try {
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(plain)
            val blob = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, blob, 0, iv.size)
            System.arraycopy(ct, 0, blob, iv.size, ct.size)
            Base64.encodeToString(blob, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "encrypt nahi hua: ${e.message}")
            null
        }
    }

    /** Encrypt wali Base64 string se asal bytes wapas lao. */
    fun decrypt(encoded: String): ByteArray? {
        return try {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            if (blob.size <= IV_LEN) return null
            val iv = blob.copyOfRange(0, IV_LEN)
            val ct = blob.copyOfRange(IV_LEN, blob.size)
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        } catch (e: Exception) {
            Log.e(TAG, "decrypt nahi hua: ${e.message}")
            null
        }
    }
}
