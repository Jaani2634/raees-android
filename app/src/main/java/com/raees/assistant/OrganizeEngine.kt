package com.raees.assistant

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * Auto organize: photos, files aur apps ko sort karne ka suggestion.
 * Suggestion sirf batata hai, karta nahi. User ki haan par karta hai.
 * Photos month ke hisab se "Pictures/Raees/YYYY-MM" me jati hain,
 * apps category ke hisab se folders me dalti hain.
 */
object OrganizeEngine {

    data class Suggestion(val title: String, val detail: String, val kind: String)

    fun analyze(context: Context): List<Suggestion> {
        val out = mutableListOf<Suggestion>()
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_ORGANIZE)) return out
        try {
            val photoCount = countPhotos(context)
            if (photoCount >= 50) {
                out.add(
                    Suggestion(
                        "Photos sort karein?",
                        "$photoCount photos hain, month ke hisab se album bana dun?",
                        "photos"
                    )
                )
            }
        } catch (e: Exception) {
        }
        try {
            val apps = context.packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            val uncategorized = apps.count { it.category == ApplicationInfo.CATEGORY_UNDEFINED }
            if (uncategorized >= 10) {
                out.add(
                    Suggestion(
                        "Apps folders me dalun?",
                        "$uncategorized apps ki category nahi hai, folders bana dun?",
                        "apps"
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun countPhotos(context: Context): Int {
        val cursor = context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID),
            null, null, null
        )
        cursor?.use { return it.count }
        return 0
    }

    /** Photos ko month ke folders me move karta hai. Sirf user ki haan par. */
    fun organizePhotosByMonth(context: Context): Int {
        var moved = 0
        try {
            val cursor = context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN),
                null, null, null
            )
            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val taken = it.getLong(dateCol)
                    if (taken <= 0) continue
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = taken }
                    val folder = "Pictures/Raees/%04d-%02d".format(
                        cal.get(java.util.Calendar.YEAR),
                        cal.get(java.util.Calendar.MONTH) + 1
                    )
                    val uri = android.content.ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
                    )
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.RELATIVE_PATH, folder)
                    }
                    val updated = context.contentResolver.update(uri, values, null, null)
                    if (updated > 0) moved++
                    if (moved >= 200) break
                }
            }
        } catch (e: Exception) {
        }
        return moved
    }

    /** Apps ko category ke hisab se launcher folders me dalta hai. */
    fun organizeAppsByCategory(context: Context): Int {
        var added = 0
        try {
            val pm = context.packageManager
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val byCategory = apps.groupBy { categoryName(it.category) }
            for ((category, list) in byCategory) {
                if (list.size < 2) continue
                FolderStore.createFolder(context, category)
                for (app in list) {
                    FolderStore.addToFolder(context, category, app.packageName)
                    added++
                }
            }
        } catch (e: Exception) {
        }
        return added
    }

    private fun categoryName(category: Int): String {
        return when (category) {
            ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            ApplicationInfo.CATEGORY_GAME -> "Games"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Kaam"
            ApplicationInfo.CATEGORY_VIDEO -> "Video"
            ApplicationInfo.CATEGORY_AUDIO -> "Music"
            ApplicationInfo.CATEGORY_NEWS -> "News"
            ApplicationInfo.CATEGORY_MAPS -> "Maps"
            ApplicationInfo.CATEGORY_SHOPPING -> "Shopping"
            else -> "Baaki Apps"
        }
    }
}
