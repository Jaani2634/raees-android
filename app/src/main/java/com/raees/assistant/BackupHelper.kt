package com.raees.assistant

import android.content.Context
import org.json.JSONObject

/**
 * Backup / Restore: folders, recent apps, search history, server URL,
 * language, theme aur hamesha suno ki setting JSON file me save hoti hai.
 * Token backup me KABHI nahi jata, wo encrypted store me hi rehta hai.
 * User khud file banata hai (Downloads) aur khud restore karta hai.
 */
object BackupHelper {
    fun exportData(context: Context): JSONObject {
        val json = JSONObject()
        val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
        json.put("app", "Raees")
        json.put("version", 1)
        json.put("folders", prefs.getString("folders", "[]"))
        json.put("recent_apps", prefs.getString("recent_apps", "[]"))
        json.put("search_history", prefs.getString("search_history", "[]"))
        json.put("locale", prefs.getString("locale", "ur"))
        json.put("theme", prefs.getInt("theme", ThemeHelper.MODE_SYSTEM))
        json.put("server", TokenStore.getServer(context))
        json.put("always_listen", TokenStore.isAlwaysListen(context))
        json.put("widget_ids", prefs.getString("widget_ids", "[]"))
        return json
    }

    fun importData(context: Context, json: JSONObject): Boolean {
        return try {
            if (json.optString("app", "") != "Raees") return false
            val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (json.has("folders")) editor.putString("folders", json.getString("folders"))
            if (json.has("recent_apps")) editor.putString("recent_apps", json.getString("recent_apps"))
            if (json.has("search_history")) editor.putString("search_history", json.getString("search_history"))
            if (json.has("locale")) editor.putString("locale", json.getString("locale"))
            if (json.has("theme")) editor.putInt("theme", json.getInt("theme"))
            if (json.has("widget_ids")) editor.putString("widget_ids", json.getString("widget_ids"))
            editor.apply()
            if (json.has("server")) TokenStore.saveServer(context, json.getString("server"))
            if (json.has("always_listen")) TokenStore.setAlwaysListen(context, json.getBoolean("always_listen"))
            if (json.has("locale")) LanguageHelper.applyLocale(json.getString("locale"))
            if (json.has("theme")) ThemeHelper.applyMode(json.getInt("theme"))
            true
        } catch (e: Exception) {
            false
        }
    }
}
