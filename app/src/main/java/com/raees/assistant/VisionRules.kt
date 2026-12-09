package com.raees.assistant

/**
 * Vision v0.2.0 Step 1: Vision ke hard rules (plan Section 7).
 *
 * Ye rules code mein hain, sirf kagaz par nahi:
 * - Camera sirf Vision mode mein on hota hai (VisionActivity
 *   onResume mein bind, onPause mein unbind; background mein
 *   kabhi nahi).
 * - Video kabhi save nahi hoti.
 * - Photo sirf tab save hoti hai jab user kahe (VisionPhoto
 *   savePhotoOnRequest, ya test hook ka savephoto).
 * - Face ka data sirf phone par rehta hai, server par face ya
 *   photo nahi jati bina ijazat ke (Step 1 mein koi upload
 *   hai hi nahi).
 * - Doosre logon ki photo bina ijazat ke pehchan kar naam nahi
 *   batata (Step 1 mein face sirf gin ta hai, naam kisi ka nahi).
 * - Face swap kabhi nahi (standing rule).
 * - Payment ya OTP camera ya photo se kabhi nahi.
 * - Guess nahi karta: samajh na aaye to saaf kehta hai.
 * - Price invent nahi karta (shop copilot Vision, Step 1 mein
 *   koi price nikalta hi nahi).
 *
 * Pure logic hai, koi Android API nahi.
 */
object VisionRules {

    val RULES: List<String> = listOf(
        "Camera sirf Vision mode mein on, background mein kabhi nahi.",
        "Video save nahi hoti.",
        "Photo sirf tab save hoti hai jab user kahe.",
        "Face ka data sirf phone par, server par face ya photo nahi jati bina ijazat ke.",
        "Doosre logon ki photo bina ijazat ke pehchan kar naam nahi batata.",
        "Face swap kabhi nahi.",
        "Payment ya OTP camera ya photo se kabhi nahi.",
        "Guess nahi karta, samajh na aaye to saaf kehta hai.",
        "Price invent nahi karta."
    )

    /** Camera sirf Vision mode (VisionActivity khuli ho) mein on ho sakta hai. */
    fun cameraAllowedHere(inVisionMode: Boolean): Boolean = inVisionMode

    /** Saari rules aik text mein (screen aur hook ke liye). */
    fun rulesText(): String = RULES.joinToString("\n") { "- $it" }

    /** Samajh na aaye to guess nahi, yehi line bolni hai. */
    const val NOT_UNDERSTOOD = "Samajh nahi aaya, dobara dikhao."
}
