package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Stage 2 (v0.1.8) Tool registry: brain ke tools, aik jagah se.
 *
 * Har tool: naam, keywords, risk, aur run. AgentLoop pehle rule-based
 * match karta hai (keywords), na mile to LLM TOOL_CALL JSON se tool
 * chunta hai. Unknown tool kabhi nahi chalta, guardrail rok deta hai.
 *
 * Free key-less web layer (koi API key nahi, koi paisa nahi):
 * mosam Open-Meteo se, Wikipedia REST se, search DuckDuckGo html se,
 * khabar NewsEngine (Google News RSS) se. Har web jawab ke saath source
 * ka naam bhi aata hai (citation).
 *
 * Sab tools background thread par chalte hain. Network wale OkHttp async
 * hain. onDone hamesha aik dafa chalta hai, fail ho to ok=false.
 */
object ToolRegistry {

    enum class Risk {
        SAFE,
        NEEDS_CONFIRM
    }

    data class ToolResult(
        val ok: Boolean,
        val text: String,
        val source: String? = null,
        val tool: String
    )

    interface Tool {
        val name: String
        val description: String
        val risk: Risk
        fun matches(lowerText: String): Boolean
        fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        )
    }

    private const val TAG = "RaeesTools"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    val all: List<Tool> = listOf(
        AlarmTool,
        TimerTool,
        TorchTool,
        WifiTool,
        BluetoothTool,
        NewsTool,
        WeatherTool,
        WikiTool,
        SearchTool,
        DateTimeTool,
        ConvertTool,
        CalcTool,
        AppTool,
        MemoryTool
    )

    fun names(): List<String> = all.map { it.name }

    fun find(name: String): Tool? = all.firstOrNull { it.name == name }

    /** Rule-based match: pehla tool jis ke keywords text me hon. */
    fun findTool(text: String): Tool? {
        val lower = text.lowercase().trim()
        return all.firstOrNull { tool ->
            try {
                tool.matches(lower)
            } catch (e: Exception) {
                false
            }
        }
    }

    /** Tool chalao, crash kabhi bahar nahi jata, fail result aata hai. */
    fun execute(
        context: Context,
        toolName: String,
        text: String,
        narrator: TaskNarrator,
        isOnline: Boolean,
        onDone: (ToolResult) -> Unit
    ) {
        val tool = find(toolName)
        if (tool == null) {
            onDone(ToolResult(false, "Ye tool mujhe nahi pata: $toolName", null, toolName))
            return
        }
        try {
            tool.run(context, text, narrator, isOnline, onDone)
        } catch (e: Exception) {
            Log.e(TAG, "Tool $toolName failed: ${e.message}")
            onDone(ToolResult(false, "Tool nahi chal saka: $toolName", null, toolName))
        }
    }

    private fun done(tool: String, ok: Boolean, text: String, source: String? = null) =
        ToolResult(ok, text, source, tool)

    // ---------- Mosam (Open-Meteo, koi key nahi) ----------

    private val cities = mapOf(
        "lahore" to Pair(31.52, 74.36),
        "karachi" to Pair(24.86, 67.01),
        "islamabad" to Pair(33.68, 73.05),
        "rahim yar khan" to Pair(28.42, 70.30),
        "ryk" to Pair(28.42, 70.30),
        "rawalpindi" to Pair(33.60, 73.04),
        "faisalabad" to Pair(31.42, 73.08),
        "multan" to Pair(30.18, 71.47),
        "peshawar" to Pair(34.02, 71.58),
        "quetta" to Pair(30.18, 66.99),
        "murree" to Pair(33.91, 73.39),
        "hyderabad" to Pair(25.40, 68.36),
        "sialkot" to Pair(32.49, 74.53),
        "bahawalpur" to Pair(29.40, 71.68)
    )

    private object WeatherTool : Tool {
        override val name = "weather"
        override val description = "Mosam: aaj, kal ya parson, sheher ke hisab se (Open-Meteo)"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("mausam") || lowerText.contains("mosam") ||
                lowerText.contains("weather")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val lower = text.lowercase()
            var lat = 28.42
            var lon = 70.30
            var cityName = "Rahim Yar Khan"
            for ((city, coords) in cities) {
                if (lower.contains(city)) {
                    lat = coords.first
                    lon = coords.second
                    cityName = city.replaceFirstChar { it.uppercaseChar() }
                    break
                }
            }
            if (!isOnline) {
                onDone(done(name, false, "Mosam ke liye internet chahiye, abhi offline hun", "Open-Meteo"))
                return
            }
            if (lower.contains("kal") || lower.contains("parson")) {
                val dayIndex = if (lower.contains("parson")) 2 else 1
                val dayWord = if (dayIndex == 2) "Parson" else "Kal"
                fetchForecast(lat, lon, dayIndex) { result ->
                    if (result == null) {
                        onDone(done(name, false, "Mosam nahi mil saka, internet check karein", "Open-Meteo"))
                    } else {
                        onDone(done(name, true, "$dayWord $cityName mein $result", "Open-Meteo"))
                    }
                }
                return
            }
            Thread {
                val info = try {
                    OfflineUtils.weatherNow(context, lat, lon)
                } catch (e: Exception) {
                    null
                }
                if (info == null) {
                    onDone(done(name, false, "Mosam nahi mil saka, internet check karein", "Open-Meteo"))
                } else {
                    onDone(done(name, true, "$cityName: ${info.text}", "Open-Meteo"))
                }
            }.start()
        }

        private fun fetchForecast(
            lat: Double,
            lon: Double,
            dayIndex: Int,
            cb: (String?) -> Unit
        ) {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weathercode" +
                "&timezone=Asia%2FKarachi&forecast_days=3"
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cb(null)
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!it.isSuccessful) {
                            cb(null)
                            return
                        }
                        val body = it.body?.string().orEmpty()
                        cb(parseForecast(body, dayIndex))
                    }
                }
            })
        }

        private fun parseForecast(body: String, dayIndex: Int): String? {
            fun array(key: String): List<String>? {
                val m = Regex("\"$key\":\\[([^\\]]+)\\]").find(body) ?: return null
                return m.groupValues[1].split(",").map { s -> s.trim() }
            }
            val max = array("temperature_2m_max") ?: return null
            val min = array("temperature_2m_min") ?: return null
            val rain = array("precipitation_probability_max")
            val codes = array("weathercode")
            if (dayIndex >= max.size || dayIndex >= min.size) return null
            val code = codes?.getOrNull(dayIndex)?.toIntOrNull() ?: -1
            val cond = when (code) {
                0 -> "saaf aasman"
                1, 2, 3 -> "badal hain"
                45, 48 -> "dhund hai"
                51, 53, 55 -> "halki barish"
                61, 63, 65 -> "barish"
                71, 73, 75 -> "baraf"
                95 -> "toofan"
                else -> "mausam maloom"
            }
            val rainText = rain?.getOrNull(dayIndex)?.let { "barish ka chance $it%" } ?: ""
            return "zyada se zyada ${max[dayIndex]} C, kam se kam ${min[dayIndex]} C, $cond" +
                if (rainText.isNotBlank()) ", $rainText" else ""
        }
    }

    // ---------- Wikipedia (REST summary, koi key nahi) ----------

    private object WikiTool : Tool {
        override val name = "wiki"
        override val description = "Wikipedia se kisi cheez ke baare mein maloomat"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("wikipedia") || lowerText.contains("wiki") ||
                lowerText.contains("ke baare mein") || lowerText.contains("ke bare mein")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            if (!isOnline) {
                onDone(done(name, false, "Wikipedia ke liye internet chahiye, abhi offline hun", "Wikipedia"))
                return
            }
            val title = extractTitle(text)
            if (title.isBlank()) {
                onDone(done(name, false, "Kis ke baare mein poochhna hai, naam bolein", "Wikipedia"))
                return
            }
            val url = "https://en.wikipedia.org/api/rest_v1/page/summary/" +
                URLEncoder.encode(title, "UTF-8")
            val req = Request.Builder().url(url)
                .header("User-Agent", "RaeesAssistant/0.1.8 (contact: raees.pheonixshop.store)")
                .get().build()
            httpClient.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    onDone(done(name, false, "Wikipedia nahi khul saka, internet check karein", "Wikipedia"))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!it.isSuccessful) {
                            onDone(done(name, false, "Wikipedia par '$title' nahi mila", "Wikipedia"))
                            return
                        }
                        val body = it.body?.string().orEmpty()
                        try {
                            val json = JSONObject(body)
                            val extract = json.optString("extract", "")
                            val page = json.optJSONObject("content_urls")
                                ?.optJSONObject("desktop")?.optString("page", "")
                            if (extract.isBlank()) {
                                onDone(done(name, false, "Wikipedia par '$title' nahi mila", "Wikipedia"))
                            } else {
                                val short = if (extract.length > 420) extract.substring(0, 420) + "..." else extract
                                onDone(done(name, true, short, page?.ifBlank { "Wikipedia" } ?: "Wikipedia"))
                            }
                        } catch (e: Exception) {
                            onDone(done(name, false, "Wikipedia ka jawab samajh nahi aaya", "Wikipedia"))
                        }
                    }
                }
            })
        }

        private fun extractTitle(text: String): String {
            val stop = setOf(
                "wikipedia", "wiki", "kya", "hai", "ke", "ki", "ka", "ko", "par",
                "baare", "bare", "mein", "batao", "bataein", "kaun", "kahan"
            )
            return text.lowercase()
                .replace(Regex("[^a-z0-9 ]"), " ")
                .split(" ")
                .filter { it.isNotBlank() && it !in stop }
                .joinToString(" ")
                .trim()
        }
    }

    // ---------- Web search (DuckDuckGo html, koi key nahi) ----------

    private object SearchTool : Tool {
        override val name = "search"
        override val description = "Web search: DuckDuckGo se top results, links ke saath"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("search") || lowerText.contains("talaash") ||
                lowerText.contains("dhoondo") || lowerText.contains("google karo")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            if (!isOnline) {
                onDone(done(name, false, "Search ke liye internet chahiye, abhi offline hun", "DuckDuckGo"))
                return
            }
            val query = text.lowercase()
                .replace("search", "").replace("karo", "").replace("talaash", "")
                .replace("dhoondo", "").replace("google", "").trim()
            if (query.isBlank()) {
                onDone(done(name, false, "Kya search karun, wo bolein", "DuckDuckGo"))
                return
            }
            val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                .get().build()
            httpClient.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    onDone(done(name, false, "Search nahi ho saka, internet check karein", "DuckDuckGo"))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!it.isSuccessful) {
                            onDone(done(name, false, "Search nahi ho saka", "DuckDuckGo"))
                            return
                        }
                        val html = it.body?.string().orEmpty()
                        val results = parseResults(html)
                        if (results.isEmpty()) {
                            onDone(done(name, false, "'$query' par kuch nahi mila", "DuckDuckGo"))
                        } else {
                            val textOut = results.joinToString(" ") { (title, link) -> "$title - $link" }
                            onDone(done(name, true, textOut, "DuckDuckGo"))
                        }
                    }
                }
            })
        }

        private fun parseResults(html: String): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            val regex = Regex(
                "<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
                RegexOption.DOT_MATCHES_ALL
            )
            for (m in regex.findAll(html)) {
                if (out.size >= 3) break
                var href = m.groupValues[1]
                if (href.contains("uddg=")) {
                    href = href.substringAfter("uddg=").substringBefore("&")
                    href = try {
                        URLDecoder.decode(href, "UTF-8")
                    } catch (e: Exception) {
                        href
                    }
                }
                val title = m.groupValues[2]
                    .replace(Regex("<[^>]+>"), "").trim()
                if (title.isNotBlank() && href.isNotBlank()) out.add(title to href)
            }
            return out
        }
    }

    // ---------- Khabar (NewsEngine, Google News RSS) ----------

    private object NewsTool : Tool {
        override val name = "news"
        override val description = "Aaj ki bari khabrein (Google News RSS, cache fallback)"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("news") || lowerText.contains("khabar") ||
                lowerText.contains("khabrein")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            NewsEngine.getBriefing(context, isOnline) { result ->
                result.onSuccess { briefing ->
                    onDone(done(name, true, NewsEngine.briefingText(briefing), "Google News RSS"))
                }.onFailure {
                    onDone(done(name, false, "Khabrein nahi mil saki, internet check karein", "Google News RSS"))
                }
            }
        }
    }

    // ---------- Waqt aur tareekh (offline) ----------

    private object DateTimeTool : Tool {
        override val name = "datetime"
        override val description = "Aaj ki tareekh aur abhi ka waqt"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("waqt") || lowerText.contains("time") ||
                lowerText.contains("tareekh") || lowerText.contains("date") ||
                lowerText.contains("aaj ka din")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val now = Calendar.getInstance().time
            val dateStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("en", "PK")).format(now)
            val timeStr = SimpleDateFormat("hh:mm a", Locale("en", "PK")).format(now)
            onDone(done(name, true, "Aaj $dateStr hai, waqt $timeStr hai"))
        }
    }

    // ---------- Hisaab (offline) ----------

    private object CalcTool : Tool {
        override val name = "calc"
        override val description = "Hisaab: jama, tafreeq, zarb, taqseem, feesad"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean {
            if (!lowerText.contains("calculate") && !lowerText.contains("hisab") &&
                !lowerText.contains("hisaab") && !lowerText.contains("jama") &&
                !lowerText.contains("zarb") && !lowerText.contains("taqseem")
            ) {
                // Bare expression bhi: "25 * 4" jesa
                val m = Regex("([0-9.+\\-*/%() ]{3,})").find(lowerText) ?: return false
                val expr = m.groupValues[1].trim()
                return expr.any { it.isDigit() } && expr.any { it in "+-*/%" }
            }
            return true
        }

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val lower = text.lowercase()
            val m = Regex("(?:calculate|hisab|hisaab)?\\s*([0-9.+\\-*/%() ]{3,})").find(lower)
            val expr = m?.groupValues?.get(1)?.trim().orEmpty()
            if (expr.isBlank() || !expr.any { it.isDigit() } || !expr.any { it in "+-*/%" }) {
                onDone(done(name, false, "Hisaab samajh nahi aaya, jaise bolein: 25 * 4"))
                return
            }
            val v = OfflineUtils.calculate(expr)
            if (v == null) {
                onDone(done(name, false, "Ye hisaab nahi ho saka: $expr"))
            } else {
                val nice = if (v == kotlin.math.floor(v)) v.toLong().toString() else String.format("%.2f", v)
                onDone(done(name, true, "$expr = $nice"))
            }
        }
    }

    // ---------- Unit convert (offline) ----------

    private object ConvertTool : Tool {
        override val name = "convert"
        override val description = "Unit badlo: km/miles, kg/pound, Celsius/Fahrenheit"
        override val risk = Risk.SAFE
        private val pattern =
            Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([a-z]+)\\s*(?:in|to|mein|me)\\s*([a-z]+)")

        override fun matches(lowerText: String): Boolean =
            lowerText.contains("convert") || pattern.containsMatchIn(lowerText)

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val m = pattern.find(text.lowercase())
                ?: run {
                    onDone(done(name, false, "Convert samajh nahi aaya, jaise bolein: 10 km in miles"))
                    return
                }
            val value = m.groupValues[1].toDoubleOrNull()
            val from = m.groupValues[2]
            val to = m.groupValues[3]
            if (value == null) {
                onDone(done(name, false, "Convert samajh nahi aaya"))
                return
            }
            val out = OfflineUtils.convert(value, from, to)
            if (out == null) {
                onDone(done(name, false, "$from se $to convert nahi kar sakta"))
            } else {
                val nice = if (out == kotlin.math.floor(out)) out.toLong().toString() else String.format("%.2f", out)
                onDone(done(name, true, "$value $from = $nice $to"))
            }
        }
    }

    // ---------- Torch (offline) ----------

    private object TorchTool : Tool {
        override val name = "torch"
        override val description = "Torch on, off ya toggle karo"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("torch") || lowerText.contains("flash") ||
                lowerText.contains("ٹارچ") || lowerText.contains("batti") ||
                lowerText.contains("light")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val lower = text.lowercase()
            val wantOn = when {
                lower.contains("off") || lower.contains("band") || lower.contains("ٹارچ بند") ||
                    lower.contains("ٹارچ اف") || lower.contains("light off") -> false
                lower.contains("on") || lower.contains("jalao") || lower.contains("ٹارچ جلاو") ||
                    lower.contains("ٹارچ ان") -> true
                else -> !TokenStore.isTorchOn(context)
            }
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull {
                    cm.getCameraCharacteristics(it)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
                if (id == null) {
                    onDone(done(name, false, "Is phone me torch nahi hai"))
                    return
                }
                cm.setTorchMode(id, wantOn)
                TokenStore.setTorchOn(context, wantOn)
                onDone(done(name, true, if (wantOn) "Torch on hai" else "Torch off hai"))
            } catch (e: Exception) {
                onDone(done(name, false, "Torch nahi chal saka"))
            }
        }
    }

    // ---------- Alarm / reminder (offline, AlarmManager) ----------

    private object AlarmTool : Tool {
        override val name = "alarm"
        override val description = "Alarm ya yaad dilae lagao: kal 7 baje yaad dilao"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            // Fix round 2: "hamesha ..." hamesha ka rule hai, aik dafa
            // ka alarm nahi (IntentRouter ka isAlwaysRule bhi yehi
            // karta hai) — is liye brain ke paas jane do, Rulebook
            // wahan rule banata hai. Warna "Hamesha mujhe subah 9
            // baje yaad dilao" alarm ban jata aur rule kabhi na banta.
            !lowerText.trim().startsWith("hamesha") &&
                (lowerText.contains("alarm") || lowerText.contains("الارم") ||
                    lowerText.contains("yaad dila") || lowerText.contains("reminder"))

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_REMINDERS)) {
                onDone(done(name, false, "Reminders band hain, settings se on karein"))
                return
            }
            val lower = text.lowercase()
            val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|subah|sham)?\\s*baje").find(lower)
            if (m == null) {
                onDone(done(name, false, "Waqt samajh nahi aaya, jaise bolein: kal 7 baje yaad dilao"))
                return
            }
            var hour = m.groupValues[1].toIntOrNull() ?: 7
            val minute = m.groupValues[2].toIntOrNull() ?: 0
            val suffix = m.groupValues[3]
            if ((suffix == "pm" || suffix == "sham") && hour < 12) hour += 12
            if ((suffix == "am" || suffix == "subah") && hour == 12) hour = 0
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                if (lower.contains("kal")) add(Calendar.DAY_OF_YEAR, 1)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            val dayWord = if (lower.contains("kal")) "Kal" else "Aaj"
            val timeStr = SimpleDateFormat("hh:mm a", Locale("en", "PK")).format(cal.time)
            ReminderEngine.scheduleReminder(context, cal.timeInMillis, "Yaad dilae", text)
            onDone(done(name, true, "Theek hai, $dayWord $timeStr par yaad dila dunga"))
        }
    }

    // ---------- Timer (offline, AlarmManager) ----------

    private object TimerTool : Tool {
        override val name = "timer"
        override val description = "Timer lagao: 5 minute ka timer"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("timer") || lowerText.contains("countdown")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_REMINDERS)) {
                onDone(done(name, false, "Reminders band hain, settings se on karein"))
                return
            }
            val lower = text.lowercase()
            val m = Regex("(\\d+)\\s*(minute|min|second|sec|ghanta|hour|ghnte)").find(lower)
            val amount = m?.groupValues?.get(1)?.toLongOrNull() ?: 5L
            val unit = m?.groupValues?.get(2).orEmpty()
            val millis = when (unit) {
                "second", "sec" -> amount * 1000L
                "ghanta", "hour", "ghnte" -> amount * 60L * 60L * 1000L
                else -> amount * 60L * 1000L
            }
            val label = when (unit) {
                "second", "sec" -> "$amount second"
                "ghanta", "hour", "ghnte" -> "$amount ghanta"
                else -> "$amount minute"
            }
            ReminderEngine.scheduleReminder(
                context,
                System.currentTimeMillis() + millis,
                "Timer",
                "Timer khatam ho gaya"
            )
            onDone(done(name, true, "$label ka timer lag gaya"))
        }
    }

    // ---------- App kholo (offline) ----------

    private object AppTool : Tool {
        override val name = "app"
        override val description = "App kholo naam se"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.startsWith("kholo") || lowerText.startsWith("open") ||
                lowerText.startsWith("کھولو") || lowerText.contains(" kholo")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val display = text.replace("kholo", "", ignoreCase = true)
                .replace("open", "", ignoreCase = true)
                .replace("کھولو", "").trim()
            val name = normalizeAppText(display)
            if (name.isBlank()) {
                onDone(done(this.name, false, "Kaunsi app kholun, naam bolein"))
                return
            }
            try {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val apps = pm.queryIntentActivities(intent, 0)
                for (info in apps) {
                    val label = info.loadLabel(pm).toString()
                    val normLabel = normalizeAppText(label)
                    if (normLabel.contains(name) || name.contains(normLabel)) {
                        val launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(launch)
                            FolderStore.recordRecent(context, info.activityInfo.packageName)
                            onDone(done(this.name, true, "$label khol diya"))
                            return
                        }
                    }
                }
                onDone(done(this.name, false, "Ye app nahi mili: $display"))
            } catch (e: Exception) {
                onDone(done(this.name, false, "App khol nahi saka"))
            }
        }

        private fun normalizeAppText(s: String): String {
            val stop = setOf(
                "app", "ko", "karo", "kar", "please", "kholo", "open", "کھولو",
                "khol", "kholna", "the", "zara", "mujhe", "chahiye", "bhi"
            )
            return s.lowercase()
                .replace(Regex("[^a-z0-9\u0600-\u06FF ]"), " ")
                .split(" ")
                .filter { it.isNotBlank() && it !in stop }
                .joinToString("")
        }
    }

    // ---------- WiFi (offline, Android 10+ par toggle nahi, panel khulta hai) ----------

    private object WifiTool : Tool {
        override val name = "wifi"
        override val description = "WiFi: connect karo, ya state batao"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean = lowerText.contains("wifi")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val lower = text.lowercase()
            if (lower.contains("connect") || lower.contains("se connect")) {
                val ssid = text
                    .replace("wifi", "", ignoreCase = true)
                    .replace("connect", "", ignoreCase = true)
                    .replace("se", "", ignoreCase = true)
                    .replace("karo", "", ignoreCase = true)
                    .replace("kar", "", ignoreCase = true)
                    .trim()
                WifiHelper.connectToSaved(context, ssid, narrator)
                onDone(done(name, true, "WiFi se connect kar raha hun: $ssid"))
                return
            }
            if (lower.contains("kholo") || lower.contains("open") ||
                lower.contains("on") || lower.contains("off")
            ) {
                WifiHelper.openWifiPanel(context, narrator)
                onDone(done(name, true, "WiFi panel khol diya, wahan se on ya off kar dein"))
                return
            }
            val state = if (WifiHelper.isWifiEnabled(context)) "on hai" else "off hai"
            onDone(done(name, true, "WiFi $state"))
        }
    }

    // ---------- Bluetooth (offline) ----------

    private object BluetoothTool : Tool {
        override val name = "bluetooth"
        override val description = "Bluetooth: paired devices dikhao ya connect karo"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean = lowerText.contains("bluetooth")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            val name = text
                .replace("bluetooth", "", ignoreCase = true)
                .replace("se", "", ignoreCase = true)
                .replace("connect", "", ignoreCase = true)
                .replace("karo", "", ignoreCase = true)
                .replace("kar", "", ignoreCase = true)
                .trim()
            if (name.isBlank()) {
                BluetoothHelper.listPaired(context, narrator)
                onDone(done(this.name, true, "Paired Bluetooth devices dekh raha hun"))
            } else {
                BluetoothHelper.connectToPaired(context, name, narrator)
                onDone(done(this.name, true, "Bluetooth se connect kar raha hun: $name"))
            }
        }
    }

    // ---------- Yaadein (offline, chat history + memory facts, Step 3 se pehle ka basic) ----------

    private object MemoryTool : Tool {
        override val name = "memory"
        override val description = "Yaad karo: pehle ki baaton aur facts me dhoondo"
        override val risk = Risk.SAFE
        override fun matches(lowerText: String): Boolean =
            lowerText.contains("yaad hai") || lowerText.contains("yaad rakho") ||
                lowerText.contains("mera naam") || lowerText.contains("meri ammi") ||
                lowerText.contains("bhool gaye")

        override fun run(
            context: Context,
            text: String,
            narrator: TaskNarrator,
            isOnline: Boolean,
            onDone: (ToolResult) -> Unit
        ) {
            Thread {
                try {
                    // Fix round 2: pehle entity se jawab do (Step 3
                    // design) — shakhs ke sawal par ("Meri Ammi ka
                    // naam kya hai?") entity ke notes mein asal fact
                    // hota hai. Entity na mile to neeche history
                    // fallback chalta hai.
                    val lowerQ = text.lowercase()
                    val isPersonQuestion = listOf(
                        "ammi", "abu", "ami", "bhai", "behen", "dost", "naam"
                    ).any { lowerQ.contains(it) }
                    if (isPersonQuestion) {
                        val entities = try {
                            MemoryStore.recallEntities(context, text, 1)
                        } catch (e: Exception) {
                            emptyList()
                        }
                        val hit = entities.firstOrNull { it.notes.isNotBlank() }
                        if (hit != null) {
                            onDone(done(name, true, "Aap ne bataya tha: ${hit.notes}"))
                            return@Thread
                        }
                    }
                    val stop = setOf(
                        "yaad", "hai", "kya", "mera", "meri", "naam", "batao",
                        "bataein", "kaun", "kahan", "kab", "tha", "thi", "the",
                        "rakho", "bhool", "gaye", "mujhe"
                    )
                    val words = text.lowercase()
                        .replace(Regex("[^a-z0-9 ]"), " ")
                        .split(" ")
                        .filter { it.length > 2 && it !in stop }
                    val db = RaeesDatabase.get(context)
                    var best: String? = null
                    var bestScore = 0
                    for (msg in db.chatDao().recent(50)) {
                        // Fix round 2: apna sawal khud jawab nahi —
                        // history mein sawal bhi hota hai aur tie par
                        // newest-first order usi ko utha leta hai.
                        if (msg.text == text) continue
                        val msgLower = msg.text.lowercase()
                        var score = 0
                        for (w in words) if (msgLower.contains(w)) score++
                        if (score > bestScore) {
                            bestScore = score
                            best = "${msg.who}: ${msg.text}"
                        }
                    }
                    for (fact in db.memoryDao().recent(50)) {
                        val factLower = (fact.key + " " + fact.value).lowercase()
                        var score = 0
                        for (w in words) if (factLower.contains(w)) score++
                        if (score > bestScore) {
                            bestScore = score
                            best = "${fact.key}: ${fact.value}"
                        }
                    }
                    if (bestScore >= 1 && best != null) {
                        onDone(done(name, true, "Yaad hai: $best"))
                    } else {
                        onDone(done(name, true, "Ye baat mujhe yaad nahi hai, bata dein to yaad rakh lunga"))
                    }
                } catch (e: Exception) {
                    onDone(done(name, false, "Yaadein dekh nahi saka"))
                }
            }.start()
        }
    }
}
