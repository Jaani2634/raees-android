package com.raees.assistant

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Raees v7.1 offline utilities (pure Kotlin, koi library nahi).
 *
 * Install ke sath bundled hain, bina internet ke kaam karte hain:
 * unit conversion, BMI, calculator, QR payload + QR matrix, date/time.
 * Weather sirf online chalta hai (Open-Meteo, koi key nahi), offline
 * ho to saaf bataya jata hai.
 */
object OfflineUtils {

    // ---------- Unit conversion ----------
    // returns converted value ya null agar unit na pehchana jaye
    fun convert(value: Double, from: String, to: String): Double? {
        val f = from.lowercase().trim()
        val t = to.lowercase().trim()
        if (f == t) return value
        val table = mapOf(
            Pair("km", "miles") to 0.621371,
            Pair("miles", "km") to 1.60934,
            Pair("meter", "feet") to 3.28084,
            Pair("feet", "meter") to 0.3048,
            Pair("metre", "feet") to 3.28084,
            Pair("feet", "metre") to 0.3048,
            Pair("cm", "inch") to 0.393701,
            Pair("inch", "cm") to 2.54,
            Pair("kg", "pound") to 2.20462,
            Pair("pound", "kg") to 0.453592,
            Pair("kg", "gram") to 1000.0,
            Pair("gram", "kg") to 0.001,
            Pair("litre", "gallon") to 0.264172,
            Pair("gallon", "litre") to 3.78541,
            Pair("liter", "gallon") to 0.264172,
            Pair("gallon", "liter") to 3.78541
        )
        table[Pair(f, t)]?.let { return value * it }
        if ((f == "celsius" || f == "c") && (t == "fahrenheit" || t == "f")) {
            return value * 9.0 / 5.0 + 32.0
        }
        if ((f == "fahrenheit" || f == "f") && (t == "celsius" || t == "c")) {
            return (value - 32.0) * 5.0 / 9.0
        }
        return null
    }

    // ---------- BMI ----------
    // weight kg, height cm. Returns (bmi, category Roman Urdu me)
    fun bmi(weightKg: Double, heightCm: Double): Pair<Double, String>? {
        if (weightKg <= 0 || heightCm <= 0) return null
        val h = heightCm / 100.0
        val value = weightKg / (h * h)
        val cat = when {
            value < 18.5 -> "Underweight (kam wazan)"
            value < 25.0 -> "Normal (theek wazan)"
            value < 30.0 -> "Overweight (zyada wazan)"
            else -> "Obese (bohat zyada wazan)"
        }
        return Pair(value, cat)
    }

    // ---------- Calculator ----------
    // Safe expression evaluator: + - * / % ( ) aur decimal numbers.
    // Koi eval nahi, recursive descent parser hai.
    fun calculate(expr: String): Double? {
        return try {
            val p = ExprParser(expr)
            val v = p.parse()
            if (p.atEnd() && v.isFinite()) v else null
        } catch (e: Exception) {
            null
        }
    }

    private class ExprParser(private val s: String) {
        private var pos = 0
        fun atEnd(): Boolean {
            skipWs()
            return pos >= s.length
        }
        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
        fun parse(): Double {
            val v = parseAdd()
            skipWs()
            return v
        }
        private fun parseAdd(): Double {
            var v = parseMul()
            while (true) {
                skipWs()
                when {
                    pos < s.length && s[pos] == '+' -> { pos++; v += parseMul() }
                    pos < s.length && s[pos] == '-' -> { pos++; v -= parseMul() }
                    else -> return v
                }
            }
        }
        private fun parseMul(): Double {
            var v = parseUnary()
            while (true) {
                skipWs()
                when {
                    pos < s.length && s[pos] == '*' -> { pos++; v *= parseUnary() }
                    pos < s.length && s[pos] == '/' -> {
                        pos++
                        val d = parseUnary()
                        if (d == 0.0) throw ArithmeticException("divide by zero")
                        v /= d
                    }
                    pos < s.length && s[pos] == '%' -> { pos++; v %= parseUnary() }
                    else -> return v
                }
            }
        }
        private fun parseUnary(): Double {
            skipWs()
            if (pos < s.length && s[pos] == '-') { pos++; return -parseUnary() }
            if (pos < s.length && s[pos] == '+') { pos++; return parseUnary() }
            return parsePrimary()
        }
        private fun parsePrimary(): Double {
            skipWs()
            if (pos < s.length && s[pos] == '(') {
                pos++
                val v = parseAdd()
                skipWs()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("bracket band nahi hua")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("number nahi mila")
            return s.substring(start, pos).toDouble()
        }
    }

    // ---------- QR payloads ----------
    // QR text payloads banata hai (WiFi, URL, vCard, plain text).
    // Matrix QrEncoder.makeQr se banti hai, jo OpenCV se validate hui hai.
    fun wifiQrPayload(ssid: String, password: String, auth: String = "WPA"): String {
        val a = auth.uppercase().takeIf { it in listOf("WPA", "WEP", "NOPASS") } ?: "WPA"
        fun esc(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        return "WIFI:T:$a;S:${esc(ssid)};P:${esc(password)};;"
    }

    fun vcardPayload(name: String, phone: String, email: String = ""): String {
        val sb = StringBuilder("BEGIN:VCARD\nVERSION:3.0\nFN:")
        sb.append(name).append("\nTEL:").append(phone).append("\n")
        if (email.isNotBlank()) sb.append("EMAIL:").append(email).append("\n")
        sb.append("END:VCARD")
        return sb.toString()
    }

    fun qrMatrixFor(payload: String): Array<BooleanArray>? {
        return QrEncoder.makeQr(payload)
    }

    // ---------- Weather (online only, Open-Meteo, koi key nahi) ----------
    // WeatherInfo: text + WMO weather code (launcher icon ke liye).
    data class WeatherInfo(val text: String, val code: Int)

    fun weatherNow(context: Context, lat: Double = 28.42, lon: Double = 70.30): WeatherInfo? {
        return try {
            val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=Asia%2FKarachi")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.requestMethod = "GET"
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val temp = Regex("\"temperature_2m\":(-?[0-9.]+)").find(body)?.groupValues?.get(1)
                ?: return null
            val hum = Regex("\"relative_humidity_2m\":([0-9.]+)").find(body)?.groupValues?.get(1) ?: "?"
            val wind = Regex("\"wind_speed_10m\":([0-9.]+)").find(body)?.groupValues?.get(1) ?: "?"
            val code = Regex("\"weather_code\":([0-9]+)").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: -1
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
            WeatherInfo("Abhi $temp C, $cond, nami $hum%, hawa $wind km/h (Open-Meteo, online)", code)
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Knowledge packs (bundled assets) ----------
    // assets/knowledge_packs/*.json se entries lo, bina download ke.
    data class KnowledgeEntry(val topic: String, val keywords: String, val answer: String)

    fun loadBundledKnowledge(context: Context): Map<String, List<KnowledgeEntry>> {
        val out = HashMap<String, List<KnowledgeEntry>>()
        val files = mapOf(
            "pakistan_gk" to "Pakistan GK",
            "islamic" to "Islamic",
            "health" to "Health",
            "tech" to "Tech"
        )
        for ((id, _) in files) {
            try {
                val text = context.assets.open("knowledge_packs/$id.json")
                    .bufferedReader().use { it.readText() }
                val entries = ArrayList<KnowledgeEntry>()
                val obj = org.json.JSONObject(text)
                val arr = obj.optJSONArray("entries") ?: continue
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    entries.add(KnowledgeEntry(
                        e.optString("topic"),
                        e.optString("keywords"),
                        e.optString("answer")))
                }
                out[id] = entries
            } catch (e: Exception) {
                // pack na mile to skip, app nahi rukti
            }
        }
        return out
    }

    fun searchBundledKnowledge(context: Context, query: String): String? {
        val q = query.lowercase()
        var best: KnowledgeEntry? = null
        var bestScore = 0
        for ((_, entries) in loadBundledKnowledge(context)) {
            for (e in entries) {
                val keys = (e.topic + " " + e.keywords).lowercase().split(" ")
                var score = 0
                for (w in q.split(" ")) {
                    if (w.length > 2 && keys.contains(w)) score++
                }
                if (score > bestScore) {
                    bestScore = score
                    best = e
                }
            }
        }
        return if (bestScore >= 1) best?.answer else null
    }
}
