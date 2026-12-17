package com.raees.assistant

import android.content.Context
import android.graphics.drawable.GradientDrawable

/**
 * HUD/chat screen ka Hybrid style (Step 2, v0.1.9, mockup 12).
 *
 * Chat mockup jesa: user ka bubble cyan border, Raees ka bubble
 * gold border, sheeshe jese panels. "Aap" ka label cyan, Raees ka
 * label gold (agar emotion ka rang ho to wahi, pehle jesa).
 * MainActivity.addChatMessage sirf yahan se rang aur bubble leti
 * hai, baaki chat logic wesa hi hai.
 */
object HybridChatStyle {

    /** Message ka bubble: user cyan, Raees gold. Royal mein dono gold
     *  (user halka gold, Raees gehra gold) — aik hi colour scheme. */
    fun bubbleFor(context: Context, who: String): GradientDrawable {
        val palette = RoyalTheme.palette(context)
        return if (who == "Aap") {
            if (RoyalTheme.isStyled(context)) {
                RoyalTheme.glassPanel(context, palette.accent2)
            } else {
                HybridTheme.userBubble(context)
            }
        } else {
            if (RoyalTheme.isStyled(context)) {
                RoyalTheme.glassPanel(context, palette.accent)
            } else {
                HybridTheme.raeesBubble(context)
            }
        }
    }

    /** "who" label ka rang: Aap cyan, Raees gold, emotion ho to us ka rang.
     *  Royal mein Aap halka gold, Raees gold. */
    fun whoColor(context: Context, who: String, emotion: EmotionEngine.Emotion?): Int {
        return when {
            who == "Aap" -> if (RoyalTheme.isStyled(context)) {
                RoyalTheme.palette(context).accent2
            } else {
                HybridTheme.CYAN
            }
            emotion != null -> emotion.color
            RoyalTheme.isStyled(context) -> RoyalTheme.palette(context).accent
            else -> HybridTheme.GOLD
        }
    }
}
