package com.raees.assistant

/**
 * Vision v0.2.0 Step 2: scene samajhna (plan function 2).
 *
 * Detected objects, chehre aur OCR text se Urdu mein aik line
 * mein scene batana. Pure rule-based hai, koi Android API nahi —
 * port test mein seedha check hota hai.
 *
 * LiteBrain.reply yahan kyun nahi: us ka knowledge search
 * detection facts par unrelated entry la sakta hai (jaise
 * "kahan" lafz par Makkah wali entry — Step 7 fix round 3 wala
 * lesson), jo guess ban jata. Hard rule kehta hai guess nahi
 * karna, is liye scene line sirf wohi kehti hai jo detector ne
 * asal mein dekha. Brain ka hissa rulebook hai (plan Section 2:
 * OfflineBrain plus memory plus rulebook), aur follow-up sawal
 * Point and Ask (VisionPointAsk) mein jawab dete hain.
 *
 * Format: "Dekha: ghar ki cheez (2), khana (1). 1 chehra dikh
 * raha hai. Likha hai: RAEES 123." Kuch na dikhe to
 * NOT_UNDERSTOOD (guess nahi).
 */
object VisionScene {

    private const val MAX_OBJECTS_SHOWN = 3
    private const val MAX_TEXT_SHOWN = 80

    /**
     * Pure function: objects + faces + text se scene line banao.
     * Koi Android API nahi, koi side effect nahi.
     */
    fun describeLine(
        objects: List<VisionDetector.VisionObject>,
        faces: Int,
        text: String
    ): String {
        val parts = StringBuilder()
        if (objects.isNotEmpty()) {
            val grouped = objects.groupBy { it.labelUrdu }
                .entries
                .sortedByDescending { it.value.size }
                .take(MAX_OBJECTS_SHOWN)
            val labels = grouped.joinToString(", ") { (label, group) ->
                if (group.size > 1) "$label (${group.size})" else label
            }
            parts.append("Dekha: ").append(labels).append(". ")
        }
        if (faces > 0) {
            if (faces == 1) {
                parts.append("1 chehra dikh raha hai. ")
            } else {
                parts.append("$faces chehre dikh rahe hain. ")
            }
        }
        val cleanText = text.trim()
        if (cleanText.isNotBlank()) {
            parts.append("Likha hai: ").append(cleanText.take(MAX_TEXT_SHOWN)).append(".")
        }
        val line = parts.toString().trim()
        return line.ifBlank { VisionRules.NOT_UNDERSTOOD }
    }

    /** VisionResult se scene line (wahi pure logic). */
    fun describe(result: VisionDetector.VisionResult): String {
        if (!result.ran) return VisionRules.NOT_UNDERSTOOD
        return describeLine(result.objects, result.faces, result.text)
    }

    /** Mic / voice ke liye bolne wali line (scene line hi). */
    fun spokenLine(result: VisionDetector.VisionResult): String = describe(result)
}
