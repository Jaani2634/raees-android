package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings

/**
 * WiFi se connect.
 *
 * Android 10+ par WifiNetworkSuggestion API use hoti hai: network ka
 * suggestion system ko diya jata hai, aur system khud connect karta hai
 * jab network range me ho. Ye API turant force connect nahi karti, is
 * liye Raees suggestion de kar WiFi panel bhi kholta hai taake user
 * dekh sake ke connect hua ya nahi.
 *
 * Sirf pehle se saved networks se connect hota hai. Naya network aur
 * password user khud WiFi settings me dalta hai, Raees password nahi
 * mangta aur nahi save karta.
 *
 * Android 10+ par saved networks ki list ke liye location permission
 * chahiye hoti hai, is liye list khali bhi ho sakti hai.
 */
object WifiHelper {

    fun isWifiEnabled(context: Context): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        return wm?.isWifiEnabled == true
    }

    fun listSavedSsids(context: Context): List<String> {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return emptyList()
            @Suppress("DEPRECATION")
            wm.configuredNetworks
                ?.mapNotNull { it.SSID?.trim('"') }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.sorted()
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun connectToSaved(context: Context, ssid: String, narrator: TaskNarrator) {
        val name = ssid.trim().trim('"')
        if (name.isBlank()) {
            narrator.failed("Kis WiFi se connect karun, naam bolein")
            return
        }
        narrator.started("WiFi se connect kar raha hun: $name")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val suggestion = WifiNetworkSuggestion.Builder()
                    .setSsid(name)
                    .build()
                val status = wm.addNetworkSuggestions(listOf(suggestion))
                if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ||
                    status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE
                ) {
                    narrator.progress("Suggestion de di, system connect kar raha hai")
                } else {
                    narrator.progress("Suggestion save nahi ho saki, panel khol raha hun")
                }
            } catch (e: Exception) {
                narrator.progress("Suggestion nahi de saka, panel khol raha hun")
            }
        }
        val panel = Intent(Settings.Panel.ACTION_WIFI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Step 7 fix round 1: panel ka handler na mile to crash ki
        // bajaye saaf jawab do (run #138 mein alarm par aisa crash hua tha).
        if (!IntentHelper.safeStart(context, panel)) {
            narrator.failed("WiFi panel nahi khul saka")
            return
        }
        narrator.finished("WiFi panel khol diya, $name par tap karke connect karein")
    }

    fun openWifiPanel(context: Context, narrator: TaskNarrator) {
        narrator.started("WiFi settings khol raha hun")
        val intent = Intent(Settings.Panel.ACTION_WIFI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Step 7 fix round 1: handler na mile to crash ki bajaye saaf jawab do.
        if (!IntentHelper.safeStart(context, intent)) {
            narrator.failed("WiFi settings nahi khul saki")
            return
        }
        narrator.finished("WiFi panel khol diya")
    }
}
