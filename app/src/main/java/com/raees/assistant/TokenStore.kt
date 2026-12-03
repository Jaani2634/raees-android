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
    private const val KEY_TORCH_ON = "torch_on"

    // Portability (v7): server URL onboarding ya Settings se badla ja sakta
    // hai, lekin default LIVE server hai taake fresh install bina kuch likhe
    // kaam kare. Khali default ne 3 Dec ko har fresh install par crash karwaya
    // tha (RaeesApi.health me "/api/health" bina scheme ke), is liye default
    // kabhi khali nahi hona chahiye. RaeesApi phir bhi har URL normalize karta
    // hai aur khali/ghalat URL par kabhi exception nahi phenkta.
    const val DEFAULT_SERVER = "https://raees.pheonixshop.store"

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

    /** Torch ki shared state: Launcher tile aur voice command dono yahi parhte hain. */
    fun setTorchOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_TORCH_ON, on).apply()
    }

    fun isTorchOn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TORCH_ON, false)
}
