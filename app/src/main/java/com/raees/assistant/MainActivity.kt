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
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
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
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Raees Assistant ki pehli screen: Jarvis HUD, voice, chat aur dashboard.
 *
 * Android 10 se 15 tak kaam karta hai:
 * - Edge-to-edge: Android 15 par insets handle hote hain, purane par bhi safe.
 * - Predictive back: WebView khula ho to pehle wo band hota hai.
 * - Notification permission: Android 13+ par runtime me mangi jati hai.
 * - Storage permission: Android 13+ par READ_MEDIA_AUDIO, us se pehle
 *   READ_EXTERNAL_STORAGE. Music MediaStore se chalta hai (scoped storage).
 */
class MainActivity : AppCompatActivity(), TaskNarrator.NarrationListener {

    private lateinit var binding: ActivityMainBinding
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var piperSpeaking = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var vosk: VoskHelper? = null
    private var networkMonitor: NetworkMonitor? = null
    private var isOnline = false
    private var listening = false
    private var webTriedFallback = false
    private var webTokenInjected = false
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
                    Log.d("RaeesVoiceRoute", "groq configured=${VoiceRoute.groqConfiguredCached}")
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
        safeRun("webview") { setupWebView() }
        setupButtons()
        // Step 6 (v0.1.9): HUD modules — 6 cards (Voice, Memory, Web,
        // Images, Email, Phone).
        safeRun("hudmodules") { HudModules.refresh(this, binding.hudModules) }
        setupBackHandling()
        checkServerHealth()

        safeRun("monitor") {
            networkMonitor = NetworkMonitor(this) { online ->
                runOnUiThread {
                    isOnline = online
                    binding.serverText.text =
                        if (online) getString(R.string.status_online) else getString(R.string.status_offline)
                    binding.serverText.setTextColor(
                        ContextCompat.getColor(
                            this,
                            if (online) R.color.jarvis_green else R.color.jarvis_amber
                        )
                    )
                }
            }
            networkMonitor?.start()

            registerReceiver(wakeReceiver, IntentFilter(VoiceService.ACTION_WAKE_WORD), RECEIVER_NOT_EXPORTED)
        }

        // Khudkaar kaam schedule: routines, proactive, habits, reminders, raat summary, auto backup.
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

        // Organize notification tap ki ho to dialog on-demand dikhao.
        if (intent?.getBooleanExtra("show_organize", false) == true) {
            safeRun("organize-dialog") { showOrganizeSuggestion() }
        }

        // Remote commands: laptop/dashboard se phone par song chalana.
        safeRun("remote-commands") {
            RemoteCommandPoller.schedule(this)
            RemoteCommandPoller.pollNow(this)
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

    /** Abhi version check karo, naya version ho to prompt dikhao. */
    private fun checkUpdateNow() {
        val server = TokenStore.getServer(this)
        val token = TokenStore.getToken(this)
        if (server.isBlank() || token.isBlank()) return
        Thread {
            val info = UpdateChecker.checkForUpdate(server, token) ?: return@Thread
            UpdateChecker.markChecked(this)
            if (!UpdateChecker.isUpdateAvailable(this, info)) return@Thread
            runOnUiThread {
                DialogHelper.builder(this)
                    .setTitle(getString(R.string.update_available) + " " + info.versionName)
                    .setMessage(
                        if (info.changelog.isNotBlank()) info.changelog
                        else "A new version of Raees is available. Your data stays safe, no uninstall needed."
                    )
                    .setPositiveButton(getString(R.string.update_download)) { _, _ ->
                        UpdateChecker.downloadApk(this, info)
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
     *  pehle, English ho to system TTS. Piper na chale to system fallback. */
    fun speakWithEmotion(text: String, emotion: EmotionEngine.Emotion) {
        binding.reactor.setEmotion(emotion)
        val choice = PiperTtsEngine.getVoiceChoice(this)
        if (choice != PiperTtsEngine.VOICE_SYSTEM &&
            (Transliteration.hasUrduScript(text) || Transliteration.isRomanUrdu(this, text))
        ) {
            val voice = if (choice == PiperTtsEngine.VOICE_AEGIS) {
                PiperTtsEngine.VOICE_AEGIS
            } else {
                PiperTtsEngine.VOICE_FASIH
            }
            val urduText = if (Transliteration.hasUrduScript(text)) {
                text
            } else {
                Transliteration.romanToUrdu(this, text)
            }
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
            return
        }
        speakSystem(text, emotion)
    }

    /** Purana system TTS rasta (fallback + English). */
    private fun speakSystem(text: String, emotion: EmotionEngine.Emotion) {
        if (!ttsReady) {
            Toast.makeText(this, R.string.err_tts, Toast.LENGTH_SHORT).show()
            return
        }
        tts?.setPitch(emotion.pitch)
        tts?.setSpeechRate(emotion.rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "raees-${System.currentTimeMillis()}")
    }

    private fun setupWebView() {
        binding.webDashboard.settings.javaScriptEnabled = true
        binding.webDashboard.settings.domStorageEnabled = true
        binding.webDashboard.settings.mixedContentMode =
            android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        binding.webDashboard.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                injectTokenIntoWeb()
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (!webTriedFallback && request?.isForMainFrame == true) {
                    webTriedFallback = true
                    binding.webDashboard.loadUrl(TokenStore.getServer(this@MainActivity))
                }
            }
        }
    }

    private fun injectTokenIntoWeb() {
        val token = TokenStore.getToken(this)
        if (token.isBlank() || webTokenInjected) return
        val safe = token.replace("\\", "\\\\").replace("'", "\\'")
        binding.webDashboard.evaluateJavascript(
            "localStorage.setItem('raeesToken', '$safe');"
        ) { webTokenInjected = true }
    }

    private fun setupButtons() {
        binding.btnListen.setOnClickListener {
            HapticHelper.tap(binding.btnListen)
            requestMicAndListen()
        }
        binding.btnStop.setOnClickListener { stopVoiceSession() }
        binding.btnDashboard.setOnClickListener { toggleDashboard() }
        binding.btnCloseWeb.setOnClickListener { hideDashboard() }
        binding.btnLauncher.setOnClickListener {
            startActivity(Intent(this, LauncherActivity::class.java))
        }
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

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webWrap.visibility == View.VISIBLE) {
                    hideDashboard()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun toggleDashboard() {
        if (binding.webWrap.visibility == View.VISIBLE) {
            hideDashboard()
        } else {
            binding.webWrap.visibility = View.VISIBLE
            binding.hudRoot.visibility = View.GONE
            webTriedFallback = false
            binding.webDashboard.loadUrl(TokenStore.getServer(this))
        }
    }

    private fun hideDashboard() {
        binding.webWrap.visibility = View.GONE
        binding.hudRoot.visibility = View.VISIBLE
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
        // Offline pehle: Vosk model ho to usi se suno, slow data par Google
        // STT ghalat sunta hai. Google sirf fallback hai, jab model na ho.
        // Fix round 6: isVoskUsable() — x86_64 emulator par Vosk native
        // load SIGILL se process maarta hai, is liye wahan Vosk rasta
        // bilkul na lo; online ho to Google STT, offline ho to message.
        // Asal phone (arm64) par rasta wese hi Vosk hai.
        // Groq key ho to poori baat Whisper se (server /api/transcribe).
        val route = VoiceRoute.chooseRoute(
            isOnline,
            vosk?.isVoskUsable() == true,
            VoiceRoute.isGoogleAvailable(this),
            VoiceRoute.groqConfiguredCached
        )
        Log.d("RaeesCoreTap", "startVoiceSession: route=$route modelExists=${vosk?.modelExists()}, usable=${vosk?.isVoskUsable()}, online=$isOnline")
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
     * text mile to wahi voice rasta chale jo mic/type se chalta hai. */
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
        listening = false
        try { speechRecognizer?.stopListening() } catch (e: Exception) { }
        vosk?.stopListening()
        tts?.stop()
        PiperTtsEngine.stop()
        piperSpeaking = false
        binding.waveform.setActive(false)
        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
    }

    /** Aik suni hui baat ka jawab: pehle security gate, phir offline command, brain, server. */
    private fun handleVoiceText(text: String) {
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
            }
            is OfflineCommands.Outcome.NeedsSmsConfirm -> {
                showSmsConfirmDialog(outcome.number, outcome.text)
                showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
            }
            is OfflineCommands.Outcome.NotACommand -> {
                // Fix round 2: token sirf server ko gate karta hai.
                // Offline rasta (AgentLoop + LiteBrain + tools +
                // guardrails + memory + rulebook) token ke baghair
                // chalta hai, is liye online ho aur token na ho to bhi
                // offline brain jawab de. Server (online LLM) sirf
                // tab jab token maujood ho.
                if (isOnline && TokenStore.hasToken(this)) {
                    RaeesApi.voiceText(TokenStore.getServer(this), TokenStore.getToken(this), text) { result ->
                        runOnUiThread {
                            result.onSuccess { reply ->
                                addChatMessage("RAEES", reply)
                                MemoryRepository.saveChat(this, "RAEES", reply, EmotionEngine.detect(reply).tag)
                                SessionManager.recordTurn(this, text, reply)
                                speakWithEmotion(reply, EmotionEngine.detect(reply))
                            }.onFailure {
                                val msg = getString(R.string.err_server)
                                addChatMessage("RAEES", msg)
                                speak(msg)
                            }
                            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                        }
                    }
                    return
                }
                // Stage 2: pehle AgentLoop (tool-use + ReAct), us ke
                // andar LLM na ho to LiteBrain. Offline smart brain.
                // isOnline asal value ke sath jata hai, taake free
                // key-less tools (mosam Open-Meteo) online chalein.
                val history = run {
                    try {
                        RaeesDatabase.get(this).chatDao().recent(6).map { it.who to it.text }
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                AgentLoop.run(this, text, history, narrator, isOnline) { result ->
                    runOnUiThread {
                        val suffix = when {
                            result.toolsUsed.isNotEmpty() -> " (tool: ${result.toolsUsed.joinToString(", ")})"
                            result.fromLlm -> " (offline brain)"
                            else -> " (lite mode)"
                        }
                        val label = result.text + suffix
                        addChatMessage("RAEES", label)
                        MemoryRepository.saveChat(this, "RAEES", result.text, EmotionEngine.detect(result.text).tag)
                        SessionManager.recordTurn(this, text, result.text)
                        speakWithEmotion(result.text, EmotionEngine.detect(result.text))
                        showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                    }
                }
                return
            }
        }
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

    /** Online voice language: Google STT + Gemini ki language. */
    private fun showVoiceLanguageDialog() {
        val langs = VoiceLanguages.ONLINE_LANGUAGES
        val names = langs.map { it.displayName }.toTypedArray()
        val current = langs.indexOf(VoiceLanguages.getOnlineLanguage(this)).coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle("Voice language (online)")
            .setSingleChoiceItems(names, current) { dialog, which ->
                VoiceLanguages.setOnlineLanguage(this, langs[which].tag)
                Toast.makeText(this, "${langs[which].displayName} choose ho gayi", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                recreate()
            }
            .show()
    }

    /** Offline Vosk model language: ek waqt me ek model. */
    private fun showOfflineModelDialog() {
        val models = VoiceLanguages.OFFLINE_MODELS
        val names = models.map { "${it.displayName} (${it.sizeMb} MB)" }.toTypedArray()
        val current = models.indexOf(VoiceLanguages.getOfflineModel(this)).coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle("Offline model language")
            .setMessage("Urdu, Punjabi aur Saraiki ka apna Vosk model nahi milta, is liye un ke liye Farsi model fallback hai. Saraiki ke liye Urdu fallback hai.")
            .setSingleChoiceItems(names, current) { dialog, which ->
                val chosen = models[which]
                dialog.dismiss()
                if (chosen.code == VoiceLanguages.getOfflineModel(this).code) {
                    downloadModel()
                    return@setSingleChoiceItems
                }
                showStatus("Offline model ${chosen.displayName} download ho raha hai", ReactorView.ReactorState.THINKING)
                vosk?.switchOfflineLanguage(
                    chosen.code,
                    onProgress = { pct ->
                        runOnUiThread { binding.statusText.text = "Offline model download $pct%" }
                    },
                    onDone = { ok ->
                        runOnUiThread {
                            Toast.makeText(
                                this,
                                if (ok) "${chosen.displayName} model tayyar hai"
                                else "Download nahi ho saka",
                                Toast.LENGTH_LONG
                            ).show()
                            showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                        }
                    }
                )
            }
            .show()
    }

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
        actionButton(if (SettingsStore.isLiteMode(this)) "Lite mode: On (band karein)" else "Lite mode: Off (on karein)") {
            SettingsStore.setLiteMode(this, !SettingsStore.isLiteMode(this))
            Toast.makeText(this, if (SettingsStore.isLiteMode(this)) "Lite mode on hai, heavy kaam band" else "Lite mode band hai", Toast.LENGTH_SHORT).show()
            recreate()
        }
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
        actionButton(getString(R.string.piper_voice_title)) {
            val voices = arrayOf(
                getString(R.string.piper_voice_fasih),
                getString(R.string.piper_voice_aegis),
                getString(R.string.piper_voice_system)
            )
            val current = when (PiperTtsEngine.getVoiceChoice(this)) {
                PiperTtsEngine.VOICE_AEGIS -> 1
                PiperTtsEngine.VOICE_SYSTEM -> 2
                else -> 0
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.piper_voice_title))
                .setSingleChoiceItems(voices, current) { dialog, which ->
                    val pick = when (which) {
                        1 -> PiperTtsEngine.VOICE_AEGIS
                        2 -> PiperTtsEngine.VOICE_SYSTEM
                        else -> PiperTtsEngine.VOICE_FASIH
                    }
                    PiperTtsEngine.setVoiceChoice(this, pick)
                    dialog.dismiss()
                    if (pick != PiperTtsEngine.VOICE_SYSTEM) {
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
        val liteButton = actionButton(
            if (OfflineBrain.isLiteMode(this)) "Lite mode: ON (tap karke off karein)"
            else getString(R.string.llm_lite)
        ) {
            val next = !OfflineBrain.isLiteMode(this)
            OfflineBrain.setLiteMode(this, next)
            Toast.makeText(this, if (next) "Lite mode on hai" else "Lite mode off hai", Toast.LENGTH_SHORT).show()
        }
        liteButton.text = if (OfflineBrain.isLiteMode(this)) "Lite mode: ON" else getString(R.string.llm_lite)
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
        actionButton("Voice language: ${VoiceLanguages.getOnlineLanguage(this).displayName}") {
            showVoiceLanguageDialog()
        }
        actionButton("Offline model: ${VoiceLanguages.getOfflineModel(this).displayName}") {
            showOfflineModelDialog()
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
        DialogHelper.builder(this)
            .setTitle(getString(R.string.btn_settings))
            .setView(layout)
            .setPositiveButton("Save karein") { _, _ ->
                TokenStore.saveToken(this, tokenInput.text.toString())
                TokenStore.saveServer(this, serverInput.text.toString().trim())
                webTokenInjected = false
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
        // v0.1.7: full build me model APK me hai, copy karo, download nahi.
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
        showStatus(getString(R.string.llm_downloading), ReactorView.ReactorState.THINKING)
        OfflineBrain.downloadModel(
            this,
            onProgress = { pct ->
                runOnUiThread {
                    binding.statusText.text = "${getString(R.string.llm_downloading)} $pct%"
                }
            },
            onDone = { ok ->
                runOnUiThread {
                    Toast.makeText(
                        this,
                        if (ok) getString(R.string.llm_ready) else "Model download nahi ho saka, WiFi check karein",
                        Toast.LENGTH_LONG
                    ).show()
                    showStatus(getString(R.string.status_idle), ReactorView.ReactorState.IDLE)
                }
            }
        )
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
                    isOnline = ok
                    binding.serverText.text =
                        if (ok) getString(R.string.status_online) else getString(R.string.status_offline)
                }
            }
        } catch (e: Exception) {
            runOnUiThread {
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
    private fun addChatMessage(who: String, text: String, emotion: EmotionEngine.Emotion?) {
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
        val whoColor = HybridChatStyle.whoColor(who, emotion)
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
