package com.raees.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Smart Router (v0.2.0, Realtime Phase 1 extension): Raees ka aik hi
 * faisla karne wala rasta. Junaid ki shikayat thi ke Raees "smart"
 * nahi hai — WiFi on dekh kar online maan leta tha, local kaam bhi
 * server ko bhej deta tha, aur server fail ho to raw error dikha deta
 * tha. Ye router wo teen masle band karta hai:
 *
 * 1. Asli reachability: WiFi on hona = internet nahi, aur internet
 *    on hona = server reachable nahi. Faisla sirf tab ONLINE jab
 *    RaeesApi.healthSync() (chhota GET, 3s timeout) ne asal mein
 *    server ko chhu kar dekha ho. Natija 60 second cache rehta hai,
 *    taake har baat par probe na ho; network tootne par cache fori
 *    saaf ho jata hai.
 * 2. Local-first: offline ho sakne wale kaam (alarm, reminder, app
 *    kholna, brightness, call, torch, waghera) kabhi server/Gemini
 *    ko nahi jate — IntentRouter.route() pehle chalta hai, aur sirf
 *    us ke Brain rasta par hi ye router online/offline chunta hai.
 * 3. Aik rasta, aik fallback: har baat par aik hi BrainPath chunta
 *    hai (LOCAL, ONLINE ya OFFLINE_BRAIN) — kabhi dono aik sath
 *    nahi, kabhi koi rasta nahi. ONLINE fail ho (stream ya legacy)
 *    to caller offline brain par girta hai, timeout ke sath bandha
 *    hua; user ko kabhi raw error (HTTPS/Gemini/HTTP code) nahi
 *    dikhta, sirf Urdu mein saaf notice + offline brain ka jawab.
 *
 * Settings backend bhi yahin hai: Lite mode ka manual switch aur
 * model select frontend se hata diye gaye hain. Brain mode ab auto
 * hai — Qwen model maujood ho to FULL_LLM, na ho to LITE
 * (useFullBrain). Voice model/language ka auto faisla
 * VoiceLanguages.auto* mein hai (speech lang se).
 *
 * Pure logic decidePure()/sanitizeError() mein hai, taake port test
 * bina Android ke usi faisle ko check kar sake. Koi version/DB
 * change nahi, koi naya dependency nahi.
 */
object SmartRouter {

    private const val TAG = "RaeesSmartRouter"

    /** Health probe ka timeout: lamba intezar nahi, 3 second mein faisla. */
    const val PROBE_TIMEOUT_MS = 3000L

    /** Probe natije ki cache: 60 second tak dobara probe nahi. */
    const val CACHE_TTL_MS = 60_000L

    enum class BrainPath {
        LOCAL,
        ONLINE,
        OFFLINE_BRAIN
    }

    enum class BrainMode {
        FULL_LLM,
        LITE
    }

    data class BrainDecision(
        val path: BrainPath,
        val reason: String,
        val serverReachable: Boolean
    )

    @Volatile
    private var cachedReachable: Boolean? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Cache mein taza probe natija ho to wahi, warna null. */
    fun cachedReachable(): Boolean? {
        val cached = cachedReachable ?: return null
        return if (System.currentTimeMillis() - cachedAtMs <= CACHE_TTL_MS) cached else null
    }

    /** Health probe ka natija save karo (MainActivity.checkServerHealth se). */
    fun noteProbeResult(reachable: Boolean) {
        cachedReachable = reachable
        cachedAtMs = System.currentTimeMillis()
        Log.d(TAG, "probe reachable=$reachable")
    }

    /** Network toota: cache fori ghalat na rahe, offline maan lo. */
    fun noteNetworkLost() {
        cachedReachable = false
        cachedAtMs = System.currentTimeMillis()
    }

    /** Network wapas aaya: purana natija na chalao, dobara probe hoga. */
    fun noteNetworkAvailable() {
        cachedReachable = null
    }

    /**
     * Voice/STT rasta ke liye effective online: cache mein server
     * unreachable likha ho to kabhi online na maano, chahe network
     * validated ho. Cache khaali ho to network validated hi behtareen
     * andaza hai (probe background mein chal raha hota hai).
     */
    fun effectiveOnline(networkValidated: Boolean): Boolean {
        if (!networkValidated) return false
        return cachedReachable() ?: true
    }

    /**
     * Pure faisla — koi side effect nahi, port test isi ko mirror karta hai.
     * Order hi sab kuch hai:
     *  1. localHandled -> LOCAL (kabhi online nahi).
     *  2. networkValidated nahi -> OFFLINE_BRAIN (probe bhi nahi).
     *  3. serverReachable == true aur token ho -> ONLINE.
     *  4. Baqi sab (reachable false, probe unknown/timeout, token nahi)
     *     -> OFFLINE_BRAIN. Probe unknown par online andaza nahi lagate.
     */
    fun decidePure(
        localHandled: Boolean,
        networkValidated: Boolean,
        serverReachable: Boolean?,
        hasToken: Boolean
    ): BrainPath {
        return when {
            localHandled -> BrainPath.LOCAL
            !networkValidated -> BrainPath.OFFLINE_BRAIN
            serverReachable == true && hasToken -> BrainPath.ONLINE
            else -> BrainPath.OFFLINE_BRAIN
        }
    }

    /** Faisle ki wajah, log aur test ke liye (user ko nahi dikhti). */
    fun decideReason(
        localHandled: Boolean,
        networkValidated: Boolean,
        serverReachable: Boolean?,
        hasToken: Boolean
    ): String {
        return when {
            localHandled -> "local_first"
            !networkValidated -> "network_not_validated"
            serverReachable == true && hasToken -> "server_reachable"
            serverReachable == false -> "server_unreachable"
            !hasToken -> "no_token"
            else -> "probe_unknown"
        }
    }

    /**
     * Non-local baat ke liye brain rasta chuno. Local kaam yahan tak
     * aate hi nahi (IntentRouter pehle pakarta hai). Callback hamesha
     * main thread par aata hai. Cache taza ho to fori faisla, warna
     * background thread par 3s health probe, phir faisla. Kabhi
     * exception nahi phenkta: probe fail ho to OFFLINE_BRAIN.
     */
    fun decideBrainPath(
        context: Context,
        networkValidated: Boolean,
        onDecision: (BrainDecision) -> Unit
    ) {
        val hasToken = try {
            TokenStore.hasToken(context)
        } catch (e: Exception) {
            false
        }
        if (!networkValidated) {
            onDecision(
                BrainDecision(
                    BrainPath.OFFLINE_BRAIN,
                    decideReason(false, false, null, hasToken),
                    false
                )
            )
            return
        }
        val cached = cachedReachable()
        if (cached != null) {
            val path = decidePure(false, true, cached, hasToken)
            onDecision(
                BrainDecision(path, decideReason(false, true, cached, hasToken), cached)
            )
            return
        }
        Thread {
            val reachable = try {
                RaeesApi.healthSync(TokenStore.getServer(context), PROBE_TIMEOUT_MS)
            } catch (e: Throwable) {
                Log.e(TAG, "probe failed: ${e.message}")
                false
            }
            noteProbeResult(reachable)
            val path = decidePure(false, true, reachable, hasToken)
            val decision = BrainDecision(
                path,
                decideReason(false, true, reachable, hasToken),
                reachable
            )
            mainHandler.post { onDecision(decision) }
        }.start()
    }

    /** IntentRouter ka rasta local hai ya brain: local kabhi online nahi jata. */
    fun isLocalRoute(route: IntentRouter.Route): Boolean {
        return route !is IntentRouter.Route.Brain
    }

    /**
     * Brain mode, auto (settings backend): manual Lite switch hata
     * diya gaya hai. Qwen model maujood ho to FULL_LLM, warna LITE.
     * AgentLoop yahi use karta hai, OfflineBrain.isLiteMode ki manual
     * setting ab brain faisle mein nahi aati.
     */
    fun useFullBrain(context: Context): Boolean {
        return try {
            OfflineBrain.modelExists(context)
        } catch (e: Exception) {
            false
        }
    }

    fun brainMode(context: Context): BrainMode {
        return if (useFullBrain(context)) BrainMode.FULL_LLM else BrainMode.LITE
    }

    /** Settings dialog mein sirf dikhane ke liye (switch nahi, maloomat hai). */
    fun describeAutoDecisions(context: Context): String {
        val brain = if (useFullBrain(context)) "Full brain (Qwen model maujood hai)" else "Lite brain (Qwen model nahi hai)"
        val model = try {
            VoiceLanguages.getOfflineModel(context).displayName
        } catch (e: Exception) {
            "maloom nahi"
        }
        val online = if (cachedReachable() == true) "server reachable hai" else "server check ho raha hai / offline"
        return "Raees khud faisla karta hai: $brain, offline model $model, $online"
    }

    /** User ko dikhane wala Urdu notice: server nahi mila, offline brain se jawab. */
    fun offlineNotice(): String {
        return "Server se rabta nahi ho raha, is liye offline dimagh se jawab de raha hun."
    }

    /** Offline fallback ka saaf Urdu message (VoiceRoute.offlineMessage jesa, aik jagah se). */
    fun offlineMessage(): String {
        return "Internet ya server nahi mil raha, offline mode mein chal raha hun. Simple commands awaz se chalenge."
    }

    /**
     * Raw error ko user ke samne dikhane se pehle saaf karo. Technical
     * lafz, URL, HTTP code ya Gemini/HTTPS zikr ho to poora raw hata
     * kar Urdu notice do. Saaf Urdu/Angrezi jumla ho to wese hi rehne do.
     * Kabhi null ya khaali nahi wapas karta.
     */
    fun sanitizeError(raw: String?): String {
        if (raw.isNullOrBlank()) return offlineNotice()
        val lower = raw.lowercase()
        val technical = listOf(
            "http", "https", "gemini", "ssl", "socket", "timeout",
            "ioexception", "okhttp", "retrofit", "json", "nullpointer",
            "unknownhost", "connectexception", "certificate", "401",
            "403", "404", "500", "502", "503", "server ", "eofexception",
            "stream", "canceled", "cancelled"
        )
        if (technical.any { it in lower }) return offlineNotice()
        val noUrl = raw.replace(Regex("https?://\\S+"), "").trim()
        if (noUrl.isBlank()) return offlineNotice()
        return noUrl
    }
}
