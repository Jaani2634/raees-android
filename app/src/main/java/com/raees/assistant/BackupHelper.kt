package com.raees.assistant

import android.content.Context
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Backup / Restore: folders, recent apps, search history, server URL,
 * language, theme aur hamesha suno ki setting JSON file me save hoti hai.
 * v0.1.7 se launcher look bhi save hota hai: icon pack, accent, font,
 * hidden apps, grid, wallpaper. Token backup me KABHI nahi jata, wo
 * encrypted store me hi rehta hai.
 * v0.1.8 Step 7 se Stage 2 ka data bhi save hota hai: rules, routines,
 * todos, embedding model status. OTP/password kabhi backup mein nahi.
 * User khud file banata hai (Downloads) aur khud restore karta hai.
 */
object BackupHelper {

    /**
     * DB parhna main thread par mana hai (Room), aur exportData
     * MainActivity se main thread par bhi call hota hai (SAF launcher
     * callback) aur AutoBackupWorker se background par bhi. Is liye:
     * main thread ho to query background Thread par chala kar 3 second
     * tak wait karo, warna seedha parho. Timeout par khaali fallback —
     * backup fail nahi hota, sirf us hissay mein khaali list aati hai.
     */
    private fun <T> runDb(block: () -> T, fallback: T): T {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return try { block() } catch (e: Exception) { fallback }
        }
        var result: T = fallback
        val latch = CountDownLatch(1)
        Thread {
            try { result = block() } catch (e: Exception) { }
            latch.countDown()
        }.start()
        try { latch.await(3, TimeUnit.SECONDS) } catch (e: Exception) { }
        return result
    }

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
        // v0.1.8 Step 7: Stage 2 ka data — rules, routines, todos,
        // embedding model status. Yehi 4 nayi keys hain (purani 6 keys
        // wesi hi hain: accent, font, hidden_apps, icon_pack,
        // wallpaper_choice, grid_cols).
        val rulesArr = JSONArray()
        val rules = runDb({
            val db = RaeesDatabase.get(context)
            db.ruleDao().active() + db.ruleDao().pending()
        }, emptyList())
        for (rule in rules) {
            val o = JSONObject()
            o.put("text", rule.text)
            o.put("kind", rule.kind)
            o.put("source", rule.source)
            o.put("level", rule.level)
            o.put("status", rule.status)
            rulesArr.put(o)
        }
        json.put("rules", rulesArr)
        val routinesArr = JSONArray()
        for (habit in runDb({ HabitEngine.learnedHabits(context) }, emptyList())) {
            val o = JSONObject()
            o.put("type", habit.type)
            o.put("key", habit.key)
            o.put("hour", habit.hour)
            o.put("count", habit.count)
            routinesArr.put(o)
        }
        json.put("routines", routinesArr)
        val todosArr = JSONArray()
        val todos = runDb({ RaeesDatabase.get(context).todoDao().open() }, emptyList())
        for (todo in todos) {
            val o = JSONObject()
            o.put("text", todo.text)
            o.put("dueTime", todo.dueTime)
            o.put("created", todo.created)
            o.put("source", todo.source)
            todosArr.put(o)
        }
        json.put("todos", todosArr)
        val embStatus = JSONObject()
        embStatus.put("status", EmbeddingHelper.modelStatus(context))
        embStatus.put("ready", EmbeddingHelper.modelReady(context))
        embStatus.put("model_bytes", EmbeddingHelper.modelFile(context).length())
        embStatus.put("tokenizer_bytes", EmbeddingHelper.tokenizerFile(context).length())
        json.put("embedding_status", embStatus)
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
            // v0.1.8 Step 7: rules aur todos wapas lao (background
            // thread — Room main thread par mana hai). addDirectRule
            // pehle se maujood rule ko dobara nahi banata. Routines
            // restore nahi hoti — wo waqt ki aadat se dobara banti
            // hain, purane waqt wapas dalne se 7-din ki window kharab
            // hoti. Embedding status sirf maloomat hai, model file
            // restore nahi hoti (Model Lab se dobara download hogi).
            // Restore fail ho to bhi import true rehta hai (prefs aur
            // launcher look pehle se save ho chuke hain).
            Thread {
                try {
                    if (json.has("rules")) {
                        val arr = json.optJSONArray("rules") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val text = o.optString("text", "")
                            val kind = o.optString("kind", Rulebook.KIND_PREFERENCE)
                            if (text.isNotBlank()) {
                                Rulebook.addDirectRule(context, text, kind)
                            }
                        }
                    }
                    if (json.has("todos")) {
                        val arr = json.optJSONArray("todos") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val text = o.optString("text", "")
                            if (text.isNotBlank()) {
                                TodoStore.add(
                                    context, text,
                                    o.optLong("dueTime", 0L), "backup"
                                ) { _, _ -> }
                            }
                        }
                    }
                } catch (e: Exception) {
                }
            }.start()
            true
        } catch (e: Exception) {
            false
        }
    }
}
