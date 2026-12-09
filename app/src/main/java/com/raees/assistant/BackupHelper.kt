package com.raees.assistant

import android.content.Context
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Backup / Restore: folders, recent apps, search history, server URL,
 * language, theme aur hamesha suno ki setting JSON file me save hoti hai.
 * v0.1.7 se launcher look bhi save hota hai: icon pack, accent, font,
 * hidden apps, grid, wallpaper. Token backup me KABHI nahi jata, wo
 * encrypted store me hi rehta hai.
 * v0.1.8 Step 7 se Stage 2 ka data bhi save hota hai: rules, routines,
 * todos, embedding model status. OTP/password kabhi backup mein nahi.
 * v0.1.9 Step 7 se Stage 3 ki tables bhi save hoti hain: call_records,
 * routine_clusters, routine_suggestions, modes, copilot_drafts,
 * model_downloads (sirf status, model files nahi).
 * v0.1.9 Step 8 se Stage 4 ki tables bhi save hoti hain:
 * trusted_contacts, wa_reply_logs, missed_call_actions.
 * v0.1.9 Step 14 se Stage 4 ki baqi tables (macros,
 * smart_home_devices) aur Stage 5 ki keys bhi save hoti hain:
 * earning_entries, voiceprints (sirf "bana hai ya nahi", template
 * nahi), user_adapters (sirf owner/status/bytes, file nahi),
 * language_packs, community_routines, agent_runs, privacy.
 * User khud file banata hai (Downloads) aur khud restore karta hai.
 */
object BackupHelper {

    /**
     * DB parhna main thread par mana hai (Room), aur exportData
     * MainActivity se main thread par bhi call hota hai (SAF launcher
     * callback) aur AutoBackupWorker se background par bhi. Is liye:
     * main thread ho to query background Thread par chala kar 3 second
     * tak wait karo, warna seedha parho. Timeout par khaali fallback —
     * backup fail nahi hota, sirf us hissay mein khaali list aati hai.
     */
    private fun <T> runDb(block: () -> T, fallback: T): T {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return try { block() } catch (e: Exception) { fallback }
        }
        var result: T = fallback
        val latch = CountDownLatch(1)
        Thread {
            try { result = block() } catch (e: Exception) { }
            latch.countDown()
        }.start()
        try { latch.await(3, TimeUnit.SECONDS) } catch (e: Exception) { }
        return result
    }

    fun exportData(context: Context): JSONObject {
        val json = JSONObject()
        val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
        json.put("app", "Raees")
        json.put("version", 1)
        json.put("folders", prefs.getString("folders", "[]"))
        json.put("recent_apps", prefs.getString("recent_apps", "[]"))
        json.put("search_history", prefs.getString("search_history", "[]"))
        json.put("locale", prefs.getString("locale", "ur"))
        json.put("theme", prefs.getInt("theme", ThemeHelper.MODE_SYSTEM))
        json.put("server", TokenStore.getServer(context))
        json.put("always_listen", TokenStore.isAlwaysListen(context))
        json.put("widget_ids", prefs.getString("widget_ids", "[]"))
        // v0.1.7 launcher look.
        json.put("accent", LauncherPrefs.getAccent(context))
        json.put("font", FontHelper.getFontId(context))
        json.put("hidden_apps", org.json.JSONArray(LauncherPrefs.hiddenApps(context).toList()).toString())
        json.put("grid_cols", LauncherPrefs.getGridCols(context))
        json.put("icon_size_dp", LauncherPrefs.getIconSizeDp(context))
        json.put("labels_on", LauncherPrefs.labelsOn(context))
        json.put("badges_on", LauncherPrefs.badgesOn(context))
        json.put("double_tap_lock", LauncherPrefs.doubleTapLockOn(context))
        json.put("wallpaper_choice", LauncherPrefs.getWallpaperChoice(context))
        json.put("wallpaper_target", LauncherPrefs.getWallpaperTarget(context))
        json.put("icon_pack", LauncherPrefs.getIconPack(context))
        // v0.1.8 Step 7: Stage 2 ka data — rules, routines, todos,
        // embedding model status. Yehi 4 nayi keys hain (purani 6 keys
        // wesi hi hain: accent, font, hidden_apps, icon_pack,
        // wallpaper_choice, grid_cols).
        val rulesArr = JSONArray()
        val rules = runDb({
            val db = RaeesDatabase.get(context)
            db.ruleDao().active() + db.ruleDao().pending()
        }, emptyList())
        for (rule in rules) {
            val o = JSONObject()
            o.put("text", rule.text)
            o.put("kind", rule.kind)
            o.put("source", rule.source)
            o.put("level", rule.level)
            o.put("status", rule.status)
            rulesArr.put(o)
        }
        json.put("rules", rulesArr)
        val routinesArr = JSONArray()
        for (habit in runDb({ HabitEngine.learnedHabits(context) }, emptyList())) {
            val o = JSONObject()
            o.put("type", habit.type)
            o.put("key", habit.key)
            o.put("hour", habit.hour)
            o.put("count", habit.count)
            routinesArr.put(o)
        }
        json.put("routines", routinesArr)
        val todosArr = JSONArray()
        val todos = runDb({ RaeesDatabase.get(context).todoDao().open() }, emptyList())
        for (todo in todos) {
            val o = JSONObject()
            o.put("text", todo.text)
            o.put("dueTime", todo.dueTime)
            o.put("created", todo.created)
            o.put("source", todo.source)
            todosArr.put(o)
        }
        json.put("todos", todosArr)
        val embStatus = JSONObject()
        embStatus.put("status", EmbeddingHelper.modelStatus(context))
        embStatus.put("ready", EmbeddingHelper.modelReady(context))
        embStatus.put("model_bytes", EmbeddingHelper.modelFile(context).length())
        embStatus.put("tokenizer_bytes", EmbeddingHelper.tokenizerFile(context).length())
        json.put("embedding_status", embStatus)
        // Step 7 (v0.1.9): Stage 3 ki nayi tables — calls, routine
        // clusters/suggestions, modes, copilot drafts, model
        // downloads. DB version 7 wesi hi hai, tables MIGRATION_6_7
        // se pehle se maujood hain. Khaali hon to bhi keys likhi
        // jati hain, taake step 20 ka check keys dekh sake.
        val callsArr = JSONArray()
        for (rec in runDb({ RaeesDatabase.get(context).callRecordDao().recent(200) }, emptyList())) {
            val o = JSONObject()
            o.put("number", rec.number)
            o.put("name", rec.name)
            o.put("direction", rec.direction)
            o.put("time", rec.time)
            o.put("durationSec", rec.durationSec)
            o.put("summary", rec.summary)
            callsArr.put(o)
        }
        json.put("call_records", callsArr)
        val clustersArr = JSONArray()
        for (cluster in runDb({ RaeesDatabase.get(context).routineClusterDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("id", cluster.id)
            o.put("kind", cluster.kind)
            o.put("centerJson", cluster.centerJson)
            o.put("membersCount", cluster.membersCount)
            o.put("confidence", cluster.confidence.toDouble())
            o.put("created", cluster.created)
            clustersArr.put(o)
        }
        json.put("routine_clusters", clustersArr)
        val suggArr = JSONArray()
        for (sugg in runDb({ RaeesDatabase.get(context).routineSuggestionDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("clusterId", sugg.clusterId)
            o.put("text", sugg.text)
            o.put("confidence", sugg.confidence.toDouble())
            o.put("suggestedOn", sugg.suggestedOn)
            o.put("status", sugg.status)
            o.put("decidedOn", sugg.decidedOn)
            suggArr.put(o)
        }
        json.put("routine_suggestions", suggArr)
        val modesArr = JSONArray()
        for (mode in runDb({ RaeesDatabase.get(context).modeDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("name", mode.name)
            o.put("settingsJson", mode.settingsJson)
            o.put("enabled", mode.enabled)
            modesArr.put(o)
        }
        json.put("modes", modesArr)
        val draftsArr = JSONArray()
        for (draft in runDb({ RaeesDatabase.get(context).copilotDraftDao().recent(200) }, emptyList())) {
            val o = JSONObject()
            o.put("kind", draft.kind)
            o.put("text", draft.text)
            o.put("created", draft.created)
            o.put("status", draft.status)
            draftsArr.put(o)
        }
        json.put("copilot_drafts", draftsArr)
        val downloadsArr = JSONArray()
        for (dl in runDb({ RaeesDatabase.get(context).modelDownloadDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("modelName", dl.modelName)
            o.put("kind", dl.kind)
            o.put("url", dl.url)
            o.put("sizeBytes", dl.sizeBytes)
            o.put("downloadedBytes", dl.downloadedBytes)
            o.put("status", dl.status)
            o.put("sha256", dl.sha256)
            downloadsArr.put(o)
        }
        json.put("model_downloads", downloadsArr)
        // Step 8 (v0.1.9): Stage 4 ki nayi tables — trusted circle,
        // WhatsApp reply log, missed-call actions. Khaali hon to bhi
        // keys likhi jati hain, taake backup check keys dekh sake.
        val circleArr = JSONArray()
        for (contact in runDb({ RaeesDatabase.get(context).trustedContactDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("name", contact.name)
            o.put("number", contact.number)
            o.put("level", contact.level)
            o.put("addedAt", contact.addedAt)
            circleArr.put(o)
        }
        json.put("trusted_contacts", circleArr)
        val waLogsArr = JSONArray()
        for (log in runDb({ RaeesDatabase.get(context).waReplyLogDao().recent(200) }, emptyList())) {
            val o = JSONObject()
            o.put("senderName", log.senderName)
            o.put("senderNumber", log.senderNumber)
            o.put("incomingText", log.incomingText)
            o.put("replyText", log.replyText)
            o.put("decision", log.decision)
            o.put("time", log.time)
            waLogsArr.put(o)
        }
        json.put("wa_reply_logs", waLogsArr)
        val missedArr = JSONArray()
        for (action in runDb({ RaeesDatabase.get(context).missedCallActionDao().recent(200) }, emptyList())) {
            val o = JSONObject()
            o.put("number", action.number)
            o.put("name", action.name)
            o.put("time", action.time)
            o.put("action", action.action)
            o.put("status", action.status)
            o.put("text", action.text)
            missedArr.put(o)
        }
        json.put("missed_call_actions", missedArr)
        // Step 14 (v0.1.9): Stage 4 ki baqi tables — macros aur
        // smart home devices — aur Stage 5 ki nayi keys. Khaali
        // hon to bhi keys likhi jati hain, taake backup check keys
        // dekh sake.
        val macrosArr = JSONArray()
        for (macro in runDb({ RaeesDatabase.get(context).macroDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("name", macro.name)
            o.put("stepsJson", macro.stepsJson)
            o.put("created", macro.created)
            o.put("lastUsed", macro.lastUsed)
            macrosArr.put(o)
        }
        json.put("macros", macrosArr)
        val devicesArr = JSONArray()
        for (device in runDb({ RaeesDatabase.get(context).smartHomeDeviceDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("name", device.name)
            o.put("kind", device.kind)
            o.put("server", device.server)
            o.put("enabled", device.enabled)
            devicesArr.put(o)
        }
        json.put("smart_home_devices", devicesArr)
        // Vision v0.2.0 Step 4: Vision Memory — jo dekha wo yaad
        // raha. Sirf phone par rehti hai, server par kabhi nahi
        // jati; backup mein sirf is liye hai taake dobara install
        // par yaadein wapas aa jayein.
        val visionMemoriesArr = JSONArray()
        for (memory in runDb({ RaeesDatabase.get(context).visionMemoryDao().all() }, emptyList())) {
            val o = JSONObject()
            o.put("userId", memory.userId)
            o.put("sceneLine", memory.sceneLine)
            o.put("objects", memory.objects)
            o.put("faces", memory.faces)
            o.put("text", memory.text)
            o.put("photoPath", memory.photoPath)
            o.put("time", memory.time)
            visionMemoriesArr.put(o)
        }
        json.put("vision_memories", visionMemoriesArr)
        // Stage 5: earning entries is user ki file se (per-user
        // file, ServerSync.currentUserId se). Voiceprint ka
        // template backup mein NAHI jata (Keystore se encrypt hai,
        // device-bound hai, dobara install par khulta nahi) —
        // sirf "bana hua hai ya nahi" aur threshold likha jata
        // hai. Adapter ki file (.bin) bhi backup mein nahi jati,
        // sirf owner/status/bytes.
        val userId = ServerSync.currentUserId(context)
        val earningArr = JSONArray()
        for (entry in EarningLog.entries(context, userId)) {
            val o = JSONObject()
            o.put("day", entry.day)
            o.put("amountPaise", entry.amountPaise)
            o.put("source", entry.source)
            o.put("note", entry.note)
            earningArr.put(o)
        }
        json.put("earning_entries", earningArr)
        val voiceArr = JSONArray()
        val voiceObj = JSONObject()
        voiceObj.put("userId", userId)
        voiceObj.put("hasVoiceprint", VoiceprintManager.hasVoiceprint(context, userId))
        voiceObj.put("threshold", VoiceprintManager.THRESHOLD.toDouble())
        voiceArr.put(voiceObj)
        json.put("voiceprints", voiceArr)
        val adapterArr = JSONArray()
        val adapterObj = JSONObject()
        adapterObj.put("userId", userId)
        val adapterOwner = UserAdapterManager.ownerOf(context, userId)
        if (adapterOwner != null) adapterObj.put("owner", adapterOwner)
        adapterObj.put("status", UserAdapterManager.statusOf(context, userId))
        adapterObj.put("bytes", UserAdapterManager.bytesOf(context, userId))
        adapterArr.put(adapterObj)
        json.put("user_adapters", adapterArr)
        val packsArr = JSONArray()
        for (pack in LanguagePacks.packs()) {
            val o = JSONObject()
            o.put("id", pack.id)
            o.put("language", pack.language)
            o.put("sizeMb", LanguagePacks.sizeMb(pack))
            o.put("installed", LanguagePacks.isInstalled(context, pack))
            packsArr.put(o)
        }
        json.put("language_packs", packsArr)
        val communityObj = JSONObject()
        communityObj.put("enabled", CommunityRoutines.isEnabled(context))
        val templateIds = JSONArray()
        for (template in CommunityRoutines.templates()) templateIds.put(template.id)
        communityObj.put("templates", templateIds)
        json.put("community_routines", communityObj)
        val runsArr = JSONArray()
        val lastRun = ParallelAgentRunner.lastRunSummary(context)
        if (lastRun != null) {
            val o = JSONObject()
            o.put("kind", lastRun.kind)
            o.put("okCount", lastRun.okCount)
            o.put("total", lastRun.total)
            o.put("sources", JSONArray(lastRun.sources))
            o.put("time", lastRun.time)
            runsArr.put(o)
        }
        json.put("agent_runs", runsArr)
        val privacyObj = JSONObject()
        val deleteAt = PrivacyManager.deleteRequestedAt(context)
        privacyObj.put("deleteRequestedAt", deleteAt ?: 0L)
        privacyObj.put("graceLeftHours", PrivacyManager.graceLeftHours(context))
        json.put("privacy", privacyObj)
        return json
    }

    fun importData(context: Context, json: JSONObject): Boolean {
        return try {
            if (json.optString("app", "") != "Raees") return false
            val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (json.has("folders")) editor.putString("folders", json.getString("folders"))
            if (json.has("recent_apps")) editor.putString("recent_apps", json.getString("recent_apps"))
            if (json.has("search_history")) editor.putString("search_history", json.getString("search_history"))
            if (json.has("locale")) editor.putString("locale", json.getString("locale"))
            if (json.has("theme")) editor.putInt("theme", json.getInt("theme"))
            if (json.has("widget_ids")) editor.putString("widget_ids", json.getString("widget_ids"))
            if (json.has("accent")) editor.putString("accent", json.getString("accent"))
            if (json.has("font")) editor.putString("font", json.getString("font"))
            if (json.has("hidden_apps")) {
                val arr = org.json.JSONArray(json.getString("hidden_apps"))
                val set = HashSet<String>()
                for (i in 0 until arr.length()) set.add(arr.optString(i, ""))
                set.remove("")
                editor.putStringSet("hidden_apps", set)
            }
            if (json.has("grid_cols")) editor.putInt("grid_cols", json.getInt("grid_cols"))
            if (json.has("icon_size_dp")) editor.putInt("icon_size_dp", json.getInt("icon_size_dp"))
            if (json.has("labels_on")) editor.putBoolean("labels_on", json.getBoolean("labels_on"))
            if (json.has("badges_on")) editor.putBoolean("badges_on", json.getBoolean("badges_on"))
            if (json.has("double_tap_lock")) editor.putBoolean("double_tap_lock", json.getBoolean("double_tap_lock"))
            if (json.has("wallpaper_choice")) editor.putString("wallpaper_choice", json.getString("wallpaper_choice"))
            if (json.has("wallpaper_target")) editor.putString("wallpaper_target", json.getString("wallpaper_target"))
            if (json.has("icon_pack")) editor.putString("icon_pack", json.getString("icon_pack"))
            editor.apply()
            if (json.has("server")) TokenStore.saveServer(context, json.getString("server"))
            if (json.has("always_listen")) TokenStore.setAlwaysListen(context, json.getBoolean("always_listen"))
            if (json.has("locale")) LanguageHelper.applyLocale(json.getString("locale"))
            if (json.has("theme")) ThemeHelper.applyMode(json.getInt("theme"))
            // v0.1.8 Step 7: rules aur todos wapas lao (background
            // thread — Room main thread par mana hai). addDirectRule
            // pehle se maujood rule ko dobara nahi banata. Routines
            // restore nahi hoti — wo waqt ki aadat se dobara banti
            // hain, purane waqt wapas dalne se 7-din ki window kharab
            // hoti. Embedding status sirf maloomat hai, model file
            // restore nahi hoti (Model Lab se dobara download hogi).
            // Restore fail ho to bhi import true rehta hai (prefs aur
            // launcher look pehle se save ho chuke hain).
            Thread {
                try {
                    if (json.has("rules")) {
                        val arr = json.optJSONArray("rules") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val text = o.optString("text", "")
                            val kind = o.optString("kind", Rulebook.KIND_PREFERENCE)
                            if (text.isNotBlank()) {
                                Rulebook.addDirectRule(context, text, kind)
                            }
                        }
                    }
                    if (json.has("todos")) {
                        val arr = json.optJSONArray("todos") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val text = o.optString("text", "")
                            if (text.isNotBlank()) {
                                TodoStore.add(
                                    context, text,
                                    o.optLong("dueTime", 0L), "backup"
                                ) { _, _ -> }
                            }
                        }
                    }
                    // Step 7 (v0.1.9): Stage 3 ki tables wapas lao.
                    // Dedupe hai, dobara restore se dobara rows nahi
                    // banti. Suggestions ke clusterId restore ke naye
                    // ids se map hote hain (purane ids dobara nahi
                    // milte). Model files restore nahi hoti, sirf
                    // download status (Model Lab se dobara download).
                    val db = RaeesDatabase.get(context)
                    if (json.has("call_records")) {
                        val arr = json.optJSONArray("call_records") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val number = o.optString("number", "")
                            val time = o.optLong("time", 0L)
                            if (number.isBlank() || time == 0L) continue
                            if (db.callRecordDao().byNumberTime(number, time) == null) {
                                db.callRecordDao().insert(
                                    CallRecordEntity(
                                        number = number,
                                        name = o.optString("name", ""),
                                        direction = o.optString("direction", ""),
                                        time = time,
                                        durationSec = o.optLong("durationSec", 0L),
                                        summary = o.optString("summary", "")
                                    )
                                )
                            }
                        }
                    }
                    val clusterIdMap = HashMap<Long, Long>()
                    if (json.has("routine_clusters")) {
                        val arr = json.optJSONArray("routine_clusters") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val kind = o.optString("kind", "")
                            val centerJson = o.optString("centerJson", "")
                            if (kind.isBlank()) continue
                            val existing = db.routineClusterDao().byKindCenter(kind, centerJson)
                            if (existing != null) {
                                clusterIdMap[o.optLong("id", 0L)] = existing.id
                            } else {
                                val newId = db.routineClusterDao().insert(
                                    RoutineClusterEntity(
                                        kind = kind,
                                        centerJson = centerJson,
                                        membersCount = o.optInt("membersCount", 0),
                                        confidence = o.optDouble("confidence", 0.0).toFloat(),
                                        created = o.optLong("created", 0L)
                                    )
                                )
                                clusterIdMap[o.optLong("id", 0L)] = newId
                            }
                        }
                    }
                    if (json.has("routine_suggestions")) {
                        val arr = json.optJSONArray("routine_suggestions") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val text = o.optString("text", "")
                            if (text.isBlank()) continue
                            val clusterId = clusterIdMap[o.optLong("clusterId", 0L)] ?: continue
                            if (db.routineSuggestionDao().byClusterText(clusterId, text) == null) {
                                db.routineSuggestionDao().insert(
                                    RoutineSuggestionEntity(
                                        clusterId = clusterId,
                                        text = text,
                                        confidence = o.optDouble("confidence", 0.0).toFloat(),
                                        suggestedOn = o.optLong("suggestedOn", 0L),
                                        status = o.optString("status", "pending"),
                                        decidedOn = o.optLong("decidedOn", 0L)
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("modes")) {
                        val arr = json.optJSONArray("modes") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val name = o.optString("name", "")
                            if (name.isBlank()) continue
                            val existing = db.modeDao().byName(name)
                            if (existing != null) {
                                db.modeDao().update(existing.copy(settingsJson = o.optString("settingsJson", existing.settingsJson), enabled = o.optBoolean("enabled", existing.enabled)))
                            } else {
                                db.modeDao().insert(
                                    ModeEntity(
                                        name = name,
                                        settingsJson = o.optString("settingsJson", "{}"),
                                        enabled = o.optBoolean("enabled", false)
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("copilot_drafts")) {
                        val arr = json.optJSONArray("copilot_drafts") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val kind = o.optString("kind", "")
                            val text = o.optString("text", "")
                            if (kind.isBlank() || text.isBlank()) continue
                            if (db.copilotDraftDao().byKindText(kind, text) == null) {
                                db.copilotDraftDao().insert(
                                    CopilotDraftEntity(
                                        kind = kind,
                                        text = text,
                                        created = o.optLong("created", 0L),
                                        status = o.optString("status", "draft")
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("model_downloads")) {
                        val arr = json.optJSONArray("model_downloads") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val modelName = o.optString("modelName", "")
                            if (modelName.isBlank()) continue
                            val existing = db.modelDownloadDao().byModel(modelName)
                            if (existing != null) {
                                db.modelDownloadDao().update(
                                    existing.copy(
                                        kind = o.optString("kind", existing.kind),
                                        url = o.optString("url", existing.url),
                                        sizeBytes = o.optLong("sizeBytes", existing.sizeBytes),
                                        downloadedBytes = o.optLong("downloadedBytes", existing.downloadedBytes),
                                        status = o.optString("status", existing.status),
                                        sha256 = o.optString("sha256", existing.sha256)
                                    )
                                )
                            } else {
                                db.modelDownloadDao().insert(
                                    ModelDownloadEntity(
                                        modelName = modelName,
                                        kind = o.optString("kind", ""),
                                        url = o.optString("url", ""),
                                        sizeBytes = o.optLong("sizeBytes", 0L),
                                        downloadedBytes = o.optLong("downloadedBytes", 0L),
                                        status = o.optString("status", "available"),
                                        sha256 = o.optString("sha256", "")
                                    )
                                )
                            }
                        }
                    }
                    // Step 8 (v0.1.9): Stage 4 ki tables wapas lao.
                    // Dedupe hai, dobara restore se dobara rows nahi
                    // banti (trusted contacts number se, logs/actions
                    // time se).
                    if (json.has("trusted_contacts")) {
                        val arr = json.optJSONArray("trusted_contacts") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val number = o.optString("number", "")
                            if (number.isBlank()) continue
                            val existing = db.trustedContactDao().byNumber(number)
                            if (existing != null) {
                                db.trustedContactDao().setLevel(
                                    existing.id,
                                    o.optInt("level", existing.level)
                                )
                            } else {
                                db.trustedContactDao().insert(
                                    TrustedContactEntity(
                                        name = o.optString("name", ""),
                                        number = number,
                                        level = o.optInt("level", 2),
                                        addedAt = o.optLong("addedAt", System.currentTimeMillis())
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("wa_reply_logs")) {
                        val arr = json.optJSONArray("wa_reply_logs") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val time = o.optLong("time", 0L)
                            if (time == 0L) continue
                            val existing = db.waReplyLogDao().recent(500).firstOrNull {
                                it.time == time && it.senderName == o.optString("senderName", "")
                            }
                            if (existing == null) {
                                db.waReplyLogDao().insert(
                                    WhatsAppReplyLogEntity(
                                        senderName = o.optString("senderName", ""),
                                        senderNumber = o.optString("senderNumber", ""),
                                        incomingText = o.optString("incomingText", ""),
                                        replyText = o.optString("replyText", ""),
                                        decision = o.optString("decision", "draft_only"),
                                        time = time
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("missed_call_actions")) {
                        val arr = json.optJSONArray("missed_call_actions") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val time = o.optLong("time", 0L)
                            if (time == 0L) continue
                            val existing = db.missedCallActionDao().recent(500).firstOrNull {
                                it.time == time && it.number == o.optString("number", "")
                            }
                            if (existing == null) {
                                db.missedCallActionDao().insert(
                                    MissedCallActionEntity(
                                        number = o.optString("number", ""),
                                        name = o.optString("name", ""),
                                        time = time,
                                        action = o.optString("action", "draft"),
                                        status = o.optString("status", "draft"),
                                        text = o.optString("text", "")
                                    )
                                )
                            }
                        }
                    }
                    // Step 14 (v0.1.9): Stage 4 ki baqi tables aur
                    // Stage 5 ki keys wapas lao. Voiceprint template
                    // aur language packs restore nahi hote (template
                    // Keystore-bound hai, packs ModelLab se dobara
                    // download hote hain) — un ki keys sirf maloomat
                    // hain. Agent runs bhi sirf maloomat hain.
                    if (json.has("macros")) {
                        val arr = json.optJSONArray("macros") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val name = o.optString("name", "")
                            val stepsJson = o.optString("stepsJson", "")
                            if (name.isBlank() || stepsJson.isBlank()) continue
                            val existing = db.macroDao().all().firstOrNull { it.name == name }
                            if (existing == null) {
                                db.macroDao().insert(
                                    MacroEntity(
                                        name = name,
                                        stepsJson = stepsJson,
                                        created = o.optLong("created", 0L),
                                        lastUsed = o.optLong("lastUsed", 0L)
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("smart_home_devices")) {
                        val arr = json.optJSONArray("smart_home_devices") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val name = o.optString("name", "")
                            val server = o.optString("server", "")
                            if (name.isBlank()) continue
                            val existing = db.smartHomeDeviceDao().all().firstOrNull {
                                it.name == name && it.server == server
                            }
                            if (existing != null) {
                                db.smartHomeDeviceDao().update(
                                    existing.copy(enabled = o.optBoolean("enabled", existing.enabled))
                                )
                            } else {
                                db.smartHomeDeviceDao().insert(
                                    SmartHomeDeviceEntity(
                                        name = name,
                                        kind = o.optString("kind", ""),
                                        server = server,
                                        enabled = o.optBoolean("enabled", false)
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("vision_memories")) {
                        val arr = json.optJSONArray("vision_memories") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val userId = o.optString("userId", "")
                            val sceneLine = o.optString("sceneLine", "")
                            val time = o.optLong("time", 0L)
                            if (userId.isBlank() || sceneLine.isBlank() || time <= 0L) continue
                            val existing = db.visionMemoryDao()
                                .byDay(userId, time, time + 1)
                                .firstOrNull { it.sceneLine == sceneLine }
                            if (existing == null) {
                                db.visionMemoryDao().insert(
                                    VisionMemoryEntity(
                                        userId = userId,
                                        sceneLine = sceneLine,
                                        objects = o.optString("objects", ""),
                                        faces = o.optInt("faces", 0),
                                        text = o.optString("text", ""),
                                        photoPath = o.optString("photoPath", "").ifBlank { null },
                                        time = time
                                    )
                                )
                            }
                        }
                    }
                    if (json.has("earning_entries")) {
                        val arr = json.optJSONArray("earning_entries") ?: JSONArray()
                        val restoreUser = ServerSync.currentUserId(context)
                        val file = EarningLog.earningFile(context, restoreUser)
                        val existingLines = try {
                            if (file.exists()) file.readLines().toHashSet() else HashSet<String>()
                        } catch (e: Exception) {
                            HashSet<String>()
                        }
                        val newLines = StringBuilder()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val day = o.optString("day", "")
                            val amount = o.optLong("amountPaise", 0L)
                            val source = o.optString("source", "")
                            if (day.isBlank() || amount <= 0L || source.isBlank()) continue
                            val cleanSource = source.replace("|", "/").replace("\n", " ")
                            val cleanNote = o.optString("note", "").replace("|", "/").replace("\n", " ")
                            val line = "$day|$amount|$cleanSource|$cleanNote"
                            if (line !in existingLines) {
                                newLines.append(line).append("\n")
                                existingLines.add(line)
                            }
                        }
                        if (newLines.isNotEmpty()) {
                            try {
                                file.appendText(newLines.toString())
                            } catch (e: Exception) {
                            }
                        }
                    }
                    if (json.has("user_adapters")) {
                        val arr = json.optJSONArray("user_adapters") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val adapterUser = o.optString("userId", "")
                            if (adapterUser.isBlank()) continue
                            UserAdapterManager.restoreAdapter(
                                context, adapterUser,
                                o.optString("status", "none"),
                                o.optLong("bytes", 0L)
                            )
                        }
                    }
                    if (json.has("community_routines")) {
                        val obj = json.optJSONObject("community_routines")
                        if (obj != null) {
                            CommunityRoutines.setEnabled(context, obj.optBoolean("enabled", false))
                        }
                    }
                    if (json.has("privacy")) {
                        val obj = json.optJSONObject("privacy")
                        val at = obj?.optLong("deleteRequestedAt", 0L) ?: 0L
                        if (at > 0L) {
                            PrivacyManager.restoreDeleteRequest(context, at)
                        }
                    }
                } catch (e: Exception) {
                }
            }.start()
            true
        } catch (e: Exception) {
            false
        }
    }
}
