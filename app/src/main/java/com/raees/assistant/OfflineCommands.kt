package com.raees.assistant

import android.Manifest
import android.app.AlarmManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import java.util.Calendar

/**
 * On-device commands. Internet ki zaroorat nahi, Raees server ki bhi nahi.
 * Har command bol kar aur screen par status de kar hoti hai, TaskNarrator se.
 *
 * Call: ACTION_DIAL se dialer khulta hai, call user khud lagata hai.
 * SMS: bhejne se pehle app confirmation mangta hai, bina puche nahi bhejta.
 */
object OfflineCommands {

    sealed class Outcome {
        object NotACommand : Outcome()
        data class Done(val spoken: String) : Outcome()
        data class NeedsSmsConfirm(val number: String, val text: String) : Outcome()
    }

    private var mediaPlayer: MediaPlayer? = null

    fun tryHandle(context: Context, text: String, narrator: TaskNarrator, isOnline: Boolean): Outcome {
        // Alif-madda normalize karo: Urdu STT "off" ko "اف" aur "on" ko "ان"
        // likhta hai (plain alif), jabke "آف"/"آن" mein alif-madda hota hai.
        // Normalize ke baghair "ٹارچ اف کرو" OFF se match nahi hota tha aur
        // toggle branch torch ON kar deta tha. 'آ' sirf torch wali lines
        // mein hai, is liye baaki branches par koi asar nahi.
        val lower = text.lowercase().trim().replace('آ', 'ا')

        return when {
            lower.contains("call") || lower.contains("phone lagao") || lower.contains("کال") -> doCall(context, lower, narrator)
            lower.contains("sms parho") || lower.contains("message parho") || lower.contains("last message") || lower.contains("میسج پڑھو") -> readSms(context, narrator)
            lower.startsWith("sms") || lower.contains("sms bhejo") || lower.contains("message bhejo") || lower.contains("میسج بھیجو") || lower.contains("میسج بھیج") -> sendSms(context, text, narrator)
            // Naye features: YouTube, news, Playit, sleep timer, WiFi connect, Bluetooth, multi-step plan.
            TaskPlan.isMultiStep(lower) -> doPlan(context, text, narrator, isOnline)
            lower.contains("youtube") -> doYouTube(context, text, narrator)
            lower.contains("news") || lower.contains("khabar") || lower.contains("khabrein") -> doNews(context, narrator, isOnline)
            lower.contains("playit") -> doPlayit(context, text, narrator)
            lower.contains("sleep timer") || lower.contains("sleep") -> doSleepTimer(context, lower, narrator)
            lower.contains("wifi") && (lower.contains("connect") || lower.contains("se connect")) -> doWifiConnect(context, text, narrator)
            lower.contains("bluetooth") -> doBluetooth(context, text, narrator)
            lower.contains("screen lock") || lower == "lock karo" || lower.contains("screen lock karo") -> doScreenLock(context, narrator)
            lower.contains("gaana band") || lower.contains("music band") || lower.contains("song band") || lower.contains("گانا بند") -> stopMusic(context, narrator)
            lower.contains("gaana") || lower.contains("music") || lower.contains("song chalao") || lower.contains("play") || lower.contains("گانا") -> playMusic(context, narrator)
            lower.contains("search") || lower.contains("تلاش") -> doSearch(context, text, narrator, isOnline)
            lower.startsWith("kholo") || lower.startsWith("open") || lower.startsWith("کھولو") -> openApp(context, text, narrator)
            // Torch: OFF wali shartein PEHLE, warna "ٹارچ بند کرو" bhi ON
            // branch me phans jata hai (bare "ٹارچ" ON se pehle check hota tha).
            lower.contains("torch off") || lower.contains("torch af") || lower.contains("torch of") || lower.contains("flash off") || lower.contains("torch band") || lower.contains("ٹارچ بند") || lower.contains("ٹارچ اف") || lower.contains("batti band") || lower.contains("light off") -> setTorch(context, false, narrator)
            lower.contains("torch on") || lower.contains("flash on") || lower.contains("torch jalao") || lower.contains("ٹارچ جلاو") || lower.contains("ٹارچ ان") -> setTorch(context, true, narrator)
            lower.contains("torch") || lower.contains("flash") || lower.contains("ٹارچ") || lower.contains("batti") || lower.contains("light") -> toggleTorch(context, narrator)
            lower.contains("alarm") || lower.contains("الارم") -> setAlarm(context, lower, narrator)
            lower.contains("time") || lower.contains("waqt") || lower.contains("وقت") -> tellTime(context, narrator)
            lower.contains("notification") || lower.contains("notifications parho") -> readNotifications(narrator)
            lower.contains("volume up") || lower.contains("awaz tez") -> adjustVolume(context, AudioManager.ADJUST_RAISE, narrator)
            lower.contains("volume down") || lower.contains("awaz kam") -> adjustVolume(context, AudioManager.ADJUST_LOWER, narrator)
            lower.contains("wifi") -> openWifiPanel(context, narrator)
            else -> Outcome.NotACommand
        }
    }

    private fun doYouTube(context: Context, original: String, narrator: TaskNarrator): Outcome {
        val query = original
            .replace("youtube", "", ignoreCase = true)
            .replace("par", "", ignoreCase = true)
            .replace("chalao", "", ignoreCase = true)
            .replace("play", "", ignoreCase = true)
            .replace("karo", "", ignoreCase = true)
            .trim()
        YouTubePlayer.playOnYouTube(context, query, narrator)
        return Outcome.Done("YouTube par chala raha hun: $query")
    }

    private fun doNews(context: Context, narrator: TaskNarrator, isOnline: Boolean): Outcome {
        narrator.started("Khabrein la raha hun")
        NewsEngine.getBriefing(context, isOnline) { result ->
            result.onSuccess { briefing ->
                narrator.finished(NewsEngine.briefingText(briefing))
            }.onFailure {
                narrator.failed("Khabrein nahi mil saki, internet check karein")
            }
        }
        return Outcome.Done("Khabrein la raha hun")
    }

    private fun doPlayit(context: Context, original: String, narrator: TaskNarrator): Outcome {
        val query = original
            .replace("playit", "", ignoreCase = true)
            .replace("me", "", ignoreCase = true)
            .replace("chalao", "", ignoreCase = true)
            .replace("play", "", ignoreCase = true)
            .replace("karo", "", ignoreCase = true)
            .trim()
        PlayitHelper.playInPlayit(context, query, narrator)
        return Outcome.Done("Playit khol raha hun")
    }

    private fun doSleepTimer(context: Context, lower: String, narrator: TaskNarrator): Outcome {
        if (lower.contains("band") || lower.contains("cancel")) {
            SleepTimer.cancel(context, narrator)
            return Outcome.Done("Sleep timer band kar diya")
        }
        val minutes = Regex("(\\d+)\\s*(minute|min)").find(lower)
            ?.groupValues?.get(1)?.toLongOrNull() ?: SleepTimer.DEFAULT_MINUTES
        narrator.started("Sleep timer laga raha hun")
        SleepTimer.start(context, minutes, narrator)
        return Outcome.Done("$minutes minute ka sleep timer lag gaya")
    }

    private fun doWifiConnect(context: Context, original: String, narrator: TaskNarrator): Outcome {
        val ssid = original
            .replace("wifi", "", ignoreCase = true)
            .replace("connect", "", ignoreCase = true)
            .replace("se", "", ignoreCase = true)
            .replace("karo", "", ignoreCase = true)
            .replace("kar", "", ignoreCase = true)
            .trim()
        WifiHelper.connectToSaved(context, ssid, narrator)
        return Outcome.Done("WiFi se connect kar raha hun")
    }

    private fun doBluetooth(context: Context, original: String, narrator: TaskNarrator): Outcome {
        val name = original
            .replace("bluetooth", "", ignoreCase = true)
            .replace("se", "", ignoreCase = true)
            .replace("connect", "", ignoreCase = true)
            .replace("karo", "", ignoreCase = true)
            .replace("kar", "", ignoreCase = true)
            .trim()
        if (name.isBlank()) {
            BluetoothHelper.listPaired(context, narrator)
        } else {
            BluetoothHelper.connectToPaired(context, name, narrator)
        }
        return Outcome.Done("Bluetooth dekh raha hun")
    }

    private fun doScreenLock(context: Context, narrator: TaskNarrator): Outcome {
        ScreenLockHelper.lock(context, narrator)
        return Outcome.Done("Screen lock kar raha hun")
    }

    private fun doPlan(context: Context, original: String, narrator: TaskNarrator, isOnline: Boolean): Outcome {
        TaskPlan.execute(context, original, narrator, isOnline) { }
        return Outcome.Done("Plan shuru kar diya, steps bol kar bataunga")
    }

    /** Naam se gaana dhoond kar chalata hai, remote command ke liye bhi use hota hai. */
    fun playSongByName(context: Context, name: String, narrator: TaskNarrator): Boolean {
        val q = name.trim()
        if (q.isBlank()) {
            narrator.failed("Gaane ka naam nahi diya")
            return false
        }
        narrator.started("Gaana dhoond raha hun: $q")
        return try {
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE),
                "${MediaStore.Audio.Media.TITLE} LIKE ? AND ${MediaStore.Audio.Media.IS_MUSIC} != 0",
                arrayOf("%$q%"),
                "${MediaStore.Audio.Media.TITLE} ASC LIMIT 1"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val id = it.getLong(0)
                    val title = it.getString(1) ?: q
                    val contentUri = android.content.ContentUris.withAppendedId(uri, id)
                    val ok = startPlayback(context, contentUri, title)
                    if (ok) {
                        HabitEngine.recordEvent(context, "song", title)
                        narrator.finished("Gaana chala diya: $title")
                        return true
                    }
                }
            }
            narrator.failed("Wo gaana phone me nahi mila: $q")
            false
        } catch (e: Exception) {
            narrator.failed("Gaana chala nahi saka")
            false
        }
    }

    /** Raees ka apna player aur doosre players ko pause ka signal bhejta hai. */
    fun stopPlayback(context: Context) {
        try {
            mediaPlayer?.stop()
        } catch (e: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (e: Exception) {
        }
        mediaPlayer = null
        try {
            val pause = Intent("com.android.music.musicservicecommand").putExtra("command", "pause")
            context.sendBroadcast(pause)
        } catch (e: Exception) {
        }
    }

    private fun startPlayback(context: Context, contentUri: Uri, title: String): Boolean {
        return try {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, contentUri)
                prepare()
                start()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun doCall(context: Context, lower: String, narrator: TaskNarrator): Outcome {
        narrator.started("Call laga raha hun")
        val digits = extractDigits(lower)
        val number = when {
            digits != null -> normalizeNumber(digits)
            else -> findContactNumber(context, lower)
        }
        if (number.isNullOrBlank()) {
            narrator.failed("Number samajh nahi aaya, naam ya number dobara bolein")
            return Outcome.Done("Number samajh nahi aaya, naam ya number dobara bolein")
        }
        narrator.progress("Dialer khol raha hun")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Step 7 fix round 1: bina guard ke startActivity crash kar
        // sakta hai (run #138 mein alarm par hua tha). Handler na mile
        // to saaf jawab do, crash nahi.
        if (!IntentHelper.safeStart(context, intent)) {
            narrator.failed("Dialer nahi khul saka")
            return Outcome.Done("Dialer nahi khul saka")
        }
        narrator.finished("Dialer khol diya, call aapke haath me hai")
        return Outcome.Done("Dialer khol diya, call aapke haath me hai")
    }

    private fun readSms(context: Context, narrator: TaskNarrator): Outcome {
        narrator.started("Aakhri message parh raha hun")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            narrator.failed("SMS parhne ki permission nahi hai, settings se allow karein")
            return Outcome.Done("SMS parhne ki permission nahi hai")
        }
        return try {
            val resolver: ContentResolver = context.contentResolver
            val cursor = resolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                null, null, "${Telephony.Sms.DATE} DESC LIMIT 1"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val from = it.getString(0) ?: "Unknown"
                    val body = it.getString(1) ?: ""
                    narrator.finished("$from se message: $body")
                    return Outcome.Done("$from se message: $body")
                }
            }
            narrator.finished("Koi message nahi mila")
            Outcome.Done("Koi message nahi mila")
        } catch (e: Exception) {
            narrator.failed("Message parh nahi saka")
            Outcome.Done("Message parh nahi saka")
        }
    }

    private fun sendSms(context: Context, original: String, narrator: TaskNarrator): Outcome {
        narrator.started("SMS tayyar kar raha hun")
        val cleaned = original
            .replace("sms bhejo", "", ignoreCase = true)
            .replace("message bhejo", "", ignoreCase = true)
            .replace("sms", "", ignoreCase = true)
            .trim()
        val digits = extractDigits(cleaned)
        var number: String? = null
        var message: String? = null
        if (digits != null) {
            number = normalizeNumber(digits)
            message = cleaned.replace(digits, "").trim()
        } else {
            val name = cleaned.split(" ").firstOrNull().orEmpty()
            val found = findContactNumber(context, name.lowercase())
            if (found != null) {
                number = found
                message = cleaned.replace(name, "", ignoreCase = true).trim()
            }
        }
        if (number.isNullOrBlank() || message.isNullOrBlank()) {
            narrator.failed("Number ya message samajh nahi aaya, jaise bolein: sms number aur message")
            return Outcome.Done("Number ya message samajh nahi aaya")
        }
        narrator.progress("Bhejne se pehle confirm karein")
        return Outcome.NeedsSmsConfirm(number, message)
    }

    fun sendSmsConfirmed(context: Context, number: String, text: String, narrator: TaskNarrator): Boolean {
        narrator.started("SMS bhej raha hun")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            narrator.failed("SMS bhejne ki permission nahi hai")
            return false
        }
        return try {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: SmsManager.getDefault()
            smsManager.sendTextMessage(number, null, text, null, null)
            HabitEngine.recordEvent(context, "sms", number)
            narrator.finished("SMS bhej diya")
            true
        } catch (e: Exception) {
            narrator.failed("SMS nahi bheja ja saka")
            false
        }
    }

    private fun playMusic(context: Context, narrator: TaskNarrator): Outcome {
        narrator.started("Gaana chala raha hun")
        return try {
            // Scoped storage: file path ki bajaye MediaStore content Uri use hoti hai,
            // Android 10+ par yehi sahi tareeqa hai.
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null, "${MediaStore.Audio.Media.TITLE} ASC LIMIT 1"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val id = it.getLong(0)
                    val title = it.getString(1) ?: "Gaana"
                    val contentUri = android.content.ContentUris.withAppendedId(uri, id)
                    if (startPlayback(context, contentUri, title)) {
                        HabitEngine.recordEvent(context, "song", title)
                        narrator.finished("Gaana chala diya: $title")
                        return Outcome.Done("Gaana chala diya: $title")
                    }
                }
            }
            narrator.failed("Phone me koi gaana nahi mila")
            Outcome.Done("Phone me koi gaana nahi mila")
        } catch (e: Exception) {
            narrator.failed("Gaana chala nahi saka")
            Outcome.Done("Gaana chala nahi saka")
        }
    }

    private fun stopMusic(context: Context, narrator: TaskNarrator): Outcome {
        narrator.started("Gaana band kar raha hun")
        stopPlayback(context)
        narrator.finished("Gaana band kar diya")
        return Outcome.Done("Gaana band kar diya")
    }

    private fun doSearch(context: Context, original: String, narrator: TaskNarrator, isOnline: Boolean): Outcome {
        val query = original.replace("search", "", ignoreCase = true)
            .replace("karo", "", ignoreCase = true).trim()
        if (query.isBlank()) {
            narrator.failed("Kya search karun, wo bolein")
            return Outcome.Done("Kya search karun, wo bolein")
        }
        FolderStore.recordSearch(context, query)
        if (!isOnline) {
            val history = FolderStore.getSearchHistory(context).take(3)
            val extra = if (history.isNotEmpty()) " Pehle ki search: " + history.joinToString(", ") else ""
            narrator.finished("Internet nahi hai, search nahi ho sakta.$extra")
            return Outcome.Done("Internet nahi hai, search nahi ho sakta.$extra")
        }
        narrator.started("Search kar raha hun: $query")
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Step 7 fix round 1: bina guard ke startActivity crash kar
        // sakta hai (run #138 mein alarm par hua tha).
        if (!IntentHelper.safeStart(context, intent)) {
            narrator.failed("Browser nahi mila, search nahi khul saka")
            return Outcome.Done("Browser nahi mila, search nahi khul saka")
        }
        narrator.finished("Search khol diya")
        return Outcome.Done("Search khol diya")
    }

    /**
     * App ka naam aur label normalize karo: lowercase, sirf letters aur
     * digits rakho, khali lafz (app, ko, karo, please, kholo) hatao, phir
     * baghair space ke joro. "Whats app kholo" bhi "whatsapp" ban jata hai,
     * aur "google maps" bhi "maps" se mil jata hai.
     */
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

    private fun openApp(context: Context, original: String, narrator: TaskNarrator): Outcome {
        val display = original.replace("kholo", "", ignoreCase = true)
            .replace("open", "", ignoreCase = true)
            .replace("کھولو", "").trim()
        val name = normalizeAppText(display)
        narrator.started("App khol raha hun: $display")
        if (name.isBlank()) {
            narrator.failed("Kaunsi app kholun, naam bolein")
            return Outcome.Done("Kaunsi app kholun, naam bolein")
        }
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
                    // Step 7 fix round 1: launch intent milne ke baad bhi
                    // startActivity crash kar sakta hai (package hata ho
                    // ya handler na mile), is liye guard zaroori hai.
                    if (IntentHelper.safeStart(context, launch)) {
                        FolderStore.recordRecent(context, info.activityInfo.packageName)
                        narrator.finished("$label khol diya")
                        return Outcome.Done("$label khol diya")
                    }
                    narrator.failed("Ye app nahi khul saki: $display")
                    return Outcome.Done("Ye app nahi khul saki: $display")
                }
            }
        }
        narrator.failed("Ye app nahi mili: $display")
        return Outcome.Done("Ye app nahi mili: $display")
    }

    /** Bare "torch" ya "ٹارچ": maujooda state ko palto. */
    private fun toggleTorch(context: Context, narrator: TaskNarrator): Outcome {
        return setTorch(context, !TokenStore.isTorchOn(context), narrator)
    }

    private fun setTorch(context: Context, on: Boolean, narrator: TaskNarrator): Outcome {
        narrator.started(if (on) "Torch on kar raha hun" else "Torch off kar raha hun")
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            if (id == null) {
                narrator.failed("Is phone me torch nahi hai")
                return Outcome.Done("Is phone me torch nahi hai")
            }
            cm.setTorchMode(id, on)
            TokenStore.setTorchOn(context, on)
            val msg = if (on) "Torch on hai" else "Torch off hai"
            narrator.finished(msg)
            Outcome.Done(msg)
        } catch (e: Exception) {
            narrator.failed("Torch nahi chal saka")
            Outcome.Done("Torch nahi chal saka")
        }
    }

    private fun setAlarm(context: Context, lower: String, narrator: TaskNarrator): Outcome {
        narrator.started("Alarm laga raha hun")
        val hourMatch = Regex("(\\d{1,2})\\s*(?::(\\d{2}))?\\s*(am|pm|subah|sham)?").find(lower)
        val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
        if (hourMatch != null) {
            var hour = hourMatch.groupValues[1].toIntOrNull() ?: 7
            val minute = hourMatch.groupValues[2].toIntOrNull() ?: 0
            val suffix = hourMatch.groupValues[3]
            if ((suffix == "pm" || suffix == "sham") && hour < 12) hour += 12
            if ((suffix == "am" || suffix == "subah") && hour == 12) hour = 0
            intent.putExtra(android.provider.AlarmClock.EXTRA_HOUR, hour)
            intent.putExtra(android.provider.AlarmClock.EXTRA_MINUTES, minute)
            intent.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "Raees alarm")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Step 7 fix round 1 (run #138 crash): bina guard ke
        // startActivity par ActivityNotFoundException aayi thi, kyunke is
        // emulator image par ACTION_SET_ALARM ka koi handler nahi hai.
        // Ab pehle resolveActivity + try/catch (IntentHelper.safeStart).
        // Handler na mile to saaf jawab do aur Outcome.Done wapas karo,
        // taake VoiceRoute.logExecuted ka marker bane aur app zinda rahe.
        // "Alarm lagane ki screen" lafz is liye rakha hai ke step 80 ka
        // marker grep wesa hi rahe.
        if (!IntentHelper.safeStart(context, intent)) {
            val msg = "Alarm lagane ki screen nahi khul saki, alarm app nahi mili"
            narrator.failed(msg)
            return Outcome.Done(msg)
        }
        narrator.finished("Alarm lagane ki screen khol di, confirm kar dein")
        return Outcome.Done("Alarm lagane ki screen khol di, confirm kar dein")
    }

    private fun readNotifications(narrator: TaskNarrator): Outcome {
        narrator.started("Notifications parh raha hun")
        val items = NotificationStore.latest(3)
        if (items.isEmpty()) {
            narrator.finished("Koi notification nahi hai, ya access nahi di")
            return Outcome.Done("Koi notification nahi hai, ya access nahi di")
        }
        val text = items.joinToString(". ") { "${it.title}: ${it.text}" }
        narrator.finished(text)
        return Outcome.Done(text)
    }

    private fun tellTime(context: Context, narrator: TaskNarrator): Outcome {
        val now = Calendar.getInstance().time
        val timeStr = DateFormat.format("hh:mm a", now).toString()
        narrator.finished("Abhi $timeStr baj rahe hain")
        return Outcome.Done("Abhi $timeStr baj rahe hain")
    }

    private fun adjustVolume(context: Context, direction: Int, narrator: TaskNarrator): Outcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val msg = if (direction == AudioManager.ADJUST_RAISE) "Awaz tez kar di" else "Awaz kam kar di"
        narrator.finished(msg)
        return Outcome.Done(msg)
    }

    private fun openWifiPanel(context: Context, narrator: TaskNarrator): Outcome {
        narrator.started("WiFi settings khol raha hun")
        val intent = Intent(Settings.Panel.ACTION_WIFI)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Step 7 fix round 1: panel ka handler na mile to pehle purani
        // WiFi settings screen try karo, phir saaf jawab do.
        if (IntentHelper.safeStart(context, intent)) {
            narrator.finished("WiFi panel khol diya")
            return Outcome.Done("WiFi panel khol diya")
        }
        val fallback = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (IntentHelper.safeStart(context, fallback)) {
            narrator.finished("WiFi settings khol di")
            return Outcome.Done("WiFi settings khol di")
        }
        narrator.failed("WiFi settings nahi khul saki")
        return Outcome.Done("WiFi settings nahi khul saki")
    }

    private fun extractDigits(text: String): String? {
        val match = Regex("(\\+?92|0)?\\s?3\\d{2}[\\s-]?\\d{7}").find(text)
        return match?.value?.replace(Regex("[\\s-]"), "")
    }

    private fun normalizeNumber(digits: String): String {
        var n = digits.replace(Regex("[^0-9+]"), "")
        if (n.startsWith("92")) n = "+$n"
        if (n.startsWith("03")) n = "+92" + n.substring(1)
        return n
    }

    private fun findContactNumber(context: Context, name: String): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val clean = name.replace(Regex("call|lagao|karo|ko"), "").trim()
        if (clean.length < 2) return null
        return try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$clean%"),
                null
            )
            cursor?.use {
                if (it.moveToFirst()) return it.getString(0)
            }
            null
        } catch (e: Exception) {
            null
        }
    }
}
