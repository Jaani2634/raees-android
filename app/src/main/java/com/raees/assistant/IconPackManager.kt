package com.raees.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser

/**
 * Icon packs, ADW standard (v0.1.7).
 *
 * Kaise kaam karta hai: icon pack app apne manifest me
 * org.adw.launcher.THEMES action declare karta hai. Us ki
 * appfilter.xml me har app ka component (package/activity) aur
 * us ka icon drawable naam hota hai. Hum pack ki resources se
 * appfilter.xml parhte hain aur component ke hisab se icon nikalte hain.
 *
 * Borrow: Lawnchair launcher (Apache 2.0) ka ADW icon pack standard.
 * Koi Lawnchair code copy nahi hua, sirf standard istemal hua hai.
 * Pack install na ho to system icon hi dikhta hai, kabhi crash nahi.
 */
object IconPackManager {

    data class IconPack(val packageName: String, val label: String)

    const val ACTION_ADW_THEMES = "org.adw.launcher.THEMES"

    /** Phone par installed icon packs ki list. */
    fun installedPacks(context: Context): List<IconPack> {
        return try {
            val pm = context.packageManager
            val intent = Intent(ACTION_ADW_THEMES)
            pm.queryIntentActivities(intent, 0).mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                val label = info.loadLabel(pm).toString()
                IconPack(pkg, label)
            }.sortedBy { it.label.lowercase() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Pack ki appfilter.xml se component -> drawable naam ka map. */
    fun loadMapping(context: Context, packPackage: String): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            val pm = context.packageManager
            val res = pm.getResourcesForApplication(packPackage)
            val xmlId = res.getIdentifier("appfilter", "xml", packPackage)
            if (xmlId == 0) return out
            val parser = res.getXml(xmlId)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val component = parser.getAttributeValue(null, "component") ?: ""
                    val drawable = parser.getAttributeValue(null, "drawable") ?: ""
                    if (component.isNotBlank() && drawable.isNotBlank()) {
                        out[normalizeComponent(component)] = drawable
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** "ComponentInfo{pkg/activity}" ko "pkg/activity" me badlo. */
    private fun normalizeComponent(component: String): String {
        var c = component.trim()
        if (c.startsWith("ComponentInfo{")) c = c.removePrefix("ComponentInfo{").removeSuffix("}")
        return c
    }

    /**
     * App ka icon pack se lo. Exact component pehle, phir sirf package
     * se koi bhi entry (kuch packs sirf package likhte hain).
     * Na mile to null, caller system icon dikhata hai.
     */
    fun packIcon(
        context: Context,
        packPackage: String,
        mapping: Map<String, String>,
        component: ComponentName
    ): Drawable? {
        if (packPackage.isBlank() || mapping.isEmpty()) return null
        val key = "${component.packageName}/${component.className}"
        val name = mapping[key]
            ?: mapping.entries.firstOrNull { it.key.startsWith("${component.packageName}/") }?.value
            ?: return null
        return try {
            val res = context.packageManager.getResourcesForApplication(packPackage)
            val id = res.getIdentifier(name, "drawable", packPackage)
            if (id == 0) null else res.getDrawable(id, null)
        } catch (e: Exception) {
            null
        }
    }

    /** Pack ka Play Store link, user aur pack download kar sake. */
    fun playStoreIntent(packPackage: String): Intent {
        return Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("https://play.google.com/store/apps/details?id=$packPackage")
        )
    }
}
