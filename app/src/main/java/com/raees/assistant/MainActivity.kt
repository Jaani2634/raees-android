package com.raees.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.raees.assistant.databinding.ActivityMainBinding
import okhttp3.Call
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Raees Assistant ki pehli screen: Jarvis HUD, voice aur chat.
 *
 * Android 10 se 15 tak kaam karta hai:
 * - Edge-to-edge: Android 15 par insets handle hote hain, purane par bhi safe.
 * - Notification permission: Android 13+ par runtime me mangi jati hai.
 * - Storage permission: Android 13+ par READ_MEDIA_AUDIO, us se pehle
 *   READ_EXTERNAL_STORAGE. Music MediaStore se chalta hai (scoped storage).
 */
class MainActivity : AppCompatActivity(), TaskNarrator.NarrationListener {

    private lateinit var binding: ActivityMainBinding
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var piperSpeaking = false
    private var neuralSpeaking = false
    private var fridaySpeaking = false

    /** Aik Awaaz lock (v0.2.0 follow-up): system TTS ka VoiceManager
     * generation. Field is liye hai ke speakSystem() sync hai —
     * tts.speak() fori wapas aata hai, awaz baad mein bajti hai. Local
     * val hota to stopVoiceSession tak na pahunchta, aur speakSystem
     * ke end par fori release lock ko bekar kar deta (TTS abhi bol
     * raha hota, agla Piper acquire us ko rok na pata). */
    private var systemTtsGen = 0L

    /** Realtime Phase 1 (v0.2.0): chalu SSE stream, us ka TTS queue,
     *  aur stream generation (purana stream cancel ho to us ke late
     *  callback naye stream me dakhal na dein). */
    private var activeStreamCall: Call? = null
    private var streamingTts: StreamingSpeaker? = null
    private var streamGeneration = 0
    private var speechRecognizer: SpeechRecognizer? = null
    private var vosk: VoskHelper? = null
    private var networkMonitor: NetworkMonitor? = null
    private var isOnline = false
    private var listening = false
    /** Touchless continuous conversation: jawab ke baad khud
     *  dobara sunna. Chain gin-ti loop rokne ke liye hai. */
    private var continuousChain = 0
    private var relistenRunnable: Runnable? = null
    private lateinit var narrator: TaskNarrator

    /** Step 6 (v0.1.9): boot animation view, aik waqt mein aik hi. */
    private var bootView: BootAnimationView? = null

    /** Step 5 (v0.1.8): idle greeting — 10 minute koi interaction na ho
     * to Raees khud halki greeting de (aik session mein aik dafa). */
    private val idleHandler = Handler(Looper.getMainLooper())
    private var idleGreetingShown = false
    // Step 6 fix round 1: force ki hui greeting pending hai ya nahi.
    // resetIdleTimer() is ko cancel na kare, warna forceIdleGreeting
    // ka 500ms runnable kabhi fire nahi hota (run #129: onCreate mein
    // force ke foran baad resetIdleTimer ne use hata kar 10 minute par
    // post kar diya tha, is liye greeting dump mein kabhi nahi aayi).
    private var idleGreetingForced = false
    private val idleGreetingRunnable = Runnable {
        idleGreetingForced = false
        if (!idleGreetingShown && !isFinishing) {
            idleGreetingShown = true
            val greeting = idleGreetingText()
            Log.d("RaeesIdle", "greeting shown")
            // Step 6 fix round 2: greeting heardText mein bhi dikhao,
            // taake HUD ki dump mein aaye. Chat pane HUD par render
            // nahi hota, is liye sirf addChatMessage se greeting kabhi
            // dump mein nahi aati thi (run #132: IDLE-FAIL, heardText
            // tab bhi "Tap the orb to speak" hi tha).
            binding.heardText.text = greeting
            addChatMessage("RAEES", greeting)
            speak(greeting)
        }
    }

    /** Screenshot permission ka launcher: ek dafa grant ho to intruder screenshot banta hai. */
    private val screenshotPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            ScreenshotHelper.onPermissionGranted(this, result.resultCode, result.data!!)
            Toast.makeText(this, "Screenshot permission mil gayi", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Screenshot permission nahi mili, screenshot nahi liya jayega", Toast.LENGTH_LONG).show()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) {
            startVoiceSession()
        } else {
            showStatus(getString(R.string.err_mic), ReactorView.ReactorState.IDLE)
        }
    }

    private val backupCreateLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(BackupHelper.exportData(this).toString(2).toByteArray())
                }
                // v0.1.8 backup fix: SAF write ka logcat saboot, taake
                // emulator test mein saaf dikhe ke file bani ya nahi.
                Log.d("RaeesBackup", "backup written: $uri")
                Toast.makeText(this, R.string.backup_done, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Log.e("RaeesBackup", "backup write failed: ${e.message}")
                Toast.makeText(this, "Backup nahi ban saka", Toast.LENGTH_SHORT).show()
            }
        } else {
            Log.d("RaeesBackup", "backup cancelled (no uri, picker band)")
        }
    }

    private val backupOpenLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val ok = BackupHelper.importData(this, JSONObject(text))
                Toast.makeText(
                    this,
                    if (ok) getString(R.string.restore_done) else "Restore nahi ho saka",
                    Toast.LENGTH_SHORT
                ).show()
                if (ok) recreate()
            } catch (e: Exception) {
                Toast.makeText(this, "Restore nahi ho saka", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == VoiceService.ACTION_WAKE_WORD) {
                startVoiceSession()
            }
        }
    }

    /** Stage 2: background se aane wali HUD state reactor par dikhao.
     * Step 7 (v0.1.9): teen feedback states ka Urdu label bhi status
     * par dikhao (Sun raha hun / Samajh gaya / Kar raha hun). Sirf
     * in teen states par statusText badalta hai, baqi states ka text
     * wesa hi rehta hai jesa showStatus ya speak ne lagaya tha. */
    private val hudStateListener = HudStateBus.Listener { state ->
        Log.d("RaeesHud", "HUD state: $state")
        runOnUiThread {
            try {
                binding.reactor.setHudState(state)
                when (state) {
                    HudState.LISTENING, HudState.THINKING, HudState.EXECUTING ->
                        binding.statusText.text = VoiceRoute.stateText(state)
                    else -> { }
                }
            } catch (e: Exception) {
            }
        }
    }

    /** Remote command se bheja gaya "speak": app khuli ho to bol kar sunata hai. */
    private val remoteSpeakReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val text = intent?.getStringExtra("text").orEmpty()
            if (text.isNotBlank()) {
                addChatMessage("RAEES", text)
                speak(text)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Save ki hui language aur theme pehle lagti hai.
        LanguageHelper.applyLocale(LanguageHelper.getLocaleTag(this))
        ThemeHelper.applyMode(ThemeHelper.getMode(this))
        super.onCreate(savedInstanceState)
        // Crash handler sab se pehle: aage kuch bhi phate to wajah phone me save ho.
        CrashLog.install(this)
        // v7 onboarding: pehli dafa install ke baad setup dikhao.
        if (!SettingsStore.isOnboarded(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Pichli dafa crash hua tha to log share karne ka option dikhao.
        CrashLog.showIfPresent(this)

        // Step 6 (v0.1.9): boot animation — app khulte waqt intro.
        safeRun("boot") { showBootAnimation() }

        // Lock screen par dikhana: proactive ya routine se khule to lock screen par dikhe.
        if (intent?.getBooleanExtra("show_on_lockscreen", false) == true) {
            ScreenLockHelper.showOnLockScreen(this)
        }
        SecurityManager.markActive(this)

        // v7 branding: config se aati hai (naam + byline), hardcode nahi.
        Branding.applyTo(binding.brandText)
        // Royal theme (v0.2.0): chat screen ka chrome gold + black.
        applyRoyalChatStyling()
        syncBrandingFromServer()
        scheduleUpdateCheck()

        // Edge-to-edge: Android 15 par status/nav bar ke neeche content na chhupe.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // v7 car mode aur lite mode: onboarding/settings se on ho to apply karo.
        CarMode.apply(this, binding.statusText, null, binding.btnListen)
        LiteMode.apply(this, binding.waveform, binding.reactor)

        narrator = TaskNarrator(this)
        // v0.1.8 Step 4: pichli session resume — aakhri baat-cheet
        // (6 messages) chat mein wapas dikhao. Session purani ho to
        // kuch nahi dikhta, nayi shuruaat hoti hai.
        SessionManager.restoreHistory(this) { pairs ->
            runOnUiThread {
                if (pairs.isNotEmpty()) {
                    addChatMessage("RAEES", "Pichli baat-cheet se resume ho raha hai")
                    pairs.forEach { (who, msg) -> addChatMessage(who, msg) }
                }
            }
        }
        vosk = VoskHelper(this)
        // Step 7 (v0.1.9): Groq key ki status aik dafa parho, taake
        // voice route ko pata chale ke Whisper rasta chalega ya nahi.
        // Token na ho to skip; fail ho to khamoshi se offline rasta
        // chale, app ko kuch nahi hota.
        if (TokenStore.hasToken(this)) {
            KeyStatus.fetch(this) { rows ->
                if (rows != null) {
                    VoiceRoute.groqConfiguredCached = rows.any { it.kind == "groq" && it.configured }
                    VoiceRoute.sttConfiguredCached = rows.any {
                        it.kind in listOf("speechmatics", "deepgram", "groq") && it.configured
                    }
                    Log.d("RaeesVoiceRoute", "stt configured=${VoiceRoute.sttConfiguredCached} groq=${VoiceRoute.groqConfiguredCached}")
                    // Realtime Phase 1: neural TTS key (Google Cloud
                    // TTS ya ElevenLabs) hai ya nahi, taake bolne
                    // se pehle pata ho ke neural awaz try karni
                    // hai ya seedha Piper fallback lena hai.
                    NeuralTtsEngine.setConfigured(
                        rows.any { (it.kind == "google_tts" || it.kind == "elevenlabs") && it.configured }
                    )
                }
            }
        }
        // Step 8 (v0.1.9): missed-call detection shuru karo. Missed
        // call par MissedCallHandler chalta hai (allowlist par auto
        // text, ajnabi par sirf draft, reminder aur summary).
        // Permission na ho to start() false dega, crash nahi; test
        // hook (CallDetector.simulate) phir bhi chalta hai.
        safeRun("calldetector") {
            val detector = CallDetector.get(this)
            detector.setListener(object : CallDetector.Listener {
                override fun onIncomingCall(number: String, name: String?) {
                    // Step 9 (v0.1.9): Call Agent live. Live switch ON
                    // ho aur caller allowlist mein ho to overlay
                    // dikhega aur agent khud jawab dega; warna kuch
                    // nahi hota, call aam tareeqe se bajti rehti hai.
                    CallAgentLive.onIncomingCall(applicationContext, number, name)
                }

                override fun onCallEnded(
                    number: String,
                    name: String?,
                    durationSec: Long,
                    missed: Boolean
                ) {
                    if (missed) {
                        MissedCallHandler.onMissedCall(applicationContext, number, name)
                    }
                }
            })
            detector.start()
        }
        // v0.1.8 Step 6: SMS OTP sunna shuru karo (User Consent API).
        // OTP aane par system dialog aayega, user Allow kare to hi OTP
        // parha jayega. Consent 5 minute ka hota hai, is liye onResume
        // par dobara shuru hota hai. Play Services na ho to false,
        // app phir bhi chalti hai.
        try {
            SmsOtpHelper.startListening(this)
        } catch (e: Exception) {
        }
        // Stage 2: VAD (khamoshi par sunna khud ruke) aur HUD state bus.
        safeRun("vad") { vosk?.setVadHelper(VadHelper(this)) }
        HudStateBus.addListener(hudStateListener)
        // v0.1.7: bundled packs (Vosk + Piper) background mein tayyar karo,
        // pehli dafa khulte hi, bina download ke.
        BundledPacks.prepareAllInBackground(this)
        safeRun("tts") { setupTts() }
        setupButtons()
        // Step 6 (v0.1.9): HUD modules — 6 cards (Voice, Memory, Web,
        // Images, Email, Phone).
        safeRun("hudmodules") { HudModules.refresh(this, binding.hudModules) }
        checkServerHealth()

        safeRun("monitor") {
            // Smart Router (v0.2.0): network validated hona = server
            // reachable hona nahi. Online aate hi fori "online" na
            // dikhao — SmartRouter probe (health) se faisla hoga.
            // Network toote to fori offline + probe cache saaf.
            networkMonitor = NetworkMonitor(this) { online ->
                runOnUiThread {
                    if (!online) {
                        SmartRouter.noteNetworkLost()
                        isOnline = false
                        binding.serverText.text = getString(R.string.status_offline)
                        binding.serverText.setTextColor(
                            ContextCompat.getColor(this, R.color.jarvis_amber)
                        )
                    } else {
                        SmartRouter.noteNetworkAvailable()
                        checkServerHealth()
                    }
                }
            }
            networkMonitor?.start()

            registerReceiver(wakeReceiver, IntentFilter(VoiceService.ACTION_WAKE_WORD), RECEIVER_NOT_EXPORTED)
        }

        // Speed (v1.0.0): khudkaar scheduling pehli frame ke baad,
        // taake home/chat fori khule. Kaam wahi hai, sirf waqt
        // peeche gaya hai — koi feature nahi hata.
        binding.root.post {
            safeRun("schedulers") {
                RoutineScheduler.scheduleAll(this)
                ProactiveScheduler.scheduleAll(this)
                HabitEngine.scheduleHabitChecks(this)
                ReminderEngine.scheduleCalendarReminders(this)
                scheduleDailySummary()
                scheduleAutoBackup()
                // Step 4 (v0.1.9): routine mining raat ko charging par.
                RoutineMinerWorker.schedule(this)
            }
            safeRun("organize") { maybeNotifyOrganizeSuggestion() }
        }

        // Organize notification tap ki ho to dialog on-demand dikhao.
        if (intent?.getBooleanExtra("show_organize", false) == true) {
            safeRun("organize-dialog") { showOrganizeSuggestion() }
        }

        // Remote commands: laptop/dashboard se phone par song chalana.
        // Speed (v1.0.0): poll pehli frame ke baad, receiver fori.
        safeRun("remote-commands") {
            RemoteCommandPoller.schedule(this)
            binding.root.post { RemoteCommandPoller.pollNow(this) }
            registerReceiver(
                remoteSpeakReceiver,
                IntentFilter(RemoteCommandPoller.ACTION_REMOTE_SPEAK),
                RECEIVER_NOT_EXPORTED
            )
        }

        intent?.getStringExtra("proactive_text")?.let { proactiveText ->
            addChatMessage("RAEES", proactiveText)
            speak(proactiveText)
        }

        // v0.1.8 Step 7: test hook ya kisi intent se voice text aaye to
        // wahi rasta chalao jo mic/type se chalta hai.
        intent?.getStringExtra("raees_voice_text")?.let { hookText ->
            if (hookText.isNotBlank()) {
                binding.root.post { handleVoiceText(hookText) }
            }
        }

        // Friday test hook (v0.2.0): seedha bolna, agent loop ke baghair.
        // Emulator mein LiteBrain ka koi jawab pack phrase se match nahi
        // karta, is liye pack/fallback rasta sirf isi se test hota hai.
        intent?.getStringExtra("raees_speak_text")?.let { speakText ->
            if (speakText.isNotBlank()) {
                binding.root.post { speak(speakText) }
            }
        }

        if (intent?.getBooleanExtra("auto_listen", false) == true) {
            Log.d("RaeesCoreTap", "onCreate: auto_listen=true, requestMicAndListen post kar raha hun")
            binding.btnListen.post { requestMicAndListen() }
        }

        // Step 6 (v0.1.9): test hook se boot animation ya idle greeting.
        if (intent?.getBooleanExtra("show_boot", false) == true) {
            safeRun("boot-extra") { showBootAnimation() }
        }
        if (intent?.getBooleanExtra("force_idle_greeting", false) == true) {
            safeRun("idle-force") { forceIdleGreeting() }
        }

        // Koi unseen intruder koshish ho to app khulte hi yaad dilayein.
        safeRun("intruder") { checkPendingIntruderReminder() }

        // Step 5: idle greeting ka timer shuru karo (10 minute khamoshi par).
        resetIdleTimer()
    }

    /** Startup ka ek hissa fail ho to poori app na mare: log karo, aage badho. */
    private fun safeRun(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            // Exception hi nahi, Error bhi pakro: startup block mein native
            // lib load (Vosk/Sherpa/onnx) UnsatisfiedLinkError de sakta hai,
            // jo Error hai. Is ka maqsad hi ye hai ke aik hissa fail ho to
            // poori app na mare — Error ko chhor dena is maqsad ko tor deta hai.
            Log.e("RaeesStartup", "$name failed", e)
        }
    }

    /** Server ki /api/branding se byline sync karo (future update ka rasta). */
    private fun syncBrandingFromServer() {
        val server = TokenStore.getServer(this)
        val token = TokenStore.getToken(this)
        if (server.isBlank() || token.isBlank()) return
        Thread {
            try {
                val url = java.net.URL(server.trimEnd('/') + "/api/branding")
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("X-Raees-Token", token)
                }
                if (conn.responseCode == 200) {
                    val json = org.json.JSONObject(conn.inputStream.bufferedReader().readText())
                    val byline = json.optString("byline", "")
                    if (byline.isNotBlank()) {
                        Branding.syncFromServer(this, byline)
                        runOnUiThread { Branding.applyTo(binding.brandText) }
                    }
                }
            } catch (e: Exception) {
                // Server na mile to purani branding rehti hai, kabhi crash nahi.
            }
        }.start()
    }

    /** Rozana update check schedule karo (WorkManager, app band ho to bhi). */
    private fun scheduleUpdateCheck() {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "raees_update_check", ExistingPeriodicWorkPolicy.KEEP, request
        )
        checkUpdateNow()
    }

    /** Abhi version check karo, naya version ho to prompt dikhao.
     *  Pehle GitHub releases (koi token nahi chahiye), nahi mile to
     *  server /api/version fallback. Download id save hoti hai, taake
     *  download poora hone par install prompt aa sake. */
    private fun checkUpdateNow() {
        Thread {
            val info = UpdateChecker.checkGitHubRelease()
                ?: run {
                    val server = TokenStore.getServer(this)
                    val token = TokenStore.getToken(this)
                    if (server.isBlank() || token.isBlank()) return@run null
                    UpdateChecker.checkForUpdate(server, token)
                }
                ?: return@Thread
            UpdateChecker.markChecked(this)
            if (!UpdateChecker.isUpdateAvailable(this, info)) return@Thread
            UpdateChecker.savePendingUpdate(this, info.versionName, info.apkUrl)
            runOnUiThread {
                DialogHelper.builder(this)
                    .setTitle(getString(R.string.update_available) + " " + info.versionName)
                    .setMessage(
                        if (info.changelog.isNotBlank()) info.changelog
                        else "A new version of Raees is available. Your data stays safe, no uninstall needed."
                    )
                    .setPositiveButton(getString(R.string.update_download)) { _, _ ->
                        val id = UpdateChecker.downloadApk(this, info)
                        UpdateChecker.saveDownloadId(this, id)
                        Toast.makeText(this, "Downloading update...", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(getString(R.string.update_later), null)
                    .show()
            }
        }.start()
    }

    private fun scheduleDailySummary() {
        val now = Calendar.getInstance()
        val delayMinutes = run {
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 2)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
            }
            (target.timeInMillis - now.timeInMillis) / 60000
        }
        val request = PeriodicWorkRequestBuilder<DailySummaryWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "raees_daily_summary", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    private fun scheduleAutoBackup() {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "raees_auto_backup", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    private fun showOrganizeSuggestion() {
        // On-demand dialog: sirf tab jab user notification tap kare ya
        // Settings se organize khole. Launch par khud se kabhi nahi.
        val suggestions = OrganizeEngine.analyze(this)
        val first = suggestions.firstOrNull() ?: return
        DialogHelper.builder(this)
            .setTitle(getString(R.string.organize_title))
            .setMessage("${first.title}\n${first.detail}")
            .setPositiveButton("Haan, karo") { _, _ ->
                Thread {
                    val done = when (first.kind) {
                        "photos" -> OrganizeEngine.organizePhotosByMonth(this)
                        else -> OrganizeEngine.organizeAppsByCategory(this)
                    }
                    runOnUiThread {
                        Toast.makeText(this, "$done cheezein sort kar di", Toast.LENGTH_SHORT).show()
                    }
                }.start()
            }
            .setNegativeButton("Nahi", null)
            .show()
    }

    /**
     * v0.1.6: organize suggestion launch par khud se dialog nahi dikhata.
     * Din me aik dafa aik dismissible notification aati hai, tap karne
     * par dialog khulta hai. Band karna ho to Settings > Automatic work
     * se Organize off karein.
     */
    private fun maybeNotifyOrganizeSuggestion() {
        if (!SafetyPolicy.isCategoryOn(this, SafetyPolicy.CAT_ORGANIZE)) return
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
        val prefs = getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
        if (prefs.getString("organize_last_day", "") == today) return
        val suggestions = OrganizeEngine.analyze(this)
        val first = suggestions.firstOrNull() ?: return
        prefs.edit().putString("organize_last_day", today).apply()
        NotificationHelper.showOrganize(
            this,
            getString(R.string.organize_notify_title),
            getString(R.string.organize_notify_text, "${first.title} ${first.detail}")
        )
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        SecurityManager.markActive(this)
        // Step 5: interaction hui to idle timer dobara shuru karo.
        resetIdleTimer()
    }

    override fun onResume() {
        super.onResume()
        if (SecurityManager.needsPinUnlock(this)) {
            showPinUnlockDialog()
        }
        // Step 5: wapas aaye to idle timer dobara shuru karo.
        resetIdleTimer()
        // v0.1.8 Step 6: OTP consent 5 minute ka hota hai, wapas aane
        // par dobara shuru karo taake OTP miss na ho.
        try {
            SmsOtpHelper.startListening(this)
        } catch (e: Exception) {
        }
    }

    /**
     * v0.1.8 Step 6: SMS OTP consent dialog ka natija. Allow hua to
     * OTP milta hai — sirf clipboard mein copy hota hai aur chat mein
     * dikhta hai, kahin SAVE NAHI hota (na DB, na chat history, na
     * learning data). Is liye yahan saveChat/recordTurn nahi bulaya.
     */
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val otp = SmsOtpHelper.handleActivityResult(requestCode, resultCode, data)
            ?: return
        val msg = "OTP mil gaya: $otp — clipboard mein copy kar diya hai, paste kar do. (OTP kahin save nahi hua.)"
        addChatMessage("RAEES", msg)
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Raees OTP", otp))
        } catch (e: Exception) {
        }
        speakWithEmotion(msg, EmotionEngine.detect(msg))
    }

    /**
     * Notification tap (organize suggestion) jab app pehle se khuli ho:
     * onCreate nahi chalta, is liye yahan extra parho.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("show_organize", false)) {
            safeRun("organize-dialog") { showOrganizeSuggestion() }
        }
        // Step 6 (v0.1.9): test hook se boot animation ya idle greeting
        // (singleTop: nayi instance nahi banti, yahan se chalti hai).
        if (intent.getBooleanExtra("show_boot", false)) {
            safeRun("boot-extra") { showBootAnimation() }
        }
        if (intent.getBooleanExtra("force_idle_greeting", false)) {
            safeRun("idle-force") { forceIdleGreeting() }
        }
        // v0.1.8 Step 7: test hook se voice text (singleTop: nayi
        // instance nahi banti, yahan se wahi rasta chalta hai).
        intent.getStringExtra("raees_voice_text")?.let { hookText ->
            if (hookText.isNotBlank()) {
                binding.root.post { handleVoiceText(hookText) }
            }
        }
        // Friday test hook (v0.2.0): seedha bolna, agent loop ke baghair
        // (singleTop: nayi instance nahi banti, yahan se chalti hai).
        intent.getStringExtra("raees_speak_text")?.let { speakText ->
            if (speakText.isNotBlank()) {
                binding.root.post { speak(speakText) }
            }
        }
    }

    private fun setupTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // v7 TTS: speech language + male/female voice, SettingsStore se.
                // UI English hai, bolna user ki chosen language me hota hai.
                val speechTag = SettingsStore.getSpeechLang(this@MainActivity)
                val speechLocale = VoiceLanguages.ONLINE_LANGUAGES
                    .firstOrNull { it.tag == speechTag }?.ttsLocaleTag ?: "ur-PK"
                val ok = VoiceSettings.applyTo(
                    tts!!, speechLocale, SettingsStore.getVoiceGender(this@MainActivity)
                )
                if (!ok) {
                    val urdu = tts?.setLanguage(Locale("ur", "PK"))
                    if (urdu == TextToSpeech.LANG_MISSING_DATA || urdu == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.US)
                    }
                }
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        runOnUiThread {
                            binding.statusText.text = getString(R.string.status_speaking)
                            binding.reactor.setState(ReactorView.ReactorState.SPEAKING)
                            binding.waveform.setActive(true)
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread {
                            binding.reactor.setState(ReactorView.ReactorState.IDLE)
                            binding.waveform.setActive(false)
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        runOnUiThread {
                            binding.reactor.setState(ReactorView.ReactorState.IDLE)
                            binding.waveform.setActive(false)
                        }
                    }
                })
            }
        }
    }

    fun speak(text: String) {
        speakWithEmotion(text, EmotionEngine.Emotion.SERIOUS)
    }

    /** Emotion ke hisab se TTS pitch/rate aur reactor color badalta hai.
     *  v0.1.7: Urdu/Roman Urdu ho to Piper offline voice (Fasih/Aegis)
     *  pehle, English ho to system TTS. Piper na chale to system fallback.
     *  Realtime Phase 1: online ho aur neural key ho (ya abhi maloom
     *  na ho) to pehle neural awaz (Google Cloud TTS, phir ElevenLabs,
     *  server /api/tts se) try karo. Neural fail ho ya key na ho to
     *  Piper offline fallback, phir bhi na chale to system TTS. */
    fun speakWithEmotion(text: String, emotion: EmotionEngine.Emotion) {
        binding.reactor.setEmotion(emotion)
        val choice = PiperTtsEngine.getVoiceChoice(this)
        // Friday (Qwen3-TTS clone, English only): Urdu/Roman-Urdu gate
        // ko bypass karo, English jawab kabhi system TTS par seedha
        // na jayein. Tarteeb: online Friday, phir offline phrase
        // pack, phir Piper fallback, aakhir me system TTS.
        if (choice == PiperTtsEngine.VOICE_FRIDAY) {
            speakFriday(text, emotion)
            return
        }
        // Urdu (v0.2.0): isRomanUrdu() sirf dict coverage dekhta tha —
        // dict gap wale Roman Urdu jumle English awaz mein bole jate
        // the. isProbablyRomanUrdu() aam lafz bhi dekhta hai, aur
        // toUrduScriptIfRoman() Urdu script ho to wese hi chhor deta hai.
        // Neural/Piper call sites wese hi hain, sirf input badla hai.
        if (choice != PiperTtsEngine.VOICE_SYSTEM &&
            (Transliteration.hasUrduScript(text) || Transliteration.isProbablyRomanUrdu(this, text))
        ) {
            val voice = if (choice == PiperTtsEngine.VOICE_AEGIS) {
                PiperTtsEngine.VOICE_AEGIS
            } else {
                PiperTtsEngine.VOICE_FASIH
            }
            val urduText = Transliteration.toUrduScriptIfRoman(this, text)
            if (isOnline && NeuralTtsEngine.mayBeConfigured()) {
                neuralSpeaking = true
                NeuralTtsEngine.speak(
                    this, urduText, SettingsStore.getVoiceGender(this),
                    onAmplitude = { level ->
                        runOnUiThread { binding.waveform.setAmplitude(level) }
                    },
                    onStart = {
                        runOnUiThread {
                            binding.statusText.text = getString(R.string.status_speaking)
                            binding.reactor.setState(ReactorView.ReactorState.SPEAKING)
                            binding.waveform.setActive(true)
                        }
                    },
                    onDone = {
                        neuralSpeaking = false
                        runOnUiThread {
                            binding.reactor.setState(ReactorView.ReactorState.IDLE)
                            binding.waveform.setActive(false)
                        }
                    },
                    onError = { reason ->
                        neuralSpeaking = false
                        runOnUiThread {
                            if (reason == NeuralTtsEngine.Reason.NO_KEY) {
                                showNeuralKeyMissingOnce()
                            }
                            speakPiper(text, urduText, voice, emotion)
                        }
                    }
                )
                return
            }
            speakPiper(text, urduText, voice, emotion)
            return
        }
        speakSystem(text, emotion)
    }

    /**
     * Neural key nahi hai to aik dafa session mein Toast se batao ke
     * neural awaz ke liye key chahiye aur Piper se bol raha hun.
     * Har jawab par dobara nahi, warna har baat par Toast aayega
     * (error loop jesi feeling). KeyStatus screen par hamesha
     * status dikhta rehta hai.
     */
    private var neuralKeyMissingTold = false

    private fun showNeuralKeyMissingOnce() {
        if (neuralKeyMissingTold) return
        neuralKeyMissingTold = true
        Toast.makeText(
            this,
            "Neural awaz ke liye Google Cloud TTS ya ElevenLabs key nahi hai, Piper se bol raha hun",
            Toast.LENGTH_LONG
        ).show()
    }

    /** Piper offline rasta (Fasih/Aegis). Na chale to system TTS. */
    private fun speakPiper(text: String, urduText: String, voice: String, emotion: EmotionEngine.Emotion) {
        piperSpeaking = true
        PiperTtsEngine.speak(
            this, urduText, voice,
            onAmplitude = { level ->
                runOnUiThread { binding.waveform.setAmplitude(level) }
            },
            onStart = {
                runOnUiThread {
                    binding.statusText.text = getString(R.string.status_speaking)
                    binding.reactor.setState(ReactorView.ReactorState.SPEAKING)
                    binding.waveform.setActive(true)
                }
            },
            onDone = {
                piperSpeaking = false
                runOnUiThread {
                    binding.reactor.setState(ReactorView.ReactorState.IDLE)
                    binding.waveform.setActive(false)
                }
            },
            onError = {
                piperSpeaking = false
                runOnUiThread { speakSystem(text, emotion) }
            }
        )
    }

    /**
     * Friday voice rasta (Qwen3-TTS clone, English only). Online ho to
     * pehle server Friday try karo (provider "friday", koi key nahi
     * chahiye, 150 s read timeout). Fail ho ya offline ho to phrase
     * pack, phir Piper fallback. Friday ke liye neural key wali
     * showNeuralKeyMissingOnce() Toast nahi: Friday keyless hai.
     */
    private fun speakFriday(text: String, emotion: EmotionEngine.Emotion) {
        if (isOnline) {
            fridaySpeaking = true
            NeuralTtsEngine.speakFriday(
                this, text, SettingsStore.getVoiceGender(this),
                onAmplitude = { level ->
                    runOnUiThread { binding.waveform.setAmplitude(level) }
                },
                onStart = {
                    runOnUiThread {
                        binding.statusText.text = getString(R.string.status_speaking)
                        binding.reactor.setState(ReactorView.ReactorState.SPEAKING)
                        binding.waveform.setActive(true)
                    }
                },
                onDone = {
                    fridaySpeaking = false
                    runOnUiThread {
                        binding.reactor.setState(ReactorView.ReactorState.IDLE)
                        binding.waveform.setActive(false)
                    }
                },
                onError = {
                    fridaySpeaking = false
                    runOnUiThread { speakFridayPackOrPiper(text, emotion) }
                }
            )
            return
        }
        speakFridayPackOrPiper(text, emotion)
    }

    /**
     * Friday offline phrase pack, phir Piper fallback. Pack play()
     * false de (koi match nahi ya file missing) to fori Piper par
     * jao; play() true de to onDone/onError callbacks faisla karte
     * hain. System TTS yahan seedha kabhi nahi: wo sirf Piper ke
     * onError se aata hai (speakPiper ke andar).
     */
    private fun speakFridayPackOrPiper(text: String, emotion: EmotionEngine.Emotion) {
        val started = FridayVoicePack.play(
            this, text,
            onAmplitude = { level ->
                runOnUiThread { binding.waveform.setAmplitude(level) }
            },
            onStart = {
                runOnUiThread {
                    binding.statusText.text = getString(R.string.status_speaking)
                    binding.reactor.setState(ReactorView.ReactorState.SPEAKING)
                    binding.waveform.setActive(true)
                }
            },
            onDone = {
                fridaySpeaking = false
                runOnUiThread {
                    binding.reactor.setState(ReactorView.ReactorState.IDLE)
                    binding.waveform.setActive(false)
                }
            },
            onError = {
                fridaySpeaking = false
                runOnUiThread { speakPiperFallbackForFriday(text, emotion) }
            }
        )
        if (started) {
            // onStart async aata hai (prepare ke baad); us se pehle
            // StreamingSpeaker poll "band hai" dekh kar agla chunk
            // shuru na kare, is liye flag abhi se true karo.
            fridaySpeaking = true
            return
        }
        speakPiperFallbackForFriday(text, emotion)
    }

    /** Friday fallback: gender ke hisab se Fasih/Aegis Piper awaz. */
    private fun speakPiperFallbackForFriday(text: String, emotion: EmotionEngine.Emotion) {
        val voice = if (SettingsStore.getVoiceGender(this) == "female") {
            PiperTtsEngine.VOICE_AEGIS
        } else {
            PiperTtsEngine.VOICE_FASIH
        }
        val urduText = Transliteration.toUrduScriptIfRoman(this, text)
        speakPiper(text, urduText, voice, emotion)
    }

    /** Purana system TTS rasta (fallback + English). */
    private fun speakSystem(text: String, emotion: EmotionEngine.Emotion) {
        if (!ttsReady) {
            Toast.makeText(this, R.string.err_tts, Toast.LENGTH_SHORT).show()
            return
        }
        // Aik Awaaz lock (v0.2.0 follow-up): system TTS bhi lock le —
        // acquire purani awaz (Piper/Neural) band karta hai, aur naya
        // speakWithEmotion aaye to us ka acquire is TTS ko rokta hai.
        // Guard ke baad is liye: tts tayyar na ho to lock lena purani
        // awaz ko bekar mein maar deta, aur bolna kuch nahi.
        systemTtsGen = VoiceManager.acquire("main-system") { try { tts?.stop() } catch (e: Exception) { } }
        // Urdu (v0.2.0): Roman Urdu yahan bhi Urdu script mein badal
        // kar bolo (ur-PK system voice ke liye) — seedha Roman Urdu
        // English phonemes mein bolna hi asal shikayat thi. Pure
        // English jumle toUrduScriptIfRoman() se wese hi rehte hain.
        val speakText = Transliteration.toUrduScriptIfRoman(this, text)
        tts?.setPitch(emotion.pitch)
        tts?.setSpeechRate(emotion.rate)
        tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, "raees-${System.currentTimeMillis()}")
    }

    private fun setupButtons() {
        binding.btnListen.setOnClickListener {
            HapticHelper.tap(binding.btnListen)
            requestMicAndListen()
        }
        binding.btnStop.setOnClickListener { stopVoiceSession() }
        binding.btnSettings.setOnClickListener { showSettingsDialog() }
        binding.btnDownloadModel.setOnClickListener { downloadOfflineModel() }
        // Step 5: type kar ke command bhejo, aur mood picker kholo.
        binding.btnSend.setOnClickListener { sendTypedText() }
        binding.inputText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTypedText()
                true
            } else false
        }
        binding.btnMood.setOnClickListener { showMoodPickerDialog() }
        binding.switchAlwaysListen.isChecked = TokenStore.isAlwaysListen(this)
        binding.switchAlwaysListen.setOnCheckedChangeListener { _, checked ->
            onAlwaysListenChanged(checked)
        }
        binding.reactor.setOnClickListener {
            HapticHelper.tap(binding.reactor)
            requestMicAndListen()
        }
    }

    /**
     * Offline model seedha yahin se download karo, PacksActivity khole
     * baghair. Is me koi Wi-Fi pabandi nahi hai, mobile data par bhi
     * chalta hai. Model pehle se ho to wahi batao.
     */
    private fun downloadOfflineModel() {
        val helper = vosk ?: return
        if (helper.modelExists()) {
            showStatus(getString(R.string.model_already), ReactorView.ReactorState.IDLE)
            return
        }
        val sizeMb = VoiceLanguages.getOfflineModel(this).sizeMb
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            setPadding(48, 32, 48, 16)
        }
        val dialog = DialogHelper.builder(this)
            .setTitle(getString(R.string.offline_model_title))
            .setMessage(getString(R.string.model_downloading) + " (~$sizeMb MB)")
            .setView(progressBar)
            .setNegativeButton("Peeche") { d, _ -> d.dismiss() }
            .setCancelable(true)
            .create()
        dialog.show()
        DialogHelper.darkWindow(dialog)
        helper.downloadModel(
            onProgress = { p -> runOnUiThread { progressBar.progress = p } },
            onDone = { ok ->
                runOnUiThread {
                    if (dialog.isShowing) dialog.dismiss()
                    if (ok) {
                        showStatus(getString(R.string.model_downloaded), ReactorView.ReactorState.IDLE)
                    } else {
                        showStatus(getString(R.string.model_download_failed), ReactorView.ReactorState.IDLE)
                    }
                }
            }
        )
    }

    private fun requestMicAndListen() {
        Log.d("RaeesCoreTap", "requestMicAndListen: permission check")
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            startVoiceSession()
        }
    }

    private fun startVoiceSession() {
        if (listening) return
        listening = true
        binding.reactor.setState(ReactorView.ReactorState.LISTENING)
        binding.waveform.setActive(true)
        binding.statusText.text = getString(R.string.status_listening)
        // Step 7 (v0.1.9): aik saaf rasta, VoiceRoute.chooseRoute se.
        // Realtime Phase 1: online ho aur Groq key ho to poori baat
        // Groq Whisper se suno (Urdu STT ka default rasta). Vosk
        // sirf offline simple commands ke liye raha. Fix round 6:
        // isVoskUsable() — x86_64 emulator par Vosk native load
        // SIGILL se process maarta hai, is liye wahan Vosk rasta
        // bilkul na lo; online ho to Google STT, offline ho to message.
        // Asal phone (arm64) par rasta wese hi Vosk hai (offline).
        // Smart Router (v0.2.0): STT rasta bhi cached server
        // reachability se — server unreachable ho to Whisper rasta na lo.
        val route = if (SettingsStore.getSttProvider(this) == "vosk" &&
            vosk?.isVoskUsable() == true
        ) {
            // User ne offline Vosk chuna hai: online STT nahi chalega.
            VoiceRoute.Route.VOSK
        } else {
            VoiceRoute.chooseRoute(
                SmartRouter.effectiveOnline(isOnline),
                vosk?.isVoskUsable() == true,
                VoiceRoute.isGoogleAvailable(this),
                VoiceRoute.sttConfiguredCached
            )
        }
        Log.d("RaeesCoreTap", "startVoiceSession: route=$route modelExists=${vosk?.modelExists()}, usable=${vosk?.isVoskUsable()}, online=$isOnline smartOnline=${SmartRouter.effectiveOnline(isOnline)}")
        when (route) {
            VoiceRoute.Route.VOSK -> {
                Log.d("RaeesCoreTap", "startVoiceSession: Vosk rasta")
                startVoskListening()
            }
            VoiceRoute.Route.WHISPER_SERVER -> {
                Log.d("RaeesCoreTap", "startVoiceSession: Groq Whisper rasta")
                startWhisperListening()
            }
            VoiceRoute.Route.GOOGLE -> startGoogleListening()
            VoiceRoute.Route.OFFLINE_TEXT -> {
                showStatus(
                    if (!isOnline) VoiceRoute.offlineMessage() else VoiceRoute.noRouteMessage(),
                    ReactorView.ReactorState.IDLE
                )
                listening = false
                binding.waveform.setActive(false)
            }
        }
    }

    /** Groq Whisper se suno: record karo, server transcribe kare,
     * text mile to wahi voice rasta chale jo mic/type se chalta hai.
     * Interim: record karte waqt mic level waveform par dikhta hai
     * (onLevel), taake sunte waqt screen zinda lage. Asal lafz
     * Groq se aane par hi dikhte hain (record-then-send). */
    private fun startWhisperListening() {
        VoiceRoute.listenWhisperServer(this,
            onFinal = { text ->
                runOnUiThread {
                    listening = false
                    binding.waveform.setActive(false)
                    if (text.isNotBlank()) handleVoiceText(text)
                }
            },
            onError = { msg ->
                runOnUiThread {
                    listening = false
                    binding.waveform.setActive(false)
                    showStatus(msg, ReactorView.ReactorState.IDLE)
                }
            },
            onLevel = { level ->
                runOnUiThread { binding.waveform.setAmplitude(level) }
            })
    }

    private fun startGoogleListening() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoiceLanguages.getOnlineLanguage(this@MainActivity).sttLocale)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    binding.waveform.setAmplitude(level)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    listening = false
                    binding.waveform.setActive(false)
                    if (vosk?.isVoskUsable() == true) {
                        startVoskListening()
                    } else {
                        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                    }
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    binding.waveform.setActive(false)
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) handleVoiceText(text)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) binding.heardText.text = text
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            speechRecognizer?.startListening(intent)
        } catch (e: Throwable) {
            // createSpeechRecognizer bhi Error de sakta hai jab recognition
            // service ya us ki native lib na ho; Throwable pakro, warna
            // uncaught Error poora process maar deta hai.
            listening = false
            binding.waveform.setActive(false)
            showStatus(getString(R.string.err_mic), ReactorView.ReactorState.IDLE)
        }
    }

    private fun startVoskListening() {
        vosk?.startListening(false, object : VoskHelper.Listener {
            override fun onPartial(text: String, level: Float) {
                runOnUiThread {
                    binding.heardText.text = text
                    binding.waveform.setAmplitude(level)
                }
            }

            override fun onFinal(text: String) {
                runOnUiThread {
                    listening = false
                    binding.waveform.setActive(false)
                    if (text.isNotBlank()) handleVoiceText(text)
                }
            }

            override fun onError(message: String) {
                runOnUiThread {
                    listening = false
                    binding.waveform.setActive(false)
                    showStatus(message, ReactorView.ReactorState.IDLE)
                }
            }
        })
    }

    private fun stopVoiceSession() {
        cancelActiveStream()
        listening = false
        try { speechRecognizer?.stopListening() } catch (e: Exception) { }
        vosk?.stopListening()
        VoiceRoute.stopWhisper()
        tts?.stop()
        // Aik Awaaz lock (v0.2.0 follow-up): system TTS ka lock chhoro.
        // Release sirf tab clear karta hai jab yehi generation current
        // ho, is liye purani generation naye owner ka lock nahi chherti.
        VoiceManager.release(systemTtsGen)
        systemTtsGen = 0L
        PiperTtsEngine.stop()
        NeuralTtsEngine.stop()
        FridayVoicePack.stop()
        piperSpeaking = false
        neuralSpeaking = false
        fridaySpeaking = false
        binding.waveform.setActive(false)
        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
    }

    /**
     * Realtime Phase 1 (v0.2.0): streaming jawab ko jumla-dar-jumla
     * bolna. Tokens aate hi buffer me jama hote hain; jumla mukammal
     * (. ! ? ya ۔ ke baad space) hote hi wo chunk speakWithEmotion se
     * bolna shuru ho jata hai — poora jawab aane ka intezar khatam.
     * Chunks aik ke baad aik bolte hain, kabhi overlap nahi: agla chunk
     * tabhi shuru hota hai jab pichla bolna band ho jaye (piperSpeaking
     * / neuralSpeaking / tts.isSpeaking flags se check, 200ms poll).
     * speakWithEmotion, speakPiper aur NeuralTtsEngine ka interface
     * wese hi hai — queue sirf un ke public flags parhti hai, is liye
     * neural TTS wale kaam se koi takrao nahi.
     */
    private inner class StreamingSpeaker {
        private val pending = StringBuilder()
        private val queue: ArrayDeque<String> = ArrayDeque()
        private var chunkActive = false
        private var stopped = false
        private val pollHandler = Handler(Looper.getMainLooper())
        private val pollRunnable = Runnable { checkChunkDone() }

        /** Naya token aaya: buffer me joro, mukammal jumle nikalo. */
        fun onToken(token: String) {
            if (stopped) return
            pending.append(token)
            drainSentences()
            speakNext()
        }

        /** Stream khatam: bacha hua text bhi queue me dalo. */
        fun onStreamDone() {
            if (stopped) return
            val rest = pending.toString().trim()
            pending.clear()
            if (rest.isNotEmpty()) queue.addLast(rest)
            speakNext()
        }

        fun stop() {
            stopped = true
            pollHandler.removeCallbacks(pollRunnable)
            queue.clear()
            pending.clear()
            chunkActive = false
            PiperTtsEngine.stop()
            NeuralTtsEngine.stop()
            FridayVoicePack.stop()
            tts?.stop()
        }

        private fun drainSentences() {
            val text = pending.toString()
            var cut = -1
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if ((c == '.' || c == '!' || c == '?' || c == '۔') &&
                    (i + 1 >= text.length || text[i + 1].isWhitespace())
                ) {
                    cut = i + 1
                    break
                }
                i++
            }
            // Lamba jumla (200 chars se zyada) boundary ke baghair bhi
            // bol do, taake TTS kabhi poora jawab aane ka intezar na kare.
            if (cut < 0 && text.length > 200) cut = text.length
            if (cut > 0) {
                val sentence = text.substring(0, cut).trim()
                pending.delete(0, cut)
                if (sentence.isNotEmpty()) queue.addLast(sentence)
            }
        }

        private fun speakNext() {
            if (stopped || chunkActive) return
            val next = queue.removeFirstOrNull() ?: return
            chunkActive = true
            speakWithEmotion(next, EmotionEngine.detect(next))
            // Bolna shuru hone me thora waqt lagta hai (Piper prepare,
            // neural fetch); 500ms grace ke baad hi done check karo,
            // warna pehle poll par hi "band hai" dekh kar agla chunk
            // shuru ho jayega aur awazein overlap kar jayengi.
            pollHandler.postDelayed(pollRunnable, 500)
        }

        private fun checkChunkDone() {
            if (stopped) return
            val busy = piperSpeaking || neuralSpeaking || fridaySpeaking || (tts?.isSpeaking == true)
            if (busy) {
                pollHandler.postDelayed(pollRunnable, 200)
                return
            }
            chunkActive = false
            speakNext()
        }
    }

    /** Chalu stream band karo: call cancel, TTS queue roko. */
    private fun cancelActiveStream() {
        streamGeneration++
        try { activeStreamCall?.cancel() } catch (e: Exception) { }
        activeStreamCall = null
        streamingTts?.stop()
        streamingTts = null
    }

    /**
     * Realtime Phase 1 (v0.2.0): server se SSE stream me jawab lo.
     * Pehla token aate hi chat bubble me lafz-dar-lafz dikhao aur
     * jumla mukammal hote hi bolna shuru karo. "Soch raha hai"
     * indicator request bhejte hi on hai (handleVoiceTextInner),
     * pehle token par bubble banta hai. Stream na chale to purana
     * single-shot voiceText rasta fallback hai.
     */
    private fun startStreamedVoiceReply(text: String) {
        cancelActiveStream()
        val myGeneration = streamGeneration
        val speaker = StreamingSpeaker()
        streamingTts = speaker
        var bubbleView: TextView? = null
        val fullText = StringBuilder()
        var gotToken = false
        var fallbackTried = false
        val call = RaeesApi.streamChat(
            TokenStore.getServer(this), TokenStore.getToken(this), text,
            object : RaeesApi.StreamListener {
                override fun onStarted() {
                    // Server zinda hai, jawab ban raha hai — "soch raha
                    // hai" indicator wese hi rehta hai.
                }

                override fun onToken(tokenText: String) {
                    runOnUiThread {
                        if (myGeneration != streamGeneration) return@runOnUiThread
                        if (bubbleView == null) {
                            bubbleView = addStreamingChatMessage()
                            binding.statusText.text = getString(R.string.status_speaking)
                        }
                        fullText.append(tokenText)
                        gotToken = true
                        bubbleView?.text = fullText.toString()
                        binding.chatList.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
                        speaker.onToken(tokenText)
                    }
                }

                override fun onDone(reply: String, brain: String) {
                    runOnUiThread {
                        if (myGeneration != streamGeneration) return@runOnUiThread
                        activeStreamCall = null
                        val finalText = if (reply.isNotBlank()) reply else fullText.toString()
                        if (finalText.isNotBlank()) {
                            if (bubbleView == null) addChatMessage("RAEES", finalText)
                            else bubbleView?.text = finalText
                            MemoryRepository.saveChat(this@MainActivity, "RAEES", finalText, EmotionEngine.detect(finalText).tag)
                            SessionManager.recordTurn(this@MainActivity, text, finalText)
                        }
                        speaker.onStreamDone()
                        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                    }
                }

                override fun onError(e: Exception) {
                    runOnUiThread {
                        if (myGeneration != streamGeneration) return@runOnUiThread
                        activeStreamCall = null
                        if (!gotToken && !fallbackTried) {
                            // Stream shuru hi nahi hua: purana rasta try karo.
                            fallbackTried = true
                            streamLegacyVoiceReply(text)
                            return@runOnUiThread
                        }
                        // Aadha jawab aa chuka: jo hai wahi final karo.
                        speaker.onStreamDone()
                        if (fullText.isNotBlank()) {
                            MemoryRepository.saveChat(this@MainActivity, "RAEES", fullText.toString(), EmotionEngine.detect(fullText.toString()).tag)
                            SessionManager.recordTurn(this@MainActivity, text, fullText.toString())
                        } else if (bubbleView == null) {
                            // Smart Router (v0.2.0): stream se kuch bhi
                            // na aaya aur legacy bhi guzar chuka — ab
                            // offline brain se jawab do, err_server nahi.
                            runOfflineBrainReply(text, onlineFailed = true)
                        }
                        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                    }
                }
            }
        )
        activeStreamCall = call
    }

    /** Streaming se pehle wala single-shot rasta (fallback). */
    private fun streamLegacyVoiceReply(text: String) {
        RaeesApi.voiceText(TokenStore.getServer(this), TokenStore.getToken(this), text) { result ->
            runOnUiThread {
                result.onSuccess { reply ->
                    addChatMessage("RAEES", reply)
                    MemoryRepository.saveChat(this, "RAEES", reply, EmotionEngine.detect(reply).tag)
                    SessionManager.recordTurn(this, text, reply)
                    speakWithEmotion(reply, EmotionEngine.detect(reply))
                    maybeRelisten(reply)
                }.onFailure {
                    // Smart Router (v0.2.0): online single-shot bhi fail
                    // ho to raw/server error nahi — offline brain se
                    // jawab do, Urdu notice ke sath. Yehi aik fallback
                    // hai; err_server string yahan ab nahi dikhta.
                    runOfflineBrainReply(text, onlineFailed = true)
                }
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            }
        }
    }

    /**
     * Smart Router (v0.2.0): offline brain ka aik hi rasta.
     * AgentLoop (tool-use + ReAct, andar LLM na ho to LiteBrain)
     * token ke baghair bhi chalta hai. onlineFailed ho to jawab se
     * pehle Urdu notice jor do — user ko pata chale ke server nahi
     * mila, is liye offline dimagh bol raha hai. handleVoiceTextInner
     * (NotACommand) aur stream/legacy fallback dono yahi bulate hain,
     * taake offline jawab kabhi do jagah se na bane.
     */
    private fun runOfflineBrainReply(text: String, onlineFailed: Boolean = false) {
        val history = run {
            try {
                RaeesDatabase.get(this).chatDao().recent(6).map { it.who to it.text }
            } catch (e: Exception) {
                emptyList()
            }
        }
        // isOnline asal value ke sath jata hai, taake free key-less
        // tools (mosam Open-Meteo) online chalein.
        AgentLoop.run(this, text, history, narrator, isOnline) { result ->
            runOnUiThread {
                val suffix = when {
                    result.toolsUsed.isNotEmpty() -> " (tool: ${result.toolsUsed.joinToString(", ")})"
                    result.fromLlm -> " (offline brain)"
                    else -> " (lite mode)"
                }
                val spoken = if (onlineFailed) {
                    "${SmartRouter.offlineNotice()} ${result.text}"
                } else {
                    result.text
                }
                val label = spoken + suffix
                addChatMessage("RAEES", label)
                MemoryRepository.saveChat(this, "RAEES", spoken, EmotionEngine.detect(spoken).tag)
                SessionManager.recordTurn(this, text, spoken)
                speakWithEmotion(spoken, EmotionEngine.detect(spoken))
                maybeRelisten(spoken)
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            }
        }
    }

    /** Aik suni hui baat ka jawab: pehle security gate, phir offline command, brain, server. */
    private fun handleVoiceText(text: String) {
        // Touchless continuous: "bas" / "ruk jao" par silsila roko.
        val lowerText = text.lowercase().trim()
        if (SettingsStore.isContinuousConversation(this) &&
            (lowerText == "bas" || lowerText == "ruk jao" ||
                lowerText == "band karo" || lowerText == "stop")
        ) {
            continuousChain = 0
            relistenRunnable?.let { idleHandler.removeCallbacks(it) }
            val msg = "Theek hai, ruk gaya. Mic dabayein ya Raees bolein jab chahiye"
            addChatMessage("RAEES", msg)
            speak(msg)
            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            return
        }
        val who = if (SecurityManager.isStrangerMode(this)) "stranger" else "owner"
        // Step 6 (v0.1.9): HUD Voice card ke liye aakhri command save karo.
        HudModules.saveLastCommand(this, text)
        SecurityManager.log(this, who, "voice_command", text, true)
        if (SecurityManager.isLocked(this)) {
            val msg = "App lock hai, ${SecurityManager.lockoutRemainingMinutes(this)} minute baad ya PIN se kholein"
            addChatMessage("RAEES", msg)
            speak(msg)
            SecurityManager.log(this, who, "voice_command", text, false)
            return
        }
        if (SecurityManager.isSensitive(text)) {
            if (SecurityManager.isStrangerMode(this)) {
                val msg = "Ajnabi awaz hai, is liye call, SMS aur settings band hain. Sirf basic jawab milega."
                addChatMessage("RAEES", msg)
                speak(msg)
                SecurityManager.log(this, "stranger", "sensitive_refused", text, false)
                return
            }
            if (!SecurityManager.recentlyVerified(this)) {
                confirmSensitiveThen { ok ->
                    if (ok) handleVoiceTextInner(text)
                    else {
                        val locked = SecurityManager.recordFail(this)
                        IntruderEngine.onFailedAttempt(this, "sensitive_confirm")
                        SecurityManager.setStrangerMode(this, true)
                        val msg = if (locked) {
                            "3 ghalat koshish, app 15 minute ke liye lock ho gaya. PIN se kholein."
                        } else {
                            "Confirm nahi hua, is liye ye kaam nahi kar sakta."
                        }
                        addChatMessage("RAEES", msg)
                        speak(msg)
                        SecurityManager.log(this, "stranger", "sensitive_confirm_fail", text, false)
                    }
                }
                return
            }
        }
        handleVoiceTextInner(text)
    }

    private fun handleVoiceTextInner(text: String) {
        // Naya sawal: pichla stream ho to band karo, warna us ke token
        // aur awaz naye jawab me ghus jayenge.
        cancelActiveStream()
        addChatMessage("Aap", text)
        MemoryRepository.saveChat(this, "Aap", text, EmotionEngine.detect(text).tag)
        binding.heardText.text = getString(R.string.heard_you, text)
        binding.reactor.setState(ReactorView.ReactorState.THINKING)
        binding.statusText.text = getString(R.string.status_thinking)

        // v0.1.8 Step 4: IntentRouter — to-do seedha TodoStore, baqi
        // OfflineCommands ya brain. tryHandle sirf router ke andar ek
        // dafa chalta hai, yahan dobara nahi.
        SessionManager.ensureSession(this)
        val route = IntentRouter.route(this, text, narrator, isOnline)
        if (route is IntentRouter.Route.Todo) {
            TodoStore.add(this, route.taskText, route.dueMillis, "user") { _, scheduled ->
                runOnUiThread {
                    val confirm = if (route.dueMillis > 0L && scheduled) {
                        "Theek hai, ${TodoStore.formatDue(route.dueMillis)} yaad dila dunga: ${route.taskText}"
                    } else if (route.dueMillis > 0L) {
                        "Theek hai, to-do list mein likh liya: ${route.taskText}. Reminder ki ijazat band hai, is liye waqt par notification nahi aayega."
                    } else {
                        "Theek hai, to-do list mein likh liya: ${route.taskText}"
                    }
                    addChatMessage("RAEES", confirm)
                    MemoryRepository.saveChat(this, "RAEES", confirm, EmotionEngine.detect(confirm).tag)
                    SessionManager.recordTurn(this, text, confirm)
                    speakWithEmotion(confirm, EmotionEngine.detect(confirm))
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        // v0.1.8 Step 5: briefing aur mood music, fast path se pehle.
        if (route is IntentRouter.Route.Briefing) {
            BriefingBuilder.build(this, isOnline) { briefing ->
                runOnUiThread {
                    addChatMessage("RAEES", briefing.text, EmotionEngine.detect(briefing.text))
                    MemoryRepository.saveChat(this, "RAEES", briefing.text, EmotionEngine.detect(briefing.text).tag)
                    SessionManager.recordTurn(this, text, briefing.text)
                    speakWithEmotion(briefing.text, EmotionEngine.detect(briefing.text))
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        // v0.1.9 Step 5: din shuru/khatam — briefing + apps kholein,
        // ya backup check + kal ka schedule batayein, bol kar.
        if (route is IntentRouter.Route.DayStart) {
            DayRoutines.startDay(this, isOnline) { dayText ->
                runOnUiThread {
                    addChatMessage("RAEES", dayText, EmotionEngine.detect(dayText))
                    MemoryRepository.saveChat(this, "RAEES", dayText, EmotionEngine.detect(dayText).tag)
                    SessionManager.recordTurn(this, text, dayText)
                    speakWithEmotion(dayText, EmotionEngine.detect(dayText))
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        if (route is IntentRouter.Route.DayEnd) {
            DayRoutines.endDay(this) { dayText ->
                runOnUiThread {
                    addChatMessage("RAEES", dayText, EmotionEngine.detect(dayText))
                    MemoryRepository.saveChat(this, "RAEES", dayText, EmotionEngine.detect(dayText).tag)
                    SessionManager.recordTurn(this, text, dayText)
                    speakWithEmotion(dayText, EmotionEngine.detect(dayText))
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        if (route is IntentRouter.Route.Mood) {
            val emotion = route.emotion
            if (emotion == null) {
                // Mood ka naam nahi bataya: picker dikhao, user khud chune.
                // Step 7 (voice-first): sawal bol kar bhi poochho, taake
                // user awaz se jawab de sake ("khush") — picker sirf tap
                // ka rasta na rahe.
                showMoodPickerDialog()
                speak("Kaisa mood hai? Khush, udaas, excited, serious ya gussa?")
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            } else {
                playMood(emotion)
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            }
            return
        }
        // v0.1.8 Step 6: pending drafts dikhao. Approve par hi
        // RemoteInput se bheja jayega, is ke baghair kuch nahi jata.
        if (route is IntentRouter.Route.Drafts) {
            DraftStore.pending(this) { drafts ->
                runOnUiThread {
                    if (drafts.isEmpty()) {
                        val msg = "Koi pending draft nahi hai."
                        addChatMessage("RAEES", msg)
                        speakWithEmotion(msg, EmotionEngine.detect(msg))
                    } else {
                        showPendingDraftsDialog(drafts)
                    }
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        // v0.1.8 Step 7 (voice-first): aik draft ho to awaz se bhej do.
        // Aik se zyada hon to user ko list kholne ko kaho, taake ghalat
        // draft na jaye. Bhejna hamesha Approve ke barabar hai — user ne
        // khud "bhej do" kaha hai, is liye yehi confirmation hai.
        if (route is IntentRouter.Route.DraftSend) {
            DraftStore.pending(this) { drafts ->
                runOnUiThread {
                    when {
                        drafts.isEmpty() -> {
                            val msg = "Koi pending draft nahi hai."
                            addChatMessage("RAEES", msg)
                            speakWithEmotion(msg, EmotionEngine.detect(msg))
                        }
                        drafts.size == 1 -> {
                            val draft = drafts.first()
                            DraftStore.approveAndSend(this, draft.id) { ok, note ->
                                runOnUiThread {
                                    val msg = if (ok) "Draft bhej diya: ${draft.sender}"
                                    else "Draft nahi bheja ja saka: $note"
                                    addChatMessage("RAEES", msg)
                                    speakWithEmotion(msg, EmotionEngine.detect(msg))
                                }
                            }
                        }
                        else -> {
                            val msg = "${drafts.size} pending drafts hain. Pehle \"drafts dikhao\" se chuno ke kaun sa bhejna hai."
                            addChatMessage("RAEES", msg)
                            speakWithEmotion(msg, EmotionEngine.detect(msg))
                        }
                    }
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
            return
        }
        // v0.1.8 Step 7: "Main ne kya seekha" — rules, learning log,
        // routines aik jagah dikhao.
        if (route is IntentRouter.Route.Learning) {
            showLearningDialog()
            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            return
        }
        // v0.1.8 Step 7: to-do list dikhao, tap kar ke done karo.
        if (route is IntentRouter.Route.TodoList) {
            showTodoListDialog()
            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            return
        }
        val outcome = if (route is IntentRouter.Route.FastCommand) route.outcome
            else OfflineCommands.Outcome.NotACommand
        // Step 7 (v0.1.9): ab asal kaam ho raha hai — "Kar raha hun".
        VoiceRoute.publish(HudState.EXECUTING)
        when (outcome) {
            is OfflineCommands.Outcome.Done -> {
                VoiceRoute.logExecuted(outcome.spoken)
                addChatMessage("RAEES", outcome.spoken)
                MemoryRepository.saveChat(this, "RAEES", outcome.spoken, EmotionEngine.detect(outcome.spoken).tag)
                SessionManager.recordTurn(this, text, outcome.spoken)
                speakWithEmotion(outcome.spoken, EmotionEngine.detect(outcome.spoken))
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                maybeRelisten(outcome.spoken)
            }
            is OfflineCommands.Outcome.NeedsSmsConfirm -> {
                showSmsConfirmDialog(outcome.number, outcome.text)
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            }
            is OfflineCommands.Outcome.NotACommand -> {
                // Smart Router (v0.2.0): yahan tak sirf Brain baat
                // aati hai — local kaam IntentRouter pehle pakar chuka
                // hai, is liye ye faisla kabhi local kaam ko online
                // nahi bhejta. decideBrainPath pehle cached health
                // dekhta hai, zaroorat ho to 3s probe karta hai, phir
                // aik hi rasta chunta hai: ONLINE (server reachable +
                // token) ya OFFLINE_BRAIN. Dono aik sath nahi, koi
                // rasta khaali nahi. Online fail ho to stream/legacy
                // se runOfflineBrainReply fallback hai (neeche dekho).
                SmartRouter.decideBrainPath(this, isOnline) { decision ->
                    runOnUiThread {
                        Log.d(
                            "RaeesSmartRouter",
                            "brain path=${decision.path} reason=${decision.reason} reachable=${decision.serverReachable}"
                        )
                        if (decision.path == SmartRouter.BrainPath.ONLINE) {
                            startStreamedVoiceReply(text)
                        } else {
                            runOfflineBrainReply(text, onlineFailed = false)
                        }
                    }
                }
                return
            }
        }
    }

    /**
     * Touchless continuous conversation: jawab bolne ke baad khud
     * dobara suno, bina mic dabaye. Bolne ka waqt text ki lambai
     * se andaza lagta hai (taake mic Raees ki apni awaz na sune).
     * Chain 20 par ruk jati hai; "bas" bolne par bhi rukti hai.
     */
    private fun maybeRelisten(spokenText: String) {
        if (!SettingsStore.isContinuousConversation(this)) return
        if (isFinishing || listening) return
        if (continuousChain >= 20) {
            continuousChain = 0
            return
        }
        continuousChain++
        val speakMs = (spokenText.length * 85L).coerceIn(1500L, 30000L)
        relistenRunnable?.let { idleHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (!isFinishing && !listening &&
                SettingsStore.isContinuousConversation(this)
            ) {
                Log.d("RaeesTouchless", "continuous relisten chain=$continuousChain")
                requestMicAndListen()
            }
        }
        relistenRunnable = runnable
        idleHandler.postDelayed(runnable, speakMs + 1200L)
    }

    private fun showSmsConfirmDialog(number: String, text: String) {
        DialogHelper.builder(this)
            .setTitle(getString(R.string.sms_confirm))
            .setMessage("$number\n\n$text")
            .setPositiveButton("Bhejein") { _, _ ->
                val ok = OfflineCommands.sendSmsConfirmed(this, number, text, narrator)
                val msg = if (ok) getString(R.string.cmd_sms_sent) else "SMS nahi bheja ja saka"
                addChatMessage("RAEES", msg)
                speak(msg)
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    /** Step 5 (v0.1.8): mood ka gaana chalao, reactor par mood ka rang. */
    private fun playMood(emotion: EmotionEngine.Emotion) {
        binding.reactor.setEmotion(emotion)
        val msg = "Mood: ${MoodMusic.label(emotion)} — us hisaab se gaana chala raha hun."
        addChatMessage("RAEES", msg, emotion)
        MemoryRepository.saveChat(this, "RAEES", msg, emotion.tag)
        SessionManager.recordTurn(this, "mood music", msg)
        MoodMusic.playForMood(this, emotion, narrator, isOnline)
    }

    /** Step 5: mood picker dialog — user khud mood chune. */
    private fun showMoodPickerDialog() {
        val moods = MoodMusic.moods()
        val labels = moods.map { MoodMusic.label(it) }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle("Kaisa mood hai?")
            .setItems(labels) { _, which -> playMood(moods[which]) }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    /** v0.1.8 Step 6: pending drafts ki list dikhao, aik chuno. */
    private fun showPendingDraftsDialog(drafts: List<DraftEntity>) {
        val labels = drafts.map {
            "${it.sender}: ${it.incomingText.take(60)}"
        }.toTypedArray()
        val dialog = DialogHelper.builder(this)
            .setTitle("Pending drafts (${drafts.size})")
            .setItems(labels) { _, which ->
                val draft = drafts.getOrNull(which) ?: return@setItems
                showDraftDetailDialog(draft)
            }
            .setNegativeButton("Peeche", null)
            .create()
        dialog.show()
        DialogHelper.darkWindow(dialog)
    }

    /**
     * v0.1.8 Step 6: aik draft ka detail — aane wala message aur
     * Raees ka reply draft. "Bhejo" par hi RemoteInput se jayega;
     * "Reject" par draft reject hoga; "Baad mein" par kuch nahi hoga.
     */
    private fun showDraftDetailDialog(draft: DraftEntity) {
        val replyText = draft.text.ifBlank { "(draft abhi ban raha hai, thori der baad dekho)" }
        val body = "${draft.sender} ne kaha:\n${draft.incomingText}\n\nRaees ka draft:\n$replyText"
        val dialog = DialogHelper.builder(this)
            .setTitle("Draft — ${draft.sender}")
            .setMessage(body)
            .setPositiveButton("Bhejo") { _, _ ->
                DraftStore.approveAndSend(this, draft.id) { ok, note ->
                    runOnUiThread {
                        val msg = if (ok) "Draft bhej diya: ${draft.sender}"
                        else "Draft nahi bheja ja saka: $note"
                        addChatMessage("RAEES", msg)
                        speakWithEmotion(msg, EmotionEngine.detect(msg))
                    }
                }
            }
            .setNegativeButton("Reject") { _, _ ->
                DraftStore.reject(this, draft.id) { }
                addChatMessage("RAEES", "Draft reject kar diya: ${draft.sender}")
            }
            .setNeutralButton("Baad mein", null)
            .create()
        dialog.show()
        DialogHelper.darkWindow(dialog)
    }

    /**
     * v0.1.8 Step 7: "Main ne kya seekha" dialog — active + pending
     * rules (text, kind, source), aakhri learning events (kind, waqt,
     * context, user ka action), aur seekhi hui routines (type/key,
     * hour, kitni dafa). DB background thread par parha jata hai.
     */
    private fun showLearningDialog() {
        Thread {
            val dateFmt = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale("en", "PK"))
            val sb = StringBuilder()
            try {
                val active = Rulebook.listActiveRules(this)
                val pending = Rulebook.listPendingRules(this)
                sb.append("Rules (${active.size} active")
                if (pending.isNotEmpty()) sb.append(", ${pending.size} pending")
                sb.append("):\n")
                if (active.isEmpty() && pending.isEmpty()) {
                    sb.append("Abhi koi rule nahi seekha.\n")
                }
                for (rule in active) {
                    sb.append("- ${rule.text} [${rule.kind}, ${rule.source}]\n")
                }
                for (rule in pending) {
                    sb.append("- PENDING: ${rule.text} [${rule.kind}, ${rule.source}]\n")
                }
                val events = LearningLog.recent(this, 10)
                sb.append("\nSeekha hua (${events.size} events):\n")
                if (events.isEmpty()) {
                    sb.append("Abhi koi learning event nahi hai.\n")
                }
                for (event in events) {
                    sb.append("- ${event.kind} ${dateFmt.format(java.util.Date(event.time))}: ${event.context} -> ${event.userAction}\n")
                }
                val habits = HabitEngine.learnedHabits(this)
                sb.append("\nRoutines (${habits.size}):\n")
                if (habits.isEmpty()) {
                    sb.append("Abhi koi routine nahi seekhi (7 din mein 3 dafa repeat ho to banti hai).\n")
                }
                for (habit in habits) {
                    sb.append("- ${habit.type}: ${habit.key}, ${habit.hour} baje, ${habit.count} dafa\n")
                }
            } catch (e: Exception) {
                sb.append("Parhne mein error: ${e.message}")
            }
            val body = sb.toString()
            runOnUiThread {
                val dialog = DialogHelper.builder(this)
                    .setTitle("Main ne kya seekha")
                    .setMessage(body)
                    .setPositiveButton("Theek hai", null)
                    .create()
                dialog.show()
                DialogHelper.darkWindow(dialog)
            }
        }.start()
    }

    /**
     * v0.1.8 Step 7: to-do list dialog — khule to-dos (text + waqt),
     * tap karo to done ho jaye. Done wale dobara nahi dikhte.
     */
    private fun showTodoListDialog() {
        TodoStore.open(this) { todos ->
            runOnUiThread {
                if (todos.isEmpty()) {
                    val msg = "Koi khula to-do nahi hai."
                    addChatMessage("RAEES", msg)
                    speakWithEmotion(msg, EmotionEngine.detect(msg))
                    return@runOnUiThread
                }
                val labels = todos.map { todo ->
                    val due = if (todo.dueTime > 0L) " (${TodoStore.formatDue(todo.dueTime)})" else ""
                    "${todo.text}$due"
                }.toTypedArray()
                val dialog = DialogHelper.builder(this)
                    .setTitle("To-do list (${todos.size}) — tap karo to done ho")
                    .setItems(labels) { _, which ->
                        val todo = todos.getOrNull(which) ?: return@setItems
                        TodoStore.markDone(this, todo.id) { ok ->
                            runOnUiThread {
                                val msg = if (ok) "Done: ${todo.text}"
                                else "Done nahi ho saka: ${todo.text}"
                                addChatMessage("RAEES", msg)
                                speakWithEmotion(msg, EmotionEngine.detect(msg))
                            }
                        }
                    }
                    .setNegativeButton("Band karein", null)
                    .create()
                dialog.show()
                DialogHelper.darkWindow(dialog)
            }
        }
    }

    /** Step 5: type box se command bhejo, awaz wala rasta hi chale. */
    private fun sendTypedText() {
        val text = binding.inputText.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        binding.inputText.setText("")
        handleVoiceText(text)
    }

    /** Step 5: idle timer dobara shuru karo (greeting aik dafa hi). */
    private fun resetIdleTimer() {
        // Step 6 fix round 1: force ki hui greeting pending ho to us ko
        // rehne do, cancel mat karo. Ye onCreate/onResume se bhi chalta
        // hai, is liye force ke foran baad bhi timer use nahi hatayega.
        if (idleGreetingForced) return
        idleHandler.removeCallbacks(idleGreetingRunnable)
        if (!idleGreetingShown) {
            idleHandler.postDelayed(idleGreetingRunnable, 10 * 60 * 1000L)
        }
    }

    /** Step 5: waqt ke hisaab se halki idle greeting. */
    private fun idleGreetingText(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val salutation = when (hour) {
            in 5..11 -> "Subah bakhair"
            in 12..16 -> "Dopahar bakhair"
            in 17..20 -> "Shaam bakhair"
            else -> "Raat ho gayi hai"
        }
        return "$salutation! Khaali baithe hain? Kuch kaam ho to batayein, main yahin hun."
    }

    /** Step 6 (v0.1.9): boot intro animation dikhao (aik waqt mein aik hi). */
    private fun showBootAnimation() {
        if (bootView != null) return
        val parent = binding.root.parent as? ViewGroup ?: return
        val boot = BootAnimationView(this)
        bootView = boot
        parent.addView(
            boot,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        boot.play {
            runOnUiThread {
                boot.animate().alpha(0f).setDuration(300).withEndAction {
                    parent.removeView(boot)
                    bootView = null
                }.start()
            }
        }
    }

    /** Step 6 (v0.1.9): idle greeting fori dikhao (test hook ke liye). */
    private fun forceIdleGreeting() {
        idleGreetingShown = false
        idleGreetingForced = true
        idleHandler.removeCallbacks(idleGreetingRunnable)
        idleHandler.postDelayed(idleGreetingRunnable, 500)
        Log.d("RaeesIdle", "greeting forced")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Sensitive kaam se pehle confirmation, user ke choose kiye hue
     * tareeqe se: fingerprint (BiometricPrompt), PIN, ya voiceprint.
     * Fingerprint na ho to seedha PIN. Dono na hon to pehli dafa kaam
     * ho jata hai aur app PIN set karne ko kehti hai.
     */
    private fun confirmSensitiveThen(onResult: (Boolean) -> Unit) {
        when (SecurityManager.getConfirmMethod(this)) {
            SecurityManager.CONFIRM_VOICE -> {
                if (VoiceprintEngine.isEnrolled(this)) {
                    verifyVoiceThen(onResult)
                } else if (BiometricAuth.canUseBiometrics(this)) {
                    confirmBiometricThen(onResult)
                } else {
                    confirmPinThen(onResult)
                }
            }
            SecurityManager.CONFIRM_PIN -> confirmPinThen(onResult)
            else -> {
                if (BiometricAuth.canUseBiometrics(this)) {
                    confirmBiometricThen(onResult)
                } else {
                    confirmPinThen(onResult)
                }
            }
        }
    }

    private fun confirmBiometricThen(onResult: (Boolean) -> Unit) {
        BiometricAuth.authenticate(
            this,
            "Raees sensitive kaam",
            onSuccess = {
                SecurityManager.markVerified(this)
                onResult(true)
            },
            onFallbackPin = { confirmPinThen(onResult) },
            onFailed = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                IntruderEngine.onFailedAttempt(this, "fingerprint")
                onResult(false)
            }
        )
    }

    /** PIN se confirmation, aik koshish. Ghalat ho to fail count barhta hai. */
    private fun confirmPinThen(onResult: (Boolean) -> Unit) {
        if (!SecurityManager.hasPin(this)) {
            Toast.makeText(this, "PIN set nahi hai, pehle settings se PIN set karein", Toast.LENGTH_LONG).show()
            onResult(true)
            return
        }
        val pinInput = EditText(this).apply {
            hint = "PIN likhein"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        DialogHelper.builder(this)
            .setTitle("PIN se confirm karein")
            .setView(pinInput)
            .setPositiveButton("Confirm karein") { _, _ ->
                if (SecurityManager.checkPin(this, pinInput.text.toString())) {
                    SecurityManager.markVerified(this)
                    onResult(true)
                } else {
                    Toast.makeText(this, "Ghalat PIN", Toast.LENGTH_SHORT).show()
                    onResult(false)
                }
            }
            .setNegativeButton("Radd karein") { _, _ -> onResult(false) }
            .show()
    }

    /** Sensitive confirm ka tareeqa choose karein: Fingerprint / PIN / Voiceprint. */
    private fun showConfirmMethodDialog() {
        val methods = mutableListOf<Pair<String, String>>()
        if (BiometricAuth.canUseBiometrics(this)) {
            methods.add(SecurityManager.CONFIRM_BIOMETRIC to "Fingerprint")
        }
        methods.add(SecurityManager.CONFIRM_PIN to "PIN")
        if (VoiceprintEngine.isEnrolled(this)) {
            methods.add(SecurityManager.CONFIRM_VOICE to "Voiceprint")
        }
        val names = methods.map { it.second }.toTypedArray()
        val current = methods.indexOfFirst { it.first == SecurityManager.getConfirmMethod(this) }.coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle("Sensitive confirm ka tareeqa")
            .setMessage(BiometricAuth.biometricStatusText(this))
            .setSingleChoiceItems(names, current) { dialog, which ->
                SecurityManager.setConfirmMethod(this, methods[which].first)
                Toast.makeText(this, "${methods[which].second} choose ho gaya", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .show()
    }

    /** Sensitive kaam se pehle awaz verify: "Raees" bolein, match ho to kaam ho. */
    private fun verifyVoiceThen(onResult: (Boolean) -> Unit) {
        val statusView = TextView(this).apply {
            text = "Awaz verify kar raha hun, Raees bolein"
            textSize = 16f
            setPadding(48, 24, 48, 24)
        }
        val dialog = DialogHelper.builder(this)
            .setTitle("Awaz verify karein")
            .setView(statusView)
            .setNegativeButton("Radd karein") { _, _ -> onResult(false) }
            .show()
        DialogHelper.darkWindow(dialog)
        VoiceprintEngine.verify(this) { result ->
            runOnUiThread {
                when (result) {
                    is VoiceprintEngine.VerifyResult.Match -> {
                        SecurityManager.markVerified(this)
                        dialog.dismiss()
                        onResult(true)
                    }
                    is VoiceprintEngine.VerifyResult.NoModel -> {
                        statusView.text = "Speaker model nahi hai, settings se download karein"
                        dialog.setButton(AlertDialog.BUTTON_POSITIVE, "Theek hai") { _, _ -> onResult(false) }
                    }
                    is VoiceprintEngine.VerifyResult.NoMatch -> {
                        dialog.dismiss()
                        IntruderEngine.onFailedAttempt(this, "voiceprint")
                        onResult(false)
                    }
                    else -> {
                        dialog.dismiss()
                        onResult(false)
                    }
                }
            }
        }
    }

    /** Voiceprint enrollment: 3 dafa "Raees" bolein. */
    private fun showEnrollDialog() {
        if (!VoiceprintEngine.spkModelExists(this)) {
            DialogHelper.builder(this)
                .setTitle("Speaker model chahiye")
                .setMessage("Voiceprint ke liye pehle 13 MB ka speaker model download hoga. WiFi par karein.")
                .setPositiveButton("Download karein") { _, _ ->
                    showStatus("Speaker model download ho raha hai", ReactorView.ReactorState.THINKING)
                    VoiceprintEngine.downloadSpkModel(
                        this,
                        onProgress = { pct ->
                            runOnUiThread { binding.statusText.text = "Speaker model download $pct%" }
                        },
                        onDone = { ok ->
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    if (ok) "Speaker model tayyar hai, dobara enroll karein"
                                    else "Download nahi ho saka",
                                    Toast.LENGTH_LONG
                                ).show()
                                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                            }
                        }
                    )
                }
                .setNegativeButton("Baad me", null)
                .show()
            return
        }
        val statusView = TextView(this).apply {
            text = "3 dafa Raees bolein, har dafa 3 second"
            textSize = 16f
            setPadding(48, 24, 48, 24)
        }
        DialogHelper.builder(this)
            .setTitle("Awaz enroll karein")
            .setView(statusView)
            .setNegativeButton("Radd karein", null)
            .show()
        VoiceprintEngine.enroll(
            this,
            onStatus = { s -> runOnUiThread { statusView.text = s } },
            onDone = { ok, msg ->
                runOnUiThread {
                    statusView.text = msg
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    if (ok) SecurityManager.log(this, "owner", "voiceprint_enroll", msg, true)
                }
            }
        )
    }

    /** PIN set ya change karein: 4-6 digit. */
    private fun showPinSetDialog() {
        val pinInput = EditText(this).apply {
            hint = "PIN likhein (4-6 digit)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        DialogHelper.builder(this)
            .setTitle(if (SecurityManager.hasPin(this)) "PIN change karein" else "App PIN set karein")
            .setView(pinInput)
            .setPositiveButton("Save karein") { _, _ ->
                val pin = pinInput.text.toString()
                if (SecurityManager.setPin(this, pin)) {
                    Toast.makeText(this, "PIN save ho gaya", Toast.LENGTH_SHORT).show()
                    SecurityManager.log(this, "owner", "pin_set", "PIN set/change hua", true)
                } else {
                    Toast.makeText(this, "PIN 4-6 digit ka hona chahiye", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    /** App lock kholne ke liye PIN dialog, band nahi ho sakta. */
    private fun showPinUnlockDialog() {
        if (SecurityManager.isLocked(this)) {
            val msg = "App lock hai, ${SecurityManager.lockoutRemainingMinutes(this)} minute baad PIN se kholein"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }
        val pinInput = EditText(this).apply {
            hint = "PIN likhein"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        DialogHelper.builder(this)
            .setTitle("App lock hai, PIN likhein")
            .setView(pinInput)
            .setCancelable(false)
            .setPositiveButton("Kholein") { _, _ ->
                val pin = pinInput.text.toString()
                if (SecurityManager.checkPin(this, pin)) {
                    SecurityManager.resetFails(this)
                    SecurityManager.setStrangerMode(this, false)
                    SecurityManager.markVerified(this)
                    SecurityManager.markActive(this)
                    Toast.makeText(this, "App khul gaya", Toast.LENGTH_SHORT).show()
                } else {
                    val locked = SecurityManager.recordFail(this)
                    IntruderEngine.onFailedAttempt(this, "app_pin")
                    Toast.makeText(
                        this,
                        if (locked) "3 ghalat koshish, app 15 minute lock ho gaya"
                        else "Ghalat PIN, dobara koshish karein",
                        Toast.LENGTH_LONG
                    ).show()
                    showPinUnlockDialog()
                }
            }
            .show()
    }

    private fun confirmMethodName(): String {
        return when (SecurityManager.getConfirmMethod(this)) {
            SecurityManager.CONFIRM_PIN -> "PIN"
            SecurityManager.CONFIRM_VOICE -> "Voiceprint"
            else -> if (BiometricAuth.canUseBiometrics(this)) "Fingerprint" else "Fingerprint (na ho to PIN)"
        }
    }

    /** Audit log: kis ne kya kaha aur kya kiya. */
    private fun showAuditLogDialog() {
        Thread {
            val logs = SecurityManager.recentLogs(this, 20)
            runOnUiThread {
                if (logs.isEmpty()) {
                    Toast.makeText(this, "Audit log khali hai", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val text = logs.joinToString("\n\n") { entry ->
                    val date = java.text.SimpleDateFormat("dd MMM hh:mm a", java.util.Locale("en", "PK"))
                        .format(java.util.Date(entry.timestamp))
                    val verdict = if (entry.allowed) "allow" else "refuse"
                    "$date [${entry.who}] ${entry.action}: ${entry.detail} ($verdict)"
                }
                DialogHelper.builder(this)
                    .setTitle("Audit log")
                    .setMessage(text)
                    .setPositiveButton("Theek hai", null)
                    .show()
            }
        }.start()
    }

    /** Intruder detection settings: apna WhatsApp number, on/off, screenshot permission, gallery. */
    private fun showIntruderSettingsDialog() {
        val numberInput = EditText(this).apply {
            hint = getString(R.string.intruder_whatsapp_hint)
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            setText(IntruderEngine.getWhatsAppNumber(this@MainActivity))
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
            addView(numberInput)
        }
        fun actionButton(text: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                this.text = text
                // Plain Button theme ka halka background + halka text leta hai,
                // kaale dialog par parha nahi jata (run #9). Is liye dark
                // panel + halka text seedha set karo.
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_panel))
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
                setOnClickListener { onClick() }
                layout.addView(this)
            }
        }
        actionButton(
            if (IntruderEngine.isEnabled(this)) "Intruder detection: ON (tap karke off karein)"
            else "Intruder detection: OFF (tap karke on karein)"
        ) {
            val next = !IntruderEngine.isEnabled(this)
            IntruderEngine.setEnabled(this, next)
            Toast.makeText(this, if (next) "Intruder detection on hai" else "Intruder detection off hai", Toast.LENGTH_SHORT).show()
        }
        actionButton("Screenshot permission dein (ek dafa)") {
            ScreenshotHelper.requestPermission(this, screenshotPermissionLauncher)
        }
        actionButton("Intruder gallery dekhein") {
            showIntruderGalleryDialog()
        }
        DialogHelper.builder(this)
            .setTitle(getString(R.string.intruder_title))
            .setView(layout)
            .setPositiveButton("Save karein") { _, _ ->
                val number = numberInput.text.toString()
                if (number.isBlank()) {
                    Toast.makeText(this, "Number khali hai, WhatsApp bhejna band rahega", Toast.LENGTH_LONG).show()
                } else if (!IntruderEngine.saveWhatsAppNumber(this, number)) {
                    Toast.makeText(this, "Number save nahi hua, country code ke sath digits likhein", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "WhatsApp number save ho gaya", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Band karein", null)
            .show()
    }

    /** Intruder gallery: har koshish ki date, trigger, photo/screenshot aur repeat flag. */
    private fun showIntruderGalleryDialog() {
        Thread {
            val records = IntruderEngine.recentRecords(this, 10)
            runOnUiThread {
                if (records.isEmpty()) {
                    Toast.makeText(this, "Abhi tak koi intruder try nahi hui", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val text = records.joinToString("\n\n") { r ->
                    val date = java.text.SimpleDateFormat("dd MMM yyyy hh:mm a", java.util.Locale("en", "PK"))
                        .format(java.util.Date(r.timestamp))
                    val repeat = if (r.isRepeat) " (dobara, wahi banda lagta hai)" else ""
                    val photo = if (r.photoPath != null) "photo: hai" else "photo: nahi"
                    val shot = if (r.screenshotPath != null) "screenshot: hai" else "screenshot: nahi"
                    val sent = if (r.sentToWhatsApp) "WhatsApp: bheja gaya" else "WhatsApp: nahi bheja"
                    "$date [${r.trigger}]$repeat, $photo, $shot, $sent"
                }
                DialogHelper.builder(this)
                    .setTitle(getString(R.string.intruder_gallery))
                    .setMessage(text)
                    .setPositiveButton("Aakhri wali WhatsApp par bhejein") { _, _ ->
                        val latest = records.firstOrNull()
                        if (latest != null && !IntruderEngine.sendToWhatsApp(this, latest)) {
                            Toast.makeText(this, "WhatsApp par nahi bheja ja saka, number settings me check karein", Toast.LENGTH_LONG).show()
                        }
                    }
                    .setNeutralButton("Sab seen kar dein") { _, _ ->
                        IntruderEngine.acknowledgeAll(this)
                        Toast.makeText(this, "Sab seen ho gaya", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Band karein", null)
                    .show()
            }
        }.start()
    }

    /** App khulte hi unseen intruder koshish yaad dilayein. */
    private fun checkPendingIntruderReminder() {
        Thread {
            try {
                val count = IntruderEngine.unacknowledgedCount(this)
                if (count > 0) {
                    runOnUiThread {
                        DialogHelper.builder(this)
                            .setTitle("Raees security alert")
                            .setMessage("Kisi ne aapke mobile ka access lene ki koshish ki thi ($count dafa). Intruder gallery me photo aur screenshot dekhein.")
                            .setPositiveButton("Gallery dekhein") { _, _ -> showIntruderGalleryDialog() }
                            .setNegativeButton("Band karein", null)
                            .show()
                    }
                }
            } catch (e: Exception) {
                Log.e("RaeesStartup", "Intruder check failed", e)
            }
        }.start()
    }

    // Smart Router (v0.2.0): showVoiceLanguageDialog hata diya gaya hai —
    // online language ab speech lang se auto hai (VoiceLanguages).

    // Smart Router (v0.2.0): showOfflineModelDialog hata diya gaya hai —
    // offline model ab speech lang se auto hai (VoiceLanguages).

    private fun showSettingsDialog() {
        val tokenInput = EditText(this).apply {
            hint = getString(R.string.token_hint)
            setText(TokenStore.getToken(this@MainActivity))
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        val serverInput = EditText(this).apply {
            hint = getString(R.string.server_title)
            setText(TokenStore.getServer(this@MainActivity))
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text_dim))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
            addView(tokenInput)
            addView(serverInput)
        }
        fun actionButton(text: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                this.text = text
                // Plain Button theme ka halka background + halka text leta hai,
                // kaale dialog par parha nahi jata (run #9). Is liye dark
                // panel + halka text seedha set karo.
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_panel))
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
                setOnClickListener { onClick() }
                layout.addView(this)
            }
        }
        actionButton(getString(R.string.btn_language)) {
            val langs = arrayOf("Urdu", "English")
            val current = if (LanguageHelper.getLocaleTag(this) == "en") 1 else 0
            DialogHelper.builder(this)
                .setTitle(getString(R.string.btn_language))
                .setSingleChoiceItems(langs, current) { dialog, which ->
                    LanguageHelper.setLocale(this, if (which == 1) "en" else "ur")
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.btn_theme)) {
            val themes = arrayOf("System", "Dark", "Light")
            val current = ThemeHelper.getMode(this)
            DialogHelper.builder(this)
                .setTitle(getString(R.string.btn_theme))
                .setSingleChoiceItems(themes, current) { dialog, which ->
                    ThemeHelper.setMode(this, which)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.btn_backup)) {
            backupCreateLauncher.launch("raees-backup.json")
        }
        actionButton(getString(R.string.btn_restore)) {
            backupOpenLauncher.launch(arrayOf("application/json"))
        }
        actionButton(if (SettingsStore.isCarMode(this)) "Car mode: On (band karein)" else "Car mode: Off (on karein)") {
            SettingsStore.setCarMode(this, !SettingsStore.isCarMode(this))
            Toast.makeText(this, if (SettingsStore.isCarMode(this)) "Car mode on hai, bara text aur sirf voice" else "Car mode band hai", Toast.LENGTH_SHORT).show()
            recreate()
        }
        // Smart Router (v0.2.0, settings backend): Lite mode ka manual
        // switch frontend se hata diya gaya hai — brain mode ab auto hai
        // (Qwen model maujood ho to full, warna lite). SettingsStore
        // lite setting ab UI se nahi badalti, sirf purani compat ke liye
        // rakhi hai. Car mode, Call Agent waghera rozana ke controls
        // wese hi rehte hain.
        // Step 9 (v0.1.9): Call Agent live switch. ON ho to allowlist
        // wali call par Raees khud jawab deta hai (pehli line mein
        // batata hai ke AI assistant bol raha hai); OFF ho to kuch
        // nahi hota. Default OFF hai.
        actionButton(if (SettingsStore.isCallAgentLive(this)) "Call Agent: On (band karein)" else "Call Agent: Off (on karein)") {
            SettingsStore.setCallAgentLive(this, !SettingsStore.isCallAgentLive(this))
            Toast.makeText(this, if (SettingsStore.isCallAgentLive(this)) "Call Agent on hai, allowlist wali call par Raees jawab dega" else "Call Agent band hai", Toast.LENGTH_SHORT).show()
            recreate()
        }
        actionButton(getString(R.string.packs_title)) {
            startActivity(Intent(this, PacksActivity::class.java))
        }
        // v0.1.7: Piper offline awaz (Fasih male / Aegis female / system).
        // Friday (Qwen3-TTS clone, English) chauthi choice hai: ye Piper
        // voice nahi, is liye is par prepare()/Toast wala rasta nahi chalta.
        actionButton(getString(R.string.piper_voice_title)) {
            val voices = arrayOf(
                getString(R.string.piper_voice_fasih),
                getString(R.string.piper_voice_aegis),
                getString(R.string.piper_voice_system),
                getString(R.string.piper_voice_friday)
            )
            val current = when (PiperTtsEngine.getVoiceChoice(this)) {
                PiperTtsEngine.VOICE_AEGIS -> 1
                PiperTtsEngine.VOICE_SYSTEM -> 2
                PiperTtsEngine.VOICE_FRIDAY -> 3
                else -> 0
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.piper_voice_title))
                .setSingleChoiceItems(voices, current) { dialog, which ->
                    val pick = when (which) {
                        1 -> PiperTtsEngine.VOICE_AEGIS
                        2 -> PiperTtsEngine.VOICE_SYSTEM
                        3 -> PiperTtsEngine.VOICE_FRIDAY
                        else -> PiperTtsEngine.VOICE_FASIH
                    }
                    PiperTtsEngine.setVoiceChoice(this, pick)
                    dialog.dismiss()
                    if (pick != PiperTtsEngine.VOICE_SYSTEM && pick != PiperTtsEngine.VOICE_FRIDAY) {
                        Toast.makeText(this, R.string.piper_preparing, Toast.LENGTH_SHORT).show()
                        PiperTtsEngine.prepare(this, pick) { ok ->
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    if (ok) getString(R.string.piper_ready) else "Awaz tayyar nahi ho saki, system voice chalegi",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
                .show()
        }
        // Touchless (v1.0.0): wake word "Raees" hands-free.
        actionButton(
            if (TokenStore.isAlwaysListen(this)) "Wake word Raees: ON (tap karke off karein)"
            else "Wake word Raees: OFF (tap karke on karein)"
        ) {
            val next = !TokenStore.isAlwaysListen(this)
            // Switch ka listener khud onAlwaysListenChanged chalata hai.
            binding.switchAlwaysListen.isChecked = next
        }
        // Touchless continuous conversation: jawab ke baad khud suno.
        actionButton(
            if (SettingsStore.isContinuousConversation(this)) {
                "Continuous baat-cheet: ON (tap karke off karein)"
            } else {
                "Continuous baat-cheet: OFF (tap karke on karein)"
            }
        ) {
            val next = !SettingsStore.isContinuousConversation(this)
            SettingsStore.setContinuousConversation(this, next)
            if (!next) {
                continuousChain = 0
                relistenRunnable?.let { idleHandler.removeCallbacks(it) }
            }
            Toast.makeText(
                this,
                if (next) "Continuous on hai, jawab ke baad khud sununga. Rukne ke liye bas bolein"
                else "Continuous band hai",
                Toast.LENGTH_SHORT
            ).show()
            recreate()
        }
        // Sunne wala provider picker (STT): keys server par hain.
        actionButton(getString(R.string.stt_provider_title)) {
            val providers = arrayOf(
                "Auto (Speechmatics, Deepgram, Groq)",
                "Speechmatics (Urdu/Hindi)",
                "Deepgram Nova-3 (Urdu)",
                "Groq Whisper",
                "Vosk (offline, simple commands)"
            )
            val keys = listOf("auto", "speechmatics", "deepgram", "groq", "vosk")
            val current = keys.indexOf(SettingsStore.getSttProvider(this))
                .coerceAtLeast(0)
            DialogHelper.builder(this)
                .setTitle(getString(R.string.stt_provider_title))
                .setSingleChoiceItems(providers, current) { dialog, which ->
                    SettingsStore.setSttProvider(this, keys[which])
                    dialog.dismiss()
                    Toast.makeText(
                        this,
                        "Sunne wala provider: " + providers[which],
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .show()
        }
        actionButton(getString(R.string.btn_launcher_settings)) {
            startActivity(Intent(this, LauncherActivity::class.java))
        }
        actionButton(getString(R.string.btn_battery_opt)) {
            val pm = getSystemService(PowerManager::class.java)
            if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
                startActivity(intent)
            } else {
                Toast.makeText(this, "Battery optimization pehle se band hai", Toast.LENGTH_SHORT).show()
            }
        }
        actionButton(getString(R.string.btn_notify_access)) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        actionButton(getString(R.string.btn_dnd_access)) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
        actionButton(getString(R.string.btn_llm_download)) {
            downloadLlmModel()
        }
        // Smart Router (v0.2.0, settings backend): OfflineBrain Lite
        // mode ka dusra manual switch bhi hata diya gaya hai (pehle
        // settings mein do alag Lite switches the — SettingsStore wala
        // aur OfflineBrain wala — jo aik dusre se milte hi nahi the).
        // Brain mode ab SmartRouter.useFullBrain() se auto hai.
        actionButton(getString(R.string.automation_title)) {
            showAutomationDialog()
        }
        actionButton(
            if (TokenStore.isRemoteCommands(this)) "Remote commands: ON (tap karke off karein)"
            else "Remote commands: OFF (tap karke on karein)"
        ) {
            val next = !TokenStore.isRemoteCommands(this)
            TokenStore.setRemoteCommands(this, next)
            if (next) {
                RemoteCommandPoller.schedule(this)
                RemoteCommandPoller.pollNow(this)
            } else {
                RemoteCommandPoller.cancel(this)
            }
            Toast.makeText(
                this,
                if (next) "Remote commands on hain" else "Remote commands off hain",
                Toast.LENGTH_SHORT
            ).show()
        }
        // Smart Router (v0.2.0, settings backend): Voice language aur
        // Offline model ke manual select bhi frontend se hata diye gaye
        // hain — dono ab onboarding ki speech language se auto hain
        // (VoiceLanguages.getOnlineLanguage/getOfflineModel). Ye button
        // sirf maloomat dikhata hai, koi switch nahi hai.
        actionButton("Smart Router: ${SmartRouter.brainMode(this)}") {
            Toast.makeText(this, SmartRouter.describeAutoDecisions(this), Toast.LENGTH_LONG).show()
        }
        actionButton(
            if (VoiceprintEngine.isEnrolled(this)) "Awaz enrolled hai (dobara enroll karein)"
            else "Awaz enroll karein"
        ) {
            showEnrollDialog()
        }
        actionButton(if (SecurityManager.hasPin(this)) "PIN change karein" else "App PIN set karein") {
            showPinSetDialog()
        }
        actionButton("Sensitive confirm: ${confirmMethodName()}") {
            showConfirmMethodDialog()
        }
        actionButton("Audit log dekhein") {
            showAuditLogDialog()
        }
        actionButton("Intruder detection settings") {
            showIntruderSettingsDialog()
        }
        actionButton(
            if (ScreenLockHelper.isAdmin(this)) "Screen lock: device admin ON hai"
            else "Screen lock ke liye device admin on karein"
        ) {
            if (!ScreenLockHelper.isAdmin(this)) {
                startActivity(ScreenLockHelper.enableAdminIntent(this))
            } else {
                Toast.makeText(this, "Device admin pehle se on hai", Toast.LENGTH_SHORT).show()
            }
        }
        // v0.2.0 Friday fix (emulator run #218): 22 buttons + 2 fields
        // aik LinearLayout mein the, ScrollView nahi tha, dialog ki
        // khidki se neeche wale button (Awaz, Audit log, Screen
        // lock...) na dikhte the na tap hote the, aur scroll karne
        // par bhi kuch nahi hota tha. ScrollView mein lapeto taake
        // sab button scroll karke mil jayein (asal user ke liye bhi).
        val scroll = ScrollView(this).apply {
            addView(layout)
        }
        DialogHelper.builder(this)
            .setTitle(getString(R.string.btn_settings))
            .setView(scroll)
            .setPositiveButton("Save karein") { _, _ ->
                TokenStore.saveToken(this, tokenInput.text.toString())
                TokenStore.saveServer(this, serverInput.text.toString().trim())
                Toast.makeText(this, R.string.token_saved, Toast.LENGTH_SHORT).show()
                checkServerHealth()
            }
            .setNegativeButton("Band karein", null)
            .show()
    }

    private fun showAutomationDialog() {
        // Safety rule yahan dikhta hai: outward kaam kabhi khudkaar nahi hote.
        val cats = listOf(
            SafetyPolicy.CAT_ROUTINES to getString(R.string.auto_routines),
            SafetyPolicy.CAT_REMINDERS to getString(R.string.auto_reminders),
            SafetyPolicy.CAT_ORGANIZE to getString(R.string.auto_organize),
            SafetyPolicy.CAT_LEARN to getString(R.string.auto_learn),
            SafetyPolicy.CAT_BACKUP to getString(R.string.auto_backup),
            SafetyPolicy.CAT_PROACTIVE to getString(R.string.auto_proactive)
        )
        val names = cats.map { it.second }.toTypedArray()
        val checked = cats.map { SafetyPolicy.isCategoryOn(this, it.first) }.toBooleanArray()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.automation_title))
            .setMessage(getString(R.string.automation_note))
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                SafetyPolicy.setCategory(this, cats[which].first, isChecked)
                if (cats[which].first == SafetyPolicy.CAT_PROACTIVE) {
                    if (isChecked) ProactiveScheduler.scheduleAll(this)
                    else ProactiveScheduler.cancelAll(this)
                }
                if (cats[which].first == SafetyPolicy.CAT_ROUTINES) {
                    if (isChecked) RoutineScheduler.scheduleAll(this)
                    else RoutineScheduler.cancelAll(this)
                }
            }
            .setPositiveButton("Theek hai", null)
            .show()
    }

    private fun downloadLlmModel() {
        if (OfflineBrain.modelExists(this)) {
            Toast.makeText(this, R.string.llm_ready, Toast.LENGTH_SHORT).show()
            return
        }
        if (!OfflineBrain.hasEnoughSpace(this)) {
            Toast.makeText(this, "Phone me 1.4 GB khali jagah nahi hai", Toast.LENGTH_LONG).show()
            return
        }
        // Purana build: model APK me tha to asset se copy karo (naye
        // build me asset nahi hota, neeche download rasta chalta hai).
        if (BundledPacks.assetExists(this, BundledPacks.BRAIN_ASSET)) {
            showStatus(getString(R.string.brain_bundled_copy), ReactorView.ReactorState.THINKING)
            OfflineBrain.ensureBundledModel(
                this,
                onProgress = { pct ->
                    runOnUiThread {
                        binding.statusText.text = "${getString(R.string.brain_bundled_copy)} $pct%"
                    }
                },
                onDone = { ok ->
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            if (ok) getString(R.string.brain_bundled_done) else getString(R.string.brain_bundled_fail),
                            Toast.LENGTH_LONG
                        ).show()
                        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                    }
                }
            )
            return
        }
        // v0.2.0 on-demand: PacksManager se resumable download (WiFi par,
        // pause/resume). Model external packs dir me aata hai, OfflineBrain
        // resolveModelFile use wahin se model uthata hai.
        showStatus(getString(R.string.llm_downloading), ReactorView.ReactorState.THINKING)
        val pack = PacksManager.PACKS.firstOrNull { it.id == "qwen-1.5b" }
        if (pack == null || !PacksManager.download(this, pack, wifiOnly = true)) {
            Toast.makeText(
                this,
                "Model download shuru nahi ho saka, WiFi, jagah aur RAM check karein",
                Toast.LENGTH_LONG
            ).show()
            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            return
        }
        val pollHandler = Handler(Looper.getMainLooper())
        val poll = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                val st = PacksManager.downloadState("qwen-1.5b")
                when (st.status) {
                    PacksManager.DlStatus.DOWNLOADING, PacksManager.DlStatus.PAUSED -> {
                        runOnUiThread {
                            binding.statusText.text = "${getString(R.string.llm_downloading)} ${st.percent}%"
                        }
                        pollHandler.postDelayed(this, 500)
                    }
                    PacksManager.DlStatus.DONE -> {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, getString(R.string.llm_ready), Toast.LENGTH_LONG).show()
                            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                        }
                    }
                    PacksManager.DlStatus.FAILED -> {
                        val err = st.error ?: "WiFi check karein"
                        runOnUiThread {
                            Toast.makeText(
                                this@MainActivity,
                                "Model download nahi ho saka: $err",
                                Toast.LENGTH_LONG
                            ).show()
                            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                        }
                    }
                    else -> { /* IDLE: download shuru nahi hua, poll band */ }
                }
            }
        }
        pollHandler.post(poll)
    }

    private fun downloadModel() {
        if (vosk?.modelExists() == true) {
            Toast.makeText(this, R.string.model_ready, Toast.LENGTH_SHORT).show()
            return
        }
        showStatus(getString(R.string.model_downloading), ReactorView.ReactorState.THINKING)
        vosk?.downloadModel(
            onProgress = { pct ->
                runOnUiThread {
                    binding.statusText.text = "${getString(R.string.model_downloading)} $pct%"
                }
            },
            onDone = { ok ->
                runOnUiThread {
                    if (ok) {
                        TokenStore.setModelState(this, "ready")
                        Toast.makeText(this, R.string.model_ready, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Model download nahi ho saka, WiFi check karein", Toast.LENGTH_LONG).show()
                    }
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
        )
    }

    private fun onAlwaysListenChanged(checked: Boolean) {
        TokenStore.setAlwaysListen(this, checked)
        if (!checked) {
            stopService(Intent(this, VoiceService::class.java))
            return
        }
        if (vosk?.isVoskUsable() != true) {
            binding.switchAlwaysListen.isChecked = false
            TokenStore.setAlwaysListen(this, false)
            Toast.makeText(this, R.string.no_model, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
        val intent = Intent(this, VoiceService::class.java)
        ContextCompat.startForegroundService(this, intent)
        Toast.makeText(this, R.string.voice_service_name, Toast.LENGTH_SHORT).show()
    }

    private fun checkServerHealth() {
        // Health check kabhi onCreate ko nahi maar sakta: 3 Dec ko khali
        // server se yahin se crash hua tha. Fail ho to offline dikhao.
        try {
            RaeesApi.health(TokenStore.getServer(this)) { ok ->
                runOnUiThread {
                    // Smart Router: health ka natija hi reachability
                    // cache hai — isOnline ab server ka sach hai, sirf
                    // network validated ka andaza nahi.
                    SmartRouter.noteProbeResult(ok)
                    isOnline = ok
                    binding.serverText.text =
                        if (ok) getString(R.string.status_online) else getString(R.string.status_offline)
                    binding.serverText.setTextColor(
                        ContextCompat.getColor(
                            this,
                            if (ok) R.color.jarvis_green else R.color.jarvis_amber
                        )
                    )
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
                SmartRouter.noteProbeResult(false)
                isOnline = false
                binding.serverText.text = getString(R.string.status_offline)
            }
        }
    }

    private fun addChatMessage(who: String, text: String) {
        addChatMessage(who, text, null)
    }

    /**
     * Step 5 (v0.1.8): chat history stylish panes mein — har message
     * aik pane hota hai (panel background, "who" label, message text).
     * RAEES ke jawab par emotion ka rang label mein aata hai (mood
     * music ya briefing se). Pane 60 se zyada na hon, purane hat jayein.
     */
    /**
     * Royal theme (v0.2.0): chat/HUD screen ka chrome gold + black.
     * Sirf Royal mein chalta hai; baaki themes mein XML wale rang
     * (cyan) wese hi rehte hain. Buttons, clock, heard text, input
     * aur waveform ka frame gold hota hai. Chat bubbles
     * HybridChatStyle se aate hain (wo bhi Royal-aware hai).
     * Brand title Branding.applyTo se serif gold banta hai.
     */
    private fun applyRoyalChatStyling() {
        if (!RoyalTheme.isStyled(this)) return
        val palette = RoyalTheme.palette(this)
        binding.hudRoot.setBackgroundColor(palette.bg)
        binding.hudClock.setTextColor(palette.accent)
        binding.heardText.setTextColor(palette.accent2)
        binding.waveform.background = RoyalTheme.glassPanel(this, palette.accent)
        binding.inputText.setTextColor(palette.text)
        binding.inputText.setHintTextColor(palette.textDim)
        listOf(
            binding.btnSend, binding.btnMood, binding.btnListen, binding.btnStop,
            binding.btnDownloadModel,
            binding.btnSettings
        ).forEach { button ->
            button.background = RoyalTheme.goldButton(this)
            button.setTextColor(palette.accent2)
        }
    }

    private fun addChatMessage(who: String, text: String, emotion: EmotionEngine.Emotion?) {
        createChatPane(who, text, emotion)
    }

    /** Streaming jawab ke liye khali RAEES bubble; token aate hi bharta hai. */
    private fun addStreamingChatMessage(): TextView {
        return createChatPane("RAEES", "…", null)
    }

    /**
     * Chat pane banao aur us ka message TextView wapas do, taake
     * streaming jawab usi bubble me lafz-dar-lafz update ho sake.
     * addChatMessage ka purana behaviour wese hi hai.
     */
    private fun createChatPane(who: String, text: String, emotion: EmotionEngine.Emotion?): TextView {
        val pane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Step 2 (v0.1.9): Hybrid chat bubbles, mockup 12 jese.
            background = HybridChatStyle.bubbleFor(this@MainActivity, who)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, dp(8))
            layoutParams = params
        }
        // Step 2 (v0.1.9): "Aap" cyan, Raees gold, emotion ho to us ka rang.
        val whoColor = HybridChatStyle.whoColor(this@MainActivity, who, emotion)
        val whoTv = TextView(this).apply {
            this.text = who
            setTextColor(whoColor)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        }
        val msgTv = TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.jarvis_text))
            textSize = 15f
            setPadding(0, dp(4), 0, 0)
        }
        pane.addView(whoTv)
        pane.addView(msgTv)
        binding.chatList.addView(pane)
        while (binding.chatList.childCount > 60) {
            binding.chatList.removeViewAt(0)
        }
        // chatList par post karo, taake naya message layout hone ke baad
        // scroll ho. Seedha chatScroll par post kabhi layout se pehle
        // chal jata tha aur neeche nahi jata tha.
        binding.chatList.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
        return msgTv
    }

    private fun showStatus(text: String, state: ReactorView.ReactorState) {
        binding.statusText.text = text
        binding.reactor.setState(state)
        // Stage 2: bus bhi sync rahe, background se bhi state aa sake.
        HudStateBus.publish(HudState.fromReactorState(state))
    }

    /** TaskNarrator: har task bol kar aur screen par batata hai. */
    override fun onNarrate(stage: TaskNarrator.Stage, message: String) {
        runOnUiThread {
            binding.statusText.text = message
            when (stage) {
                TaskNarrator.Stage.STARTED, TaskNarrator.Stage.PROGRESS -> {
                    binding.reactor.setState(ReactorView.ReactorState.THINKING)
                }
                TaskNarrator.Stage.FINISHED, TaskNarrator.Stage.FAILED -> {
                    binding.reactor.setState(ReactorView.ReactorState.IDLE)
                }
            }
            speak(message)
        }
    }

    override fun onDestroy() {
        cancelActiveStream()
        idleHandler.removeCallbacks(idleGreetingRunnable)
        HudStateBus.removeListener(hudStateListener)
        try { unregisterReceiver(wakeReceiver) } catch (e: Exception) { }
        try { unregisterReceiver(remoteSpeakReceiver) } catch (e: Exception) { }
        // v0.1.8 Step 6: OTP listener band karo.
        SmsOtpHelper.stopListening(this)
        networkMonitor?.stop()
        speechRecognizer?.destroy()
        vosk?.stopListening()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
