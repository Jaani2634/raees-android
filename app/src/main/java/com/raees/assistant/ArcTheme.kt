package com.raees.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * Arc theme (v1.0.0 final redesign): Video 4 look.
 *
 * Junaid ka final faisla (10 Dec 2026): red arc reactor launcher,
 * red + black, beech mein red arc reactor core, us ke gird app
 * icons / feature ring, clock, battery aur readout text. Ye file
 * usi look ka aik hi rang-source hai: res/values/colors.xml mein
 * arc_* colors (XML layouts ke liye) aur yahan ke constants
 * (canvas/code ke liye), dono jagah yahi values.
 *
 * Sirf frontend layer badli hai. Hybrid brain, Vosk, memories,
 * Telegram, routines, server aur saari features wese ke wese hain
 * (6 Dec rule). Royal Gold ab bhi theme picker mein maujood hai,
 * user aik tap mein wapas ja sakta hai.
 *
 * Honest limit: photo-realistic reactor shine coded version mein
 * 100% nahi hoti, clean red glow, rotating tick rings, core
 * pulse aur smooth animation se wahi feel (~90%).
 */
object ArcTheme {

    // Canonical Arc values, colors.xml (arc_*) se milte hain.
    val RED: Int = Color.parseColor("#FF2A2A")
    val RED_BRIGHT: Int = Color.parseColor("#FF6B5E")
    val RED_DEEP: Int = Color.parseColor("#8F0F1D")
    val RED_SMOKE: Int = Color.parseColor("#4A0A12")
    val BG: Int = Color.parseColor("#050203")
    val PANEL: Int = Color.parseColor("#160608")
    val TEXT: Int = Color.parseColor("#FFE9E4")
    val TEXT_DIM: Int = Color.parseColor("#E8A49A")
    /** Feature button fill: 90% garam panel (ring ke andar). */
    val PANEL_GLASS: Int = Color.parseColor("#E6160608")

    /** Arc theme active hai ya nahi (ThemeEngine se). */
    fun isArc(context: Context): Boolean =
        ThemeEngine.currentThemeId(context) == ThemeEngine.THEME_ARC

    /** Aik palette, RoyalTheme.Palette ki shakal mein. */
    fun palette(): RoyalTheme.Palette =
        RoyalTheme.Palette(BG, PANEL, TEXT, TEXT_DIM, RED, RED_BRIGHT)

    /** Sheeshe jesa panel: garam dark fill, diya hua border. */
    fun glassPanel(context: Context, borderColor: Int): GradientDrawable =
        HybridTheme.panel(context, borderColor, "#CC160608")

    /** Opaque panel: glassPanel jesa, poora solid fill. */
    fun solidPanel(context: Context, borderColor: Int): GradientDrawable =
        HybridTheme.panel(context, borderColor, "#FF160608")

    /** Red outline button: dark fill, red border. */
    fun redButton(context: Context): GradientDrawable =
        glassPanel(context, RED)
}
