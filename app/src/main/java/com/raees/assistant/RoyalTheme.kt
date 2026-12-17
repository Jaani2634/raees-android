package com.raees.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat

/**
 * Royal theme (v0.2.0): gold #D4AF37 + black, professional.
 *
 * Junaid ne Hybrid look reject kar diya (boring) aur Royal gold
 * choose kiya. Royal ab poori app ka default theme hai: home,
 * drawer, chat, Vision frame, strip, waveform — sab yahi palette
 * istemal karte hain. Vision ka camera area aur detection colors
 * wese hi rehte hain (cyan boxes/labels), sirf frame gold hota hai.
 *
 * Colors ka aik hi source: res/values/colors.xml mein royal_*
 * colors (XML layouts ke liye) aur yahan ke constants (canvas/code
 * ke liye) — dono jagah yahi values hain. Naya rang chahiye to
 * dono jagah aik sath badlo, har file mein hardcode mat karo.
 *
 * Honest limit: photo-realistic gold gears/marble shine coded
 * version mein 100% nahi hoti — clean gold glow + gradient +
 * smooth animation (~90% feel). Ye pehle se bataya hua limit hai.
 */
object RoyalTheme {

    // Canonical Royal values — colors.xml (royal_*) se milte hain.
    val GOLD: Int = Color.parseColor("#D4AF37")
    val GOLD_BRIGHT: Int = Color.parseColor("#FFD98A")
    val GOLD_DEEP: Int = Color.parseColor("#8C6D1F")
    val BG: Int = Color.parseColor("#0B0505")
    val PANEL: Int = Color.parseColor("#1A0F08")
    val TEXT: Int = Color.parseColor("#F5E6C4")
    val TEXT_DIM: Int = Color.parseColor("#C9A86A")
    val RED: Int = Color.parseColor("#B3122E")
    val RED_BRIGHT: Int = Color.parseColor("#E5484D")
    val RED_SMOKE: Int = Color.parseColor("#6E1423")
    /** Feature button fill: 90% garam panel (ring ke andar). */
    val PANEL_GLASS: Int = Color.parseColor("#E61A0F08")

    /** Royal theme active hai ya nahi (ThemeEngine se). */
    fun isRoyal(context: Context): Boolean =
        ThemeEngine.currentThemeId(context) == ThemeEngine.THEME_ROYAL

    /**
     * Styled chrome active hai ya nahi: Royal ya Arc. Dono mein
     * home/chat/strip ka chrome palette se rangta hai; baaki
     * themes mein XML wale rang wese hi rehte hain.
     */
    fun isStyled(context: Context): Boolean =
        isRoyal(context) || ArcTheme.isArc(context)

    /** Aik palette: Royal ho to Royal rang, warna Hybrid rang. */
    data class Palette(
        val bg: Int,
        val panel: Int,
        val text: Int,
        val textDim: Int,
        val accent: Int,
        val accent2: Int
    )

    fun palette(context: Context): Palette =
        when {
            ArcTheme.isArc(context) -> ArcTheme.palette()
            isRoyal(context) -> Palette(BG, PANEL, TEXT, TEXT_DIM, GOLD, GOLD_BRIGHT)
            else -> Palette(
                HybridTheme.BG, HybridTheme.PANEL, HybridTheme.TEXT,
                HybridTheme.TEXT_DIM, HybridTheme.CYAN, HybridTheme.GOLD
            )
        }

    /** XML colors se gold (layouts/code dono ke liye aik source). */
    fun gold(context: Context): Int =
        ContextCompat.getColor(context, R.color.royal_gold)

    fun goldBright(context: Context): Int =
        ContextCompat.getColor(context, R.color.royal_gold_bright)

    fun bg(context: Context): Int =
        ContextCompat.getColor(context, R.color.royal_bg)

    /** Sheeshe jesa panel: Royal ho to garam fill, Arc ho to
     *  gehra laal fill, warna Hybrid fill. */
    fun glassPanel(context: Context, borderColor: Int): GradientDrawable =
        HybridTheme.panel(
            context, borderColor,
            when {
                ArcTheme.isArc(context) -> "#CC160608"
                isRoyal(context) -> "#CC1A0F08"
                else -> "#CC0A1A26"
            }
        )

    /** Opaque panel: glassPanel jesa, poora solid fill. */
    fun solidPanel(context: Context, borderColor: Int): GradientDrawable =
        HybridTheme.panel(
            context, borderColor,
            when {
                ArcTheme.isArc(context) -> "#FF160608"
                isRoyal(context) -> "#FF1A0F08"
                else -> "#FF0A1A26"
            }
        )

    /** Outline button: dark fill, palette accent border. */
    fun goldButton(context: Context): GradientDrawable =
        glassPanel(context, palette(context).accent)
}
