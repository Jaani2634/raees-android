package com.raees.assistant

import android.content.Context
import android.graphics.Typeface
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * Fonts picker (v0.1.7): Orbitron, Rajdhani, Exo 2, System default.
 *
 * Google Fonts, SIL OFL 1.1 license. Fonts res/font me bundled hain,
 * download nahi chahiye. Sirf headings/brand par Orbitron, Urdu script
 * hamesha system font se (Orbitron me Urdu glyphs nahi hain).
 */
object FontHelper {
    const val FONT_SYSTEM = "system"
    const val FONT_ORBITRON = "orbitron"
    const val FONT_RAJDHANI = "rajdhani"
    const val FONT_EXO2 = "exo2"

    private const val PREFS = "raees_launcher"
    private const val KEY_FONT = "font"

    val FONTS = listOf(
        FONT_SYSTEM to "System default",
        FONT_ORBITRON to "Orbitron (sci-fi)",
        FONT_RAJDHANI to "Rajdhani",
        FONT_EXO2 to "Exo 2"
    )

    fun getFontId(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FONT, FONT_SYSTEM) ?: FONT_SYSTEM
    }

    fun setFontId(context: Context, fontId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_FONT, fontId).apply()
    }

    private val cache = HashMap<String, Typeface?>()

    /** Chune hue font ka Typeface, bold ho to bold weight. System ho to null. */
    fun typeface(context: Context, fontId: String, bold: Boolean): Typeface? {
        if (fontId == FONT_SYSTEM) return null
        val key = "$fontId-$bold"
        cache[key]?.let { return it }
        val tf: Typeface? = try {
            when (fontId) {
                FONT_ORBITRON -> {
                    val base = ResourcesCompat.getFont(context, R.font.orbitron)
                    if (base != null) Typeface.create(base, if (bold) 800 else 600, false) else null
                }
                FONT_RAJDHANI -> {
                    ResourcesCompat.getFont(
                        context,
                        if (bold) R.font.rajdhani_bold else R.font.rajdhani_regular
                    )
                }
                FONT_EXO2 -> {
                    val base = ResourcesCompat.getFont(context, R.font.exo2)
                    if (base != null) Typeface.create(base, if (bold) 700 else 500, false) else null
                }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
        cache[key] = tf
        return tf
    }

    /** Brand text: System ya Orbitron ho to Orbitron bold (locked
     *  branding). Rajdhani ya Exo 2 chuna ho to brand bhi usi font mein,
     *  taake font picker ka asar dikhe (Run #44: Orbitron chunne par
     *  brand pixel-identical raha, kyun ke brand pehle se Orbitron tha
     *  aur kisi aur jagah font lagta hi nahi tha).
     *  Royal theme (v0.2.0 home redesign): aik hi font family — brand
     *  bhi serif hi hota hai (Branding.kt Royal branch jesa). */
    fun applyBrand(textView: TextView) {
        if (RoyalTheme.isRoyal(textView.context)) {
            textView.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            return
        }
        val fontId = getFontId(textView.context)
        val tf = when (fontId) {
            FONT_RAJDHANI, FONT_EXO2 -> typeface(textView.context, fontId, true)
            else -> typeface(textView.context, FONT_ORBITRON, true)
        }
        tf?.let { textView.typeface = it }
    }

    /** Aam label par chuna hua font lagao. System ho to DEFAULT (bold
     *  ke sath) taake recycled view par purana font na reh jaye.
     *  Royal theme (v0.2.0 home redesign): aik hi font family — saare
     *  labels bhi serif hote hain, brand jese. */
    fun applyTo(textView: TextView, bold: Boolean = false) {
        if (RoyalTheme.isRoyal(textView.context)) {
            textView.typeface = Typeface.create(
                Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL
            )
            return
        }
        val fontId = getFontId(textView.context)
        val tf = typeface(textView.context, fontId, bold)
        textView.typeface = tf
            ?: Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
}
