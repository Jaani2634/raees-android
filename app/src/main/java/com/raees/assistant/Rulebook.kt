package com.raees.assistant

import android.content.Context

/**
 * Stage 2 Step 3 (v0.1.8): Seekhne ka rulebook.
 *
 * User correct kare to Raees poochhe "is ko yaad rakhun?" Haan ho
 * to rulebook mein save ho. Waqt ke sath personal rulebook banta
 * hai, har naye user ke liye khaali shuru hota hai.
 *
 * Usool (routine research section 2 aur 5 se):
 * - Aik signal se rule nahi banta, kam se kam 2-3 dafa wahi
 *   signal aaye to rule bane. Sirf aik signal foran rule banta
 *   hai: user ne saaf kaha "hamesha aisa karo" ya "kabhi aisa
 *   mat karo" (addDirectRule).
 * - Naya rule pehle sirf suggest kare (Level 0), khud action
 *   na kare. Autonomy earned hoti hai: 3 approvals par Level 1.
 *   Level 2 aur 3 kabhi khud nahi barhte, sirf user ke kahe par.
 * - Har rule par source likha hota hai (kis signal se bana).
 * - 30 din istemal na ho to rule suspended ho jata hai, user se
 *   poochha jata hai ke abhi bhi chahiye ya nahi.
 * - OTP/password/bank wali baat kabhi rule nahi banti.
 * - Cool-down: aik ghante mein 3 reject aayein to naya rule
 *   nahi banta (gusse wala session).
 * - Revert: "ye mat seekho" se aakhri rule delete, "bhool jao
 *   X" se aik topic ka sab kuch delete (MemoryStore dekho).
 *
 * Saare calls synchronous hain: hamesha background thread se
 * call karo.
 */
object Rulebook {

    const val KIND_ALWAYS = "always"
    const val KIND_NEVER = "never"
    const val KIND_PREFERENCE = "preference"

    const val STATUS_PENDING = "pending"
    const val STATUS_ACTIVE = "active"
    const val STATUS_SUSPENDED = "suspended"
    const val STATUS_REJECTED = "rejected"
    const val STATUS_SUPERSEDED = "superseded"

    private const val STALE_DAYS_MS = 30L * 86_400_000L
    private const val ANSWER_WINDOW_MS = 10L * 60_000L

    private val approvalWords = listOf(
        "haan", "ji haan", "ji", "yes", "theek hai", "rakh lo",
        "yaad rakh lo", "save karo", "save kar lo", "bilkul", "ok"
    )

    private val rejectionWords = listOf(
        "nahi", "nahi chahiye", "mat rakho", "nahi rakhna",
        "rehne do", "rehnay do", "no"
    )

    /** User ka jawab "haan" hai ya nahi (pending rule ke liye). */
    fun isApproval(text: String): Boolean {
        val t = text.lowercase().trim()
        return approvalWords.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") }
    }

    /** User ka jawab "nahi" hai ya nahi (pending rule ke liye). */
    fun isRejection(text: String): Boolean {
        val t = text.lowercase().trim()
        return rejectionWords.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") }
    }

    /**
     * Rule propose karo (pending): user se "yaad rakhun?" ka jawab
     * baqi hai. Secret, duplicate ya cool-down ho to -1.
     */
    fun proposeRule(context: Context, text: String, kind: String, source: String): Long {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return -1L
        if (LearningLog.looksLikeSecret(clean)) return -1L
        if (LearningLog.isCoolingDown(context)) return -1L
        return try {
            val db = RaeesDatabase.get(context)
            if (db.ruleDao().byText(clean) != null) return -1L
            val now = System.currentTimeMillis()
            db.ruleDao().insert(
                RuleEntity(
                    text = clean,
                    kind = kind,
                    source = source,
                    confidence = 0.5f,
                    level = 0,
                    status = STATUS_PENDING,
                    approvals = 0,
                    created = now,
                    lastUsed = now,
                    version = 1
                )
            )
        } catch (e: Exception) {
            -1L
        }
    }

    /**
     * User ne saaf kaha "hamesha aisa karo" ya "kabhi aisa mat
     * karo": rule foran active banta hai, source likha jata hai.
     */
    fun addDirectRule(context: Context, text: String, kind: String): Long {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return -1L
        if (LearningLog.looksLikeSecret(clean)) return -1L
        return try {
            val db = RaeesDatabase.get(context)
            val existing = db.ruleDao().byText(clean)
            if (existing != null) {
                if (existing.status == STATUS_ACTIVE) return existing.id
                db.ruleDao().update(existing.copy(status = STATUS_ACTIVE, confidence = 0.9f))
                return existing.id
            }
            val now = System.currentTimeMillis()
            db.ruleDao().insert(
                RuleEntity(
                    text = clean,
                    kind = kind,
                    source = "user ne khud kaha",
                    confidence = 0.9f,
                    level = 0,
                    status = STATUS_ACTIVE,
                    approvals = 0,
                    created = now,
                    lastUsed = now,
                    version = 1
                )
            )
        } catch (e: Exception) {
            -1L
        }
    }

    /** Pending rule approve karo (user ne "haan" kaha). */
    fun approveRule(context: Context, id: Long): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val rule = db.ruleDao().byId(id) ?: return false
            db.ruleDao().update(
                rule.copy(status = STATUS_ACTIVE, confidence = 0.8f, lastUsed = System.currentTimeMillis())
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Aakhri pending rule approve karo (user ne "haan" kaha). */
    fun approveLatestPending(context: Context): RuleEntity? {
        return try {
            val db = RaeesDatabase.get(context)
            val pending = db.ruleDao().pending().firstOrNull() ?: return null
            if (approveRule(context, pending.id)) pending.copy(status = STATUS_ACTIVE) else null
        } catch (e: Exception) {
            null
        }
    }

    /** Pending rule reject karo (user ne "nahi" kaha). */
    fun rejectLatestPending(context: Context): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val pending = db.ruleDao().pending().firstOrNull() ?: return false
            db.ruleDao().update(pending.copy(status = STATUS_REJECTED))
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Koi pending rule hai jis ka jawab abhi baqi hai (10 min ke andar). */
    fun awaitingAnswer(context: Context): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val pending = db.ruleDao().pending().firstOrNull() ?: return false
            System.currentTimeMillis() - pending.created < ANSWER_WINDOW_MS
        } catch (e: Exception) {
            false
        }
    }

    fun listActiveRules(context: Context): List<RuleEntity> {
        return try {
            RaeesDatabase.get(context).ruleDao().active()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun listPendingRules(context: Context): List<RuleEntity> {
        return try {
            RaeesDatabase.get(context).ruleDao().pending()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * System prompt ke liye active rules ka text (max 10).
     * Sirf active rules aate hain, pending nahi — pending rule
     * pehle sirf suggest hota hai (Level 0).
     */
    fun promptRules(context: Context): String {
        val rules = listActiveRules(context).take(10)
        if (rules.isEmpty()) return ""
        val sb = StringBuilder("User ke rules (in ko follow karo):\n")
        for (rule in rules) {
            val word = when (rule.kind) {
                KIND_ALWAYS -> "Hamesha"
                KIND_NEVER -> "Kabhi nahi"
                else -> "Pasand"
            }
            sb.append("- $word: ${rule.text}\n")
        }
        return sb.toString().trim()
    }

    /**
     * Rule istemal hua: aakhri istemal update karo, approvals
     * barhao. 3 approvals par Level 0 se Level 1 (poochh kar
     * karo). Level 2 aur 3 kabhi khud nahi barhte.
     */
    fun markUsed(context: Context, id: Long) {
        try {
            val db = RaeesDatabase.get(context)
            val rule = db.ruleDao().byId(id) ?: return
            val approvals = rule.approvals + 1
            val level = if (rule.level == 0 && approvals >= 3) 1 else rule.level
            db.ruleDao().update(
                rule.copy(lastUsed = System.currentTimeMillis(), approvals = approvals, level = level)
            )
        } catch (e: Exception) {
        }
    }

    /** Level sirf user ke kahe par badlega (UI ya command se). */
    fun setLevel(context: Context, id: Long, level: Int): Boolean {
        if (level < 0 || level > 3) return false
        return try {
            val db = RaeesDatabase.get(context)
            val rule = db.ruleDao().byId(id) ?: return false
            db.ruleDao().update(rule.copy(level = level))
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 30 din istemal na hone wale active rules ko suspended karo.
     * Wapas aane wali list user ko dikhayi jati hai ("ye rule
     * abhi bhi chahiye ya nahi?").
     */
    fun expireStaleRules(context: Context): List<RuleEntity> {
        return try {
            val db = RaeesDatabase.get(context)
            val before = System.currentTimeMillis() - STALE_DAYS_MS
            val stale = db.ruleDao().staleActive(before)
            for (rule in stale) {
                db.ruleDao().update(rule.copy(status = STATUS_SUSPENDED))
            }
            stale
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Rule ka text badlo: purana version superseded rakho, naya
     * version banao (versioning, taake pehle wala wapas aa sake).
     */
    fun updateRuleText(context: Context, id: Long, newText: String): Long {
        val clean = newText.trim().take(200)
        if (clean.isEmpty()) return -1L
        if (LearningLog.looksLikeSecret(clean)) return -1L
        return try {
            val db = RaeesDatabase.get(context)
            val old = db.ruleDao().byId(id) ?: return -1L
            db.ruleDao().update(old.copy(status = STATUS_SUPERSEDED))
            val now = System.currentTimeMillis()
            db.ruleDao().insert(
                old.copy(
                    id = 0, text = clean, status = STATUS_ACTIVE,
                    created = now, lastUsed = now, version = old.version + 1
                )
            )
        } catch (e: Exception) {
            -1L
        }
    }

    /** Aakhri seekha hua rule delete karo ("ye mat seekho"). */
    fun forgetLast(context: Context): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val last = db.ruleDao().recent(1).firstOrNull() ?: return false
            db.ruleDao().deleteById(last.id)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Repeat signals se rule banao: pichle 7 din mein jo context
     * 3 ya zyada dafa aaya, us se pending rule banao. Pehli dafa
     * sirf note likha jata hai, rule 2-3 dafa ke baad banta hai.
     */
    fun promoteFromSignals(context: Context): List<Long> {
        val made = mutableListOf<Long>()
        if (LearningLog.isCoolingDown(context)) return made
        return try {
            val db = RaeesDatabase.get(context)
            val repeated = db.learningDao().repeatedContexts(
                System.currentTimeMillis() - 7 * 86_400_000L, 3
            )
            for (item in repeated) {
                val text = item.context.trim()
                if (text.isEmpty()) continue
                if (db.ruleDao().byText(text) != null) continue
                val id = proposeRule(context, text, KIND_PREFERENCE, "3 dafa wahi signal")
                if (id > 0) made.add(id)
            }
            made
        } catch (e: Exception) {
            made
        }
    }

    /**
     * User ki baat mein correction pehchano: "hamesha ... karo",
     * "kabhi ... mat karo", "yaad rakhna ...", "mujhe ... pasand
     * hai". Wapas: (kind, rule text) ya null.
     */
    fun parseCorrection(text: String): Pair<String, String>? {
        val lower = text.lowercase().trim()
        if (lower.isEmpty()) return null
        if (LearningLog.looksLikeSecret(lower)) return null
        // Step 7: "Hamesha mujhe subah 9 baje yaad dilao" — hamesha ka
        // reminder rule hai, aik dafa ka to-do nahi. Purana alwaysMatch
        // regex "karo/karna" par khatam hone wali baat mangta hai, is
        // liye "yaad dilao" par khatam hone wali baat pakri hi nahi
        // jati thi. Rule text mein "hamesha" nahi, sirf kaam rehta hai.
        if (lower.startsWith("hamesha") && lower.contains("yaad dila")) {
            val rule = lower.removePrefix("hamesha").trim().trimEnd('.', '!', '?').trim()
            if (rule.length > 2) return Pair(KIND_ALWAYS, rule)
        }
        val alwaysMatch = Regex("hamesha\\s+(.+?)(?:\\s+karo|\\s+karna|\\s+karo\\s*)$").find(lower)
        if (alwaysMatch != null) {
            val rule = alwaysMatch.groupValues[1].trim()
            if (rule.length > 2) return Pair(KIND_ALWAYS, rule)
        }
        val neverMatch = Regex("kabhi\\s+(.+?)\\s+(mat\\s+karo|na\\s+karo|mat\\s+karna)$").find(lower)
        if (neverMatch != null) {
            val rule = neverMatch.groupValues[1].trim()
            if (rule.length > 2) return Pair(KIND_NEVER, rule)
        }
        val rememberMatch = Regex("yaad\\s+rakh(?:na|o)?\\s+(?:ke\\s+)?(.+)").find(lower)
        if (rememberMatch != null) {
            val rule = rememberMatch.groupValues[1].trim()
            if (rule.length > 2) return Pair(KIND_PREFERENCE, rule)
        }
        val likeMatch = Regex("mujhe\\s+(.+)\\s+pasand\\s+(hai|hain)").find(lower)
        if (likeMatch != null) {
            val rule = likeMatch.groupValues[1].trim()
            if (rule.length > 2) return Pair(KIND_PREFERENCE, "mujhe $rule pasand hai")
        }
        return null
    }
}
