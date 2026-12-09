package com.raees.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Launcher folders, SharedPreferences me JSON ki shakal me save hote hain.
 * Folder sirf naam aur package list hota hai, apps delete nahi hoti.
 */
object FolderStore {
    private const val PREFS = "raees_launcher"
    private const val KEY_FOLDERS = "folders"
    private const val KEY_RECENT = "recent_apps"
    private const val KEY_SEARCH_HISTORY = "search_history"
    // v0.2.0 home redesign: Recommended apps — har app kitni dafa khuli.
    private const val KEY_LAUNCH_COUNTS = "launch_counts"
    private const val MAX_LAUNCH_TRACKED = 100
    private const val MAX_RECENT = 8
    private const val MAX_HISTORY = 20

    data class Folder(val name: String, val apps: List<String>)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getFolders(context: Context): List<Folder> {
        val raw = prefs(context).getString(KEY_FOLDERS, "[]") ?: "[]"
        val out = mutableListOf<Folder>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val apps = mutableListOf<String>()
                val appArr = obj.optJSONArray("apps") ?: JSONArray()
                for (j in 0 until appArr.length()) apps.add(appArr.getString(j))
                out.add(Folder(obj.optString("name", "Folder"), apps))
            }
        } catch (e: Exception) {
            // Kharab data ho to khali list.
        }
        return out
    }

    fun createFolder(context: Context, name: String) {
        val folders = getFolders(context).toMutableList()
        if (folders.any { it.name == name }) return
        folders.add(Folder(name, emptyList()))
        saveFolders(context, folders)
    }

    fun addToFolder(context: Context, folderName: String, packageName: String) {
        val folders = getFolders(context).map {
            if (it.name == folderName && !it.apps.contains(packageName)) {
                it.copy(apps = it.apps + packageName)
            } else it
        }
        saveFolders(context, folders)
    }

    fun removeFromFolder(context: Context, folderName: String, packageName: String) {
        val folders = getFolders(context).map {
            if (it.name == folderName) it.copy(apps = it.apps - packageName) else it
        }
        saveFolders(context, folders)
    }

    fun deleteFolder(context: Context, folderName: String) {
        saveFolders(context, getFolders(context).filter { it.name != folderName })
    }

    private fun saveFolders(context: Context, folders: List<Folder>) {
        val arr = JSONArray()
        for (f in folders) {
            val obj = JSONObject()
            obj.put("name", f.name)
            val apps = JSONArray()
            for (pkg in f.apps) apps.put(pkg)
            obj.put("apps", apps)
            arr.put(obj)
        }
        prefs(context).edit().putString(KEY_FOLDERS, arr.toString()).apply()
    }

    fun recordRecent(context: Context, packageName: String) {
        val list = getRecent(context).toMutableList()
        list.remove(packageName)
        list.add(0, packageName)
        val trimmed = list.take(MAX_RECENT)
        prefs(context).edit().putString(KEY_RECENT, JSONArray(trimmed).toString()).apply()
    }

    fun getRecent(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_RECENT, "[]") ?: "[]"
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (e: Exception) {
        }
        return out
    }

    /** App khuli to us ka count barhao (Recommended apps ke liye). */
    fun recordLaunch(context: Context, packageName: String) {
        val counts = getLaunchCounts(context).toMutableMap()
        counts[packageName] = (counts[packageName] ?: 0) + 1
        // Sirf sab se zyada khulne wali 100 apps rakho, storage na bhare.
        val trimmed = counts.entries.sortedByDescending { it.value }
            .take(MAX_LAUNCH_TRACKED)
        val obj = JSONObject()
        for ((pkg, count) in trimmed) obj.put(pkg, count)
        prefs(context).edit().putString(KEY_LAUNCH_COUNTS, obj.toString()).apply()
    }

    /** Sab se zyada khulne wali apps, count ke hisab se. */
    fun getTopLaunched(context: Context, limit: Int = 8): List<String> {
        return getLaunchCounts(context).entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    private fun getLaunchCounts(context: Context): Map<String, Int> {
        val raw = prefs(context).getString(KEY_LAUNCH_COUNTS, "{}") ?: "{}"
        val out = mutableMapOf<String, Int>()
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                out[key] = obj.optInt(key, 0)
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun recordSearch(context: Context, query: String) {
        val list = getSearchHistory(context).toMutableList()
        list.remove(query)
        list.add(0, query)
        val trimmed = list.take(MAX_HISTORY)
        prefs(context).edit().putString(KEY_SEARCH_HISTORY, JSONArray(trimmed).toString()).apply()
    }

    fun getSearchHistory(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_SEARCH_HISTORY, "[]") ?: "[]"
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (e: Exception) {
        }
        return out
    }
}
