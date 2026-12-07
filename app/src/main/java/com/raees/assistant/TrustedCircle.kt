package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 8 (v0.1.9, plan Section 2 G.31, test 63): trusted circle.
 *
 * - Per-contact allowlist, Room mein save hoti hai (trusted_contacts,
 *   DB version 8). Do level hain: Level 1 family (poora bharosa),
 *   Level 2 trusted (aam message par auto reply, sensitive par ruk).
 * - Sensitive lafz tripwire: paisa, wada, payment jesa lafz aaye to
 *   message khud ruk jata hai, auto send nahi hota, Level 1 par aa
 *   jata hai (user khud dekhe aur faisla kare).
 * - Number match aakhri 10 digits se hota hai (+92 ya 0 farq nahi
 *   karta). Notification mein number nahi hota, sirf naam hota hai,
 *   is liye naam se bhi match hota hai (contact ka naam jesa phone
 *   mein save hai).
 * - DB calls background thread par hoti hain (Room main thread par
 *   crash karta hai). In-memory cache chhota sa hai, add/level
 *   badalne par clear hota hai, taake agla faisla taza ho.
 */
object TrustedCircle {

    private const val TAG = "RaeesTrustedCircle"

    const val LEVEL_FAMILY = 1
    const val LEVEL_TRUSTED = 2

    /** Sensitive lafz: in mein se koi bhi aaye to auto send ruk jaye. */
    private val SENSITIVE_WORDS = listOf(
        "paisa", "paise", "payment", "pay karo", "loan", "udhaar",
        "qarz", "wada", "promise", "bank", "account", "pin",
        "password", "otp", "rupees", "rupee", "transfer",
        "bhej do", "send money", "paise bhej", "paisa bhej"
    )

    @Volatile
    private var cache: List<TrustedContactEntity>? = null

    /** Message mein sensitive lafz hai ya nahi. */
    fun containsSensitive(text: String): Boolean {
        val lower = text.lowercase()
        return SENSITIVE_WORDS.any { lower.contains(it) }
    }

    /** Number se sirf digits rakho (space, dash, plus hata do). */
    fun normalize(number: String): String = number.filter { it.isDigit() }

    private fun lastDigits(number: String): String = normalize(number).takeLast(10)

    /** Do numbers aik hi contact hain ya nahi (aakhri 10 digits). */
    fun sameNumber(a: String, b: String): Boolean {
        val da = lastDigits(a)
        val db = lastDigits(b)
        return da.isNotEmpty() && db.isNotEmpty() && da == db
    }

    private fun loadSync(context: Context): List<TrustedContactEntity> {
        cache?.let { return it }
        return try {
            val list = RaeesDatabase.get(context).trustedContactDao().all()
            cache = list
            list
        } catch (e: Exception) {
            Log.d(TAG, "load failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Contact ka level do (1 ya 2), allowlist mein na ho to null.
     * Sirf background thread se call karo (Room main thread par mana hai).
     */
    fun levelFor(context: Context, name: String, number: String): Int? {
        val list = loadSync(context)
        if (number.isNotBlank()) {
            list.firstOrNull { sameNumber(it.number, number) }?.let { return it.level }
        }
        if (name.isNotBlank()) {
            val wanted = name.trim()
            list.firstOrNull { it.name.trim().equals(wanted, ignoreCase = true) }
                ?.let { return it.level }
        }
        return null
    }

    /** Contact jodo (background thread). Pehle se ho to level update karo. */
    fun addContact(
        context: Context,
        name: String,
        number: String,
        level: Int,
        onDone: (Long) -> Unit
    ) {
        Thread {
            val id = try {
                val dao = RaeesDatabase.get(context).trustedContactDao()
                val existing = if (number.isNotBlank()) {
                    dao.all().firstOrNull { sameNumber(it.number, number) }
                } else {
                    null
                }
                if (existing != null) {
                    dao.setLevel(existing.id, level.coerceIn(LEVEL_FAMILY, LEVEL_TRUSTED))
                    Log.d(TAG, "contact level updated id=${existing.id} level=$level")
                    existing.id
                } else {
                    val rowId = dao.insert(
                        TrustedContactEntity(
                            name = name.trim(),
                            number = number.trim(),
                            level = level.coerceIn(LEVEL_FAMILY, LEVEL_TRUSTED),
                            addedAt = System.currentTimeMillis()
                        )
                    )
                    Log.d(TAG, "contact added id=$rowId name=$name level=$level")
                    rowId
                }
            } catch (e: Exception) {
                Log.d(TAG, "add contact failed: ${e.message}")
                -1L
            }
            if (id > 0) cache = null
            onDone(id)
        }.start()
    }

    /** Contact ka level badlo (background thread). */
    fun setLevel(context: Context, id: Long, level: Int, onDone: (Boolean) -> Unit) {
        Thread {
            val ok = try {
                RaeesDatabase.get(context).trustedContactDao()
                    .setLevel(id, level.coerceIn(LEVEL_FAMILY, LEVEL_TRUSTED))
                Log.d(TAG, "level set id=$id level=$level")
                true
            } catch (e: Exception) {
                Log.d(TAG, "set level failed: ${e.message}")
                false
            }
            if (ok) cache = null
            onDone(ok)
        }.start()
    }

    /** Contact hatao (background thread). */
    fun removeContact(context: Context, id: Long, onDone: () -> Unit) {
        Thread {
            try {
                RaeesDatabase.get(context).trustedContactDao().deleteById(id)
                Log.d(TAG, "contact removed id=$id")
            } catch (e: Exception) {
                Log.d(TAG, "remove contact failed: ${e.message}")
            }
            cache = null
            onDone()
        }.start()
    }

    /** Saare contacts (background thread se hi call karo). */
    fun allContacts(context: Context, onResult: (List<TrustedContactEntity>) -> Unit) {
        Thread {
            val list = try {
                RaeesDatabase.get(context).trustedContactDao().all()
            } catch (e: Exception) {
                emptyList()
            }
            onResult(list)
        }.start()
    }

    /** Cache taza karo (add/level ke baad, background thread). */
    fun refreshCache(context: Context) {
        Thread {
            try {
                cache = RaeesDatabase.get(context).trustedContactDao().all()
            } catch (e: Exception) {
            }
        }.start()
    }
}
