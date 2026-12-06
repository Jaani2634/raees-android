package com.raees.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Category pages (Step 2, v0.1.9, Full Plan feature 40).
 *
 * Home ke pages ke sath category pages: Social, Music, Shopping,
 * baqi apps "Baaki" page par. User khud category bana sake aur app
 * ko aik category se doosri mein le ja sake (LauncherActivity ke
 * app actions se). Store SharedPreferences mein JSON hai (FolderStore
 * jesa pattern), Room migration Step 7 mein aayegi, is step mein
 * nahi.
 *
 * Default mapping sirf mashhoor package names se hai; koi app na
 * mile to "Baaki" mein jati hai, kabhi gayab nahi hoti.
 */
object AppCategories {

    const val ALL = "Sab"
    const val SOCIAL = "Social"
    const val MUSIC = "Music"
    const val SHOPPING = "Shopping"
    const val OTHER = "Baaki"

    private const val PREFS = "raees_launcher"
    private const val KEY_OVERRIDES = "category_overrides"
    private const val KEY_CUSTOM = "custom_categories"

    private val DEFAULTS: Map<String, List<String>> = mapOf(
        SOCIAL to listOf(
            "com.whatsapp",
            "com.facebook.katana",
            "com.facebook.orca",
            "com.instagram.android",
            "org.telegram.messenger",
            "com.twitter.android",
            "com.linkedin.android",
            "com.snapchat.android",
            "com.zhiliaoapp.musically"
        ),
        MUSIC to listOf(
            "com.google.android.youtube",
            "com.spotify.music",
            "com.soundcloud.android",
            "com.google.android.apps.youtube.music",
            "com.sec.android.app.music",
            "com.miui.player"
        ),
        SHOPPING to listOf(
            "com.daraz.android",
            "com.alibaba.aliexpresshd",
            "com.amazon.mShop.android.shopping",
            "com.flipkart.android",
            "com.ebay.mobile"
        )
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Built-in + user ki banayi hui categories, "Baaki" aakhir mein. */
    fun allCategories(context: Context): List<String> {
        val out = mutableListOf(SOCIAL, MUSIC, SHOPPING)
        out.addAll(customCategories(context))
        out.add(OTHER)
        return out
    }

    fun customCategories(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_CUSTOM, "[]") ?: "[]"
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val name = arr.getString(i).trim()
                if (name.isNotEmpty() && name !in out) out.add(name)
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** Nayi category banao. Naam khali ya pehle se ho to kuch nahi hota. */
    fun addCategory(context: Context, name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean == ALL || clean in allCategories(context)) return false
        val list = customCategories(context).toMutableList()
        list.add(clean)
        prefs(context).edit().putString(KEY_CUSTOM, JSONArray(list).toString()).apply()
        return true
    }

    private fun overrides(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_OVERRIDES, "{}") ?: "{}"
        val out = HashMap<String, String>()
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                out[key] = obj.optString(key, "")
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** App kis category mein hai: override pehle, phir default, phir Baaki. */
    fun categoryOf(context: Context, packageName: String): String {
        val over = overrides(context)[packageName]
        if (!over.isNullOrBlank() && over in allCategories(context)) return over
        for ((cat, pkgs) in DEFAULTS) {
            if (packageName in pkgs) return cat
        }
        return OTHER
    }

    /** App ko aik category se doosri mein le jao. */
    fun moveApp(context: Context, packageName: String, category: String) {
        if (category !in allCategories(context)) return
        val map = overrides(context).toMutableMap()
        map[packageName] = category
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        prefs(context).edit().putString(KEY_OVERRIDES, obj.toString()).apply()
    }

    /** Context wali chhant: category ke hisaab se apps nikalo. */
    fun appsIn(context: Context, category: String, apps: List<LauncherActivity.AppInfo>): List<LauncherActivity.AppInfo> {
        if (category == ALL) return apps
        return apps.filter { categoryOf(context, it.packageName) == category }
    }
}
