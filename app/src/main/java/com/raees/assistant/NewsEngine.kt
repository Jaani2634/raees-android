package com.raees.assistant

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * News briefing: aaj ki sab se bari khabrein, local aur international.
 *
 * Online: Google News RSS se fresh khabrein fetch hoti hain (Pakistan top
 * stories + Pakistan search), phir Room me cache ho jati hain.
 * Offline: cached khabrein sunayi jati hain aur saaf kaha jata hai ke ye
 * purani hain, kis din ki hain. Cache khali ho to saaf kaha jata hai ke
 * khabrein nahi mil sakti.
 *
 * Google News RSS ek public feed hai, is ke liye koi key nahi chahiye.
 */
object NewsEngine {

    data class Briefing(
        val items: List<String>,
        val fresh: Boolean,
        val fetchedAt: Long
    )

    /** NEWS hub (Step 2, v0.1.9): aik khabar, link aur waqt ke sath. */
    data class NewsHeadline(
        val title: String,
        val url: String,
        val source: String,
        val time: String
    )

    const val TAB_TOP = "top"
    const val TAB_TECH = "technology"
    const val TAB_BUSINESS = "business"
    const val REGION_PAKISTAN = "pk"
    const val REGION_WORLD = "world"

    private const val TOP_STORIES_URL =
        "https://news.google.com/rss?hl=en-PK&gl=PK&ceid=PK:en"
    private const val PAKISTAN_URL =
        "https://news.google.com/rss/search?q=Pakistan&hl=en-PK&gl=PK&ceid=PK:en"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun getBriefing(context: Context, online: Boolean, cb: (Result<Briefing>) -> Unit) {
        if (!online) {
            val cached = readCache(context)
            if (cached.isEmpty()) {
                cb(Result.failure(IOException("Offline ho aur cached khabrein bhi nahi hain")))
            } else {
                val whenFetched = cached.firstOrNull()?.fetchedAt ?: 0L
                cb(Result.success(Briefing(cached.map { it.title }, fresh = false, fetchedAt = whenFetched)))
            }
            return
        }
        fetchFeed(TOP_STORIES_URL) { topResult ->
            topResult.onSuccess { top ->
                fetchFeed(PAKISTAN_URL) { pkResult ->
                    val local = pkResult.getOrElse { emptyList() }
                    val combined = (top.take(3) + local.take(2)).distinct()
                    if (combined.isEmpty()) {
                        val cached = readCache(context)
                        if (cached.isEmpty()) {
                            cb(Result.failure(IOException("Khabrein nahi mil saki")))
                        } else {
                            cb(Result.success(Briefing(cached.map { it.title }, fresh = false, fetchedAt = cached.first().fetchedAt)))
                        }
                        return@fetchFeed
                    }
                    saveCache(context, combined)
                    cb(Result.success(Briefing(combined, fresh = true, fetchedAt = System.currentTimeMillis())))
                }
            }.onFailure {
                val cached = readCache(context)
                if (cached.isEmpty()) {
                    cb(Result.failure(IOException("Khabrein nahi mil saki")))
                } else {
                    cb(Result.success(Briefing(cached.map { it.title }, fresh = false, fetchedAt = cached.first().fetchedAt)))
                }
            }
        }
    }

    /**
     * NEWS hub ke liye aik tab ki khabrein: tab + region ke hisaab se
     * Google News RSS feed. Callback: (headlines, usedCache, staleAt).
     * Fresh mil jayein to wahi, warna cache se titles aur un ki tareekh
     * (staleAt) taake hub upar likh sake ke ye purana cache hai.
     * Cache khali ho to khaali list, kabhi crash nahi.
     */
    fun getTabHeadlines(
        context: Context,
        tab: String,
        region: String,
        online: Boolean,
        cb: (List<NewsHeadline>, Boolean, String?) -> Unit
    ) {
        if (!online) {
            cb(cachedHeadlines(context), true, cachedStaleAt(context))
            return
        }
        fetchItems(tabUrl(tab, region)) { result ->
            result.onSuccess { items ->
                if (items.isEmpty()) {
                    cb(cachedHeadlines(context), true, cachedStaleAt(context))
                } else {
                    saveCache(context, items.map { it.title })
                    cb(items, false, null)
                }
            }.onFailure {
                cb(cachedHeadlines(context), true, cachedStaleAt(context))
            }
        }
    }

    private fun tabUrl(tab: String, region: String): String {
        val lang = if (region == REGION_PAKISTAN) {
            "hl=en-PK&gl=PK&ceid=PK:en"
        } else {
            "hl=en-US&gl=US&ceid=US:en"
        }
        return when (tab) {
            TAB_TECH -> "https://news.google.com/rss/search?q=technology&$lang"
            TAB_BUSINESS -> "https://news.google.com/rss/search?q=business&$lang"
            else -> "https://news.google.com/rss?$lang"
        }
    }

    private fun cachedHeadlines(context: Context): List<NewsHeadline> {
        val cached = readCache(context)
        val dateStr = cachedStaleAt(context) ?: ""
        return cached.map {
            NewsHeadline(title = it.title, url = "", source = "Cache", time = dateStr)
        }
    }

    private fun cachedStaleAt(context: Context): String? {
        val cached = readCache(context)
        if (cached.isEmpty()) return null
        return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("en", "PK"))
            .format(java.util.Date(cached.first().fetchedAt))
    }

    private fun fetchItems(url: String, cb: (Result<List<NewsHeadline>>) -> Unit) {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("News ${it.code}")))
                        return
                    }
                    val xml = it.body?.string().orEmpty()
                    cb(Result.success(parseRssItems(xml)))
                }
            }
        })
    }

    /** RSS XML se khabrein nikalta hai: title, link, source, pubDate. */
    fun parseRssItems(xml: String): List<NewsHeadline> {
        val items = mutableListOf<NewsHeadline>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var inItem = false
            var title = ""
            var link = ""
            var source = ""
            var time = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && items.size < 10) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            inItem = true
                            title = ""
                            link = ""
                            source = ""
                            time = ""
                        }
                        "title" -> if (inItem) title = parser.nextText()?.trim().orEmpty()
                        "link" -> if (inItem) link = parser.nextText()?.trim().orEmpty()
                        "source" -> if (inItem) source = parser.nextText()?.trim().orEmpty()
                        "pubDate" -> if (inItem) time = parser.nextText()?.trim().orEmpty()
                    }
                }
                if (event == XmlPullParser.END_TAG && parser.name == "item") {
                    inItem = false
                    if (title.isNotBlank()) {
                        items.add(
                            NewsHeadline(
                                title = title,
                                url = link,
                                source = source.ifBlank { "Google News" },
                                time = time
                            )
                        )
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // Kharab XML ho to jo mila wo wapas, crash nahi.
        }
        return items
    }

    /** Briefing ko bolne laiq text me badalta hai, purani ho to saaf batata hai. */
    fun briefingText(briefing: Briefing): String {        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("en", "PK"))
            .format(java.util.Date(briefing.fetchedAt))
        val head = if (briefing.fresh) {
            "Aaj ki bari khabrein: "
        } else {
            "Ye purani khabar hai, $dateStr ki hai. Internet nahi hai, is liye cached khabrein suna raha hun: "
        }
        val body = briefing.items.take(5).mapIndexed { i, t -> "${i + 1}. $t" }.joinToString(" ")
        return head + body
    }

    private fun fetchFeed(url: String, cb: (Result<List<String>>) -> Unit) {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("News ${it.code}")))
                        return
                    }
                    val xml = it.body?.string().orEmpty()
                    cb(Result.success(parseRssTitles(xml)))
                }
            }
        })
    }

    /** RSS XML se item titles nikalta hai, channel title nahi. */
    fun parseRssTitles(xml: String): List<String> {
        val titles = mutableListOf<String>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var inItem = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && titles.size < 8) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> inItem = true
                        "title" -> if (inItem) {
                            val t = parser.nextText()?.trim().orEmpty()
                            if (t.isNotBlank()) titles.add(t)
                        }
                    }
                }
                if (event == XmlPullParser.END_TAG && parser.name == "item") inItem = false
                event = parser.next()
            }
        } catch (e: Exception) {
            // Kharab XML ho to jo mila wo wapas, crash nahi.
        }
        return titles
    }

    private fun readCache(context: Context): List<NewsCacheEntity> {
        return try {
            RaeesDatabase.get(context).newsDao().latest(5)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveCache(context: Context, titles: List<String>) {
        Thread {
            try {
                val dao = RaeesDatabase.get(context).newsDao()
                val now = System.currentTimeMillis()
                dao.insertAll(titles.map { NewsCacheEntity(title = it, fetchedAt = now) })
            } catch (e: Exception) {
            }
        }.start()
    }
}
