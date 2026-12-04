package com.raees.assistant

import android.content.Context
import org.json.JSONObject

/**
 * Backup / Restore: folders, recent apps, search history, server URL,
 * language, theme aur hamesha suno ki setting JSON file me save hoti hai.
 * v0.1.7 se launcher look bhi save hota hai: icon pack, accent, font,
 * hidden apps, grid, wallpaper. Token backup me KABHI nahi jata, wo
 * encrypted store me hi rehta hai.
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
        // v0.1.7 launcher look.
        json.put("accent", LauncherPrefs.getAccent(context))
        json.put("font", FontHelper.getFontId(context))
        json.put("hidden_apps", org.json.JSONArray(LauncherPrefs.hiddenApps(context).toList()).toString())
        json.put("grid_cols", LauncherPrefs.getGridCols(context))
        json.put("icon_size_dp", LauncherPrefs.getIconSizeDp(context))
        json.put("labels_on", LauncherPrefs.labelsOn(context))
        json.put("badges_on", LauncherPrefs.badgesOn(context))
        json.put("double_tap_lock", LauncherPrefs.doubleTapLockOn(context))
        json.put("wallpaper_choice", LauncherPrefs.getWallpaperChoice(context))
        json.put("wallpaper_target", LauncherPrefs.getWallpaperTarget(context))
        json.put("icon_pack", LauncherPrefs.getIconPack(context))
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
            if (json.has("accent")) editor.putString("accent", json.getString("accent"))
            if (json.has("font")) editor.putString("font", json.getString("font"))
            if (json.has("hidden_apps")) {
                val arr = org.json.JSONArray(json.getString("hidden_apps"))
                val set = HashSet<String>()
                for (i in 0 until arr.length()) set.add(arr.optString(i, ""))
                set.remove("")
                editor.putStringSet("hidden_apps", set)
            }
            if (json.has("grid_cols")) editor.putInt("grid_cols", json.getInt("grid_cols"))
            if (json.has("icon_size_dp")) editor.putInt("icon_size_dp", json.getInt("icon_size_dp"))
            if (json.has("labels_on")) editor.putBoolean("labels_on", json.getBoolean("labels_on"))
            if (json.has("badges_on")) editor.putBoolean("badges_on", json.getBoolean("badges_on"))
            if (json.has("double_tap_lock")) editor.putBoolean("double_tap_lock", json.getBoolean("double_tap_lock"))
            if (json.has("wallpaper_choice")) editor.putString("wallpaper_choice", json.getString("wallpaper_choice"))
            if (json.has("wallpaper_target")) editor.putString("wallpaper_target", json.getString("wallpaper_target"))
            if (json.has("icon_pack")) editor.putString("icon_pack", json.getString("icon_pack"))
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
