package com.raees.assistant

import android.app.WallpaperManager
import android.content.Context

/**
 * Wallpapers (v0.1.7): static collection + launcher background.
 *
 * Static wallpapers 6 hain: Raees HUD (launcher_bg.webp) + 5 vector
 * gradient wallpapers. Home, lock ya dono par lagte hain, user ki
 * marzi se (WallpaperManager.setResource). Launcher background bhi
 * gallery se badalta hai (launcher khud apna background dikhata hai,
 * system wallpaper se alag).
 *
 * Hard limit: launcher kisi aur app ya lock screen par apna background
 * force nahi kar sakta. Lock screen wallpaper sirf system wallpaper se
 * badalta hai, jo yahan se set hota hai.
 */
object WallpaperStore {

    data class WallpaperOption(val id: String, val label: String, val resId: Int)

    val OPTIONS = listOf(
        WallpaperOption("hud", "Raees HUD (default)", R.drawable.launcher_bg),
        WallpaperOption("royal", "Royal Gold", R.drawable.wallpaper_royal),
        WallpaperOption("cyan", "Reactor Cyan", R.drawable.wallpaper_reactor_cyan),
        WallpaperOption("amber", "Amber Gold", R.drawable.wallpaper_amber),
        WallpaperOption("emerald", "Emerald Green", R.drawable.wallpaper_emerald),
        WallpaperOption("crimson", "Crimson Red", R.drawable.wallpaper_crimson),
        WallpaperOption("teal", "Teal Grid", R.drawable.wallpaper_teal)
    )

    fun optionById(id: String): WallpaperOption =
        OPTIONS.firstOrNull { it.id == id } ?: OPTIONS[0]

    fun launcherBackgroundRes(context: Context): Int =
        optionById(LauncherPrefs.getWallpaperChoice(context)).resId

    /**
     * System wallpaper set karo. target: "home", "lock" ya "both".
     * User ki marzi se hi hota hai, app khud se kabhi nahi badalti.
     */
    fun applySystemWallpaper(context: Context, resId: Int, target: String): Boolean {
        return try {
            val wm = WallpaperManager.getInstance(context)
            val flags = when (target) {
                "home" -> WallpaperManager.FLAG_SYSTEM
                "lock" -> WallpaperManager.FLAG_LOCK
                else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                wm.setResource(resId, flags)
            } else {
                wm.setResource(resId)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
