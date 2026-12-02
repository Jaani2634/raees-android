package com.raees.assistant

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Raees token encrypted store me save hota hai. Token kabhi log nahi hota,
 * kabhi code me hardcode nahi hota, aur backup me nahi jata.
 */
object TokenStore {
    private const val PREFS = "raees_secure_prefs"
    private const val KEY_TOKEN = "raees_token"
    private const val KEY_SERVER = "raees_server"
    private const val KEY_ALWAYS_LISTEN = "always_listen"
    private const val KEY_MODEL_STATE = "model_state"
    private const val KEY_REMOTE_COMMANDS = "remote_commands"

    // Portability (v7): koi hardcoded server nahi. Server URL onboarding me
    // user likhta hai ya Settings se badalta hai. Khali ho to app offline
    // dikhata hai aur server mangta hai, ghalat server par nahi jata.
    const val DEFAULT_SERVER = ""

    private fun prefs(context: Context) =
        EncryptedSharedPreferences.create(
            context,
            PREFS,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun saveToken(context: Context, token: String) {
        prefs(context).edit().putString(KEY_TOKEN, token.trim()).apply()
    }

    fun getToken(context: Context): String =
        prefs(context).getString(KEY_TOKEN, "") ?: ""

    fun hasToken(context: Context): Boolean = getToken(context).isNotBlank()

    fun saveServer(context: Context, url: String) {
        prefs(context).edit().putString(KEY_SERVER, url.trim().trimEnd('/')).apply()
    }

    fun getServer(context: Context): String =
        prefs(context).getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER

    fun setAlwaysListen(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALWAYS_LISTEN, on).apply()
    }

    fun isAlwaysListen(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALWAYS_LISTEN, false)

    fun setModelState(context: Context, state: String) {
        prefs(context).edit().putString(KEY_MODEL_STATE, state).apply()
    }

    fun getModelState(context: Context): String =
        prefs(context).getString(KEY_MODEL_STATE, "none") ?: "none"

    /** Remote commands (laptop/dashboard se phone par song chalana). Default on. */
    fun setRemoteCommands(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_REMOTE_COMMANDS, on).apply()
    }

    fun isRemoteCommands(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMOTE_COMMANDS, true)
}
