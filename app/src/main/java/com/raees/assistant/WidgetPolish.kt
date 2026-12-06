package com.raees.assistant

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Widgets polish (Step 2, v0.1.9, Full Plan feature 41 + 48).
 *
 * - App ka naam badlo (sirf launcher mein, asal app ka naam nahi).
 * - Har app ka icon badlo (installed icon packs se, per-app override).
 * - Dynamic icons: calendar par aaj ki tareekh, clock par asal waqt.
 * - Themed icons: aik rang (Hybrid gold) mein monochrome icons.
 * - Widget resize: Chhota / Normal / Bara, per widget id save hota hai.
 * - Smart folders: category ke hisaab se folder ki tajweez (kam se
 *   kam 2 apps hon to).
 *
 * Store SharedPreferences mein JSON hai (FolderStore jesa pattern),
 * Room migration Step 7 mein aayegi. Koi bhi override na ho to asal
 * icon aur naam dikhte hain, kabhi crash nahi.
 */
object WidgetPolish {

    private const val PREFS = "raees_launcher"
    private const val KEY_LABELS = "label_overrides"
    private const val KEY_ICONS = "icon_overrides"
    private const val KEY_THEMED = "themed_icons_on"
    private const val KEY_WIDGET_SIZES = "widget_sizes"

    const val SIZE_SMALL = 0
    const val SIZE_NORMAL = 1
    const val SIZE_LARGE = 2

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun stringMap(context: Context, key: String): Map<String, String> {
        val raw = prefs(context).getString(key, "{}") ?: "{}"
        val out = HashMap<String, String>()
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = obj.optString(k, "")
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun saveStringMap(context: Context, key: String, map: Map<String, String>) {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        prefs(context).edit().putString(key, obj.toString()).apply()
    }

    /** Launcher mein dikhne wala naam: override ho to wahi, warna asal. */
    fun displayLabel(context: Context, packageName: String, defaultLabel: String): String {
        val over = stringMap(context, KEY_LABELS)[packageName]
        return if (over.isNullOrBlank()) defaultLabel else over
    }

    fun setLabel(context: Context, packageName: String, name: String) {
        val map = stringMap(context, KEY_LABELS).toMutableMap()
        if (name.isBlank()) map.remove(packageName) else map[packageName] = name.trim()
        saveStringMap(context, KEY_LABELS, map)
    }

    private val mappingCache = HashMap<String, Map<String, String>>()

    /** Per-app icon override (icon pack se), na ho to null. */
    fun iconOverride(context: Context, app: LauncherActivity.AppInfo): Drawable? {
        val over = stringMap(context, KEY_ICONS)[app.packageName] ?: return null
        val parts = over.split("|")
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) return null
        val mapping = mappingCache.getOrPut(parts[0]) {
            IconPackManager.loadMapping(context, parts[0])
        }
        return IconPackManager.packIcon(
            context, parts[0], mapping,
            ComponentName(app.packageName, parts[1])
        )
    }

    /** Icon override lagao (pack package + activity), ya hatao (pack blank). */
    fun setIconOverride(context: Context, packageName: String, packPackage: String, activityName: String) {
        val map = stringMap(context, KEY_ICONS).toMutableMap()
        if (packPackage.isBlank()) map.remove(packageName)
        else map[packageName] = "$packPackage|$activityName"
        saveStringMap(context, KEY_ICONS, map)
    }

    /** Dynamic icon: calendar par tareekh, clock par waqt likha ho. */
    fun dynamicIcon(context: Context, packageName: String, base: Drawable, sizePx: Int): Drawable {
        val lower = packageName.lowercase(Locale.ROOT)
        val text: String? = when {
            "calendar" in lower -> Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()
            "deskclock" in lower || lower.endsWith(".clock") ->
                SimpleDateFormat("HH:mm", Locale("en", "PK")).format(java.util.Date())
            else -> null
        } ?: return base
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        base.setBounds(0, 0, sizePx, sizePx)
        base.draw(canvas)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = sizePx * 0.42f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            setShadowLayer(4f, 0f, 2f, Color.BLACK)
        }
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text ?: "", sizePx / 2f, y, paint)
        return BitmapDrawable(context.resources, bitmap)
    }

    fun themedIconsOn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_THEMED, false)

    fun setThemedIconsOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_THEMED, on).apply()
    }

    /** Themed icon: poora icon aik rang (Hybrid gold) mein monochrome. */
    fun themedIcon(context: Context, icon: Drawable, sizePx: Int): Drawable {
        val src = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c1 = Canvas(src)
        icon.setBounds(0, 0, sizePx, sizePx)
        icon.draw(c1)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c2 = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = PorterDuffColorFilter(HybridTheme.GOLD, PorterDuff.Mode.SRC_IN)
        }
        c2.drawBitmap(src, 0f, 0f, paint)
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Aik app cell ka final icon: override, phir dynamic, phir frame,
     * phir themed tint (agar on ho). Har step mein fallback hai, koi
     * bhi step fail ho to pehle wala icon rehta hai.
     */
    fun displayIcon(context: Context, app: LauncherActivity.AppInfo, sizePx: Int): Drawable {
        val base = try {
            iconOverride(context, app) ?: app.icon
        } catch (e: Exception) {
            app.icon
        }
        val withDynamic = try {
            dynamicIcon(context, app.packageName, base, sizePx)
        } catch (e: Exception) {
            base
        }
        val framed = try {
            IconHelper.processIcon(context, withDynamic, sizePx)
        } catch (e: Exception) {
            withDynamic
        }
        return try {
            if (themedIconsOn(context)) themedIcon(context, framed, sizePx) else framed
        } catch (e: Exception) {
            framed
        }
    }

    private fun widgetSizes(context: Context): Map<String, Int> {
        val raw = prefs(context).getString(KEY_WIDGET_SIZES, "{}") ?: "{}"
        val out = HashMap<String, Int>()
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = obj.optInt(k, SIZE_NORMAL)
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun widgetSize(context: Context, widgetId: Int): Int =
        widgetSizes(context)[widgetId.toString()] ?: SIZE_NORMAL

    fun setWidgetSize(context: Context, widgetId: Int, size: Int) {
        val map = widgetSizes(context).toMutableMap()
        map[widgetId.toString()] = size.coerceIn(SIZE_SMALL, SIZE_LARGE)
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        prefs(context).edit().putString(KEY_WIDGET_SIZES, obj.toString()).apply()
    }

    /**
     * Widget ki height dp mein: Chhota 120, Bara 260, Normal 0 matlab
     * WRAP_CONTENT (pehle jesa). Caller 0 par WRAP_CONTENT lagaye.
     */
    fun widgetHeightDp(context: Context, widgetId: Int): Int {
        return when (widgetSize(context, widgetId)) {
            SIZE_SMALL -> 120
            SIZE_LARGE -> 260
            else -> 0
        }
    }

    /**
     * Smart folders ki tajweez: har category mein kam se kam 2 apps
     * hon to folder banao (Social, Music, Shopping). "Baaki" ka folder
     * nahi banta.
     */
    fun smartFolderSuggestions(
        context: Context,
        apps: List<LauncherActivity.AppInfo>
    ): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        for (app in apps) {
            val cat = AppCategories.categoryOf(context, app.packageName)
            if (cat == AppCategories.OTHER) continue
            out.getOrPut(cat) { mutableListOf() }.add(app.packageName)
        }
        return out.filterValues { it.size >= 2 }
    }
}
