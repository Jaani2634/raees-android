package com.raees.assistant

import android.animation.ValueAnimator
import android.app.role.RoleManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.graphics.Typeface
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.raees.assistant.databinding.ActivityLauncherBinding
import org.json.JSONArray
import kotlin.math.abs

/**
 * Raees Launcher: poora home screen, Jarvis HUD ki shakal me.
 *
 * Aam launcher ke saare kaam: app drawer, app search, widgets,
 * wallpaper, folders, app uninstall, recent apps, notification shade
 * (Accessibility service se), settings shortcut, clock/date widget.
 * System ka recents gesture/button bhi kaam karta hai, launcher us ko
 * rokta nahi. Har function normal hai, sirf look Jarvis jesa hai.
 *
 * Android 10 se 15 tak: RoleManager se default launcher (API 29+),
 * edge-to-edge insets, widget host, scoped storage se koi lena dena nahi.
 */
class LauncherActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLauncherBinding
    private lateinit var widgetHelper: WidgetHelper
    private var allApps: List<AppInfo> = emptyList()
    // v0.2.0 home redesign: Recommended apps adapter + side drawer state.
    // (Purana appAdapter/recentAdapter khatam — A-Z list ab AppDrawerActivity
    // mein hai, Recent ki jagah Recommended hai.)
    private var recommendedAdapter: RecommendedAdapter? = null
    private var drawerOpen = false
    private var drawerFoldersBox: android.widget.LinearLayout? = null
    private var weatherLoaded = false
    // Royal theme (v0.2.0): mic pulse animation ka animator.
    private var micPulseAnimator: ValueAnimator? = null
    // Stage 3 Step 1: aakhri mosam ka text, detail dialog ke liye.
    private var lastWeatherText: String? = null
    // v0.1.7: icon pack cache + double-tap lock detector.
    private var iconPackMapping: Map<String, String> = emptyMap()
    private var iconPackPkg: String = ""
    private lateinit var doubleTapDetector: GestureDetector
    // v0.1.7 fix round 2: homepage paged grid (ViewPager2) + live badges.
    private var homePagerAdapter: HomePagerAdapter? = null
    private var homePageCount: Int = 0
    // Step 2 (v0.1.9): chuni hui category, home pages us ki apps dikhate hain.
    private var selectedCategory: String = AppCategories.ALL
    private val badgeRefreshListener = { runOnUiThread { loadApps() } }

    private val widgetPickLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val view = widgetHelper.onWidgetPicked(result.resultCode, result.data)
        if (view != null) {
            val configure = widgetHelper.needsConfigure(widgetHelper.pendingWidgetId())
            if (configure != null) {
                widgetConfigureLauncher.launch(configure)
            } else {
                addWidgetView(view, widgetHelper.pendingWidgetId())
            }
        }
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // RoleManager.requestRole API me maujood nahi hai, is liye
        // createRequestRoleIntent ka nateeja yahan check karte hain.
        val roleManager = getSystemService(RoleManager::class.java)
        val granted = roleManager?.isRoleHeld(RoleManager.ROLE_HOME) == true
        val msg = if (granted) "Raees launcher default ban gaya" else "Default launcher nahi badla"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private val widgetConfigureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val view = widgetHelper.createView(widgetHelper.pendingWidgetId())
            if (view != null) addWidgetView(view, widgetHelper.pendingWidgetId())
        }
    }

    data class AppInfo(
        val label: String,
        val packageName: String,
        val icon: Drawable,
        // Step 2 (v0.1.9): activityName, per-app icon override ke liye.
        val activityName: String = ""
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Royal theme (v0.2.0): theme pehle lagao, taake inflate hone
        // wale views (HomeStripView waghera) sahi rangon se banein.
        ThemeEngine.applyDefaultIfNeeded(this)
        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // LOCKED BRANDING: kabhi change nahi hoti.
        Branding.applyTo(binding.brandText)
        // v0.1.7 fix round 2: chuna hua font section labels par bhi lagao,
        // taake font picker ka asar dikhe (pehle sirf brand par Orbitron
        // tha, aur applyTo kahin call hi nahi hota tha).
        FontHelper.applyTo(binding.homeAppsTitle)
        FontHelper.applyTo(binding.recommendedTitle)
        FontHelper.applyTo(binding.launcherVoiceState)
        // Homepage paged grid: swipe transition + dots indicator.
        binding.homePager.setPageTransformer(ZoomOutPageTransformer())
        binding.homePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePageDots(homePageCount, position)
            }
        })

        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.launcherRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Launcher background: gallery se chuna hua wallpaper, default
        // dark HUD photo, taake launcher hamesha mockup jaisa lage.
        applyLauncherBackground()

        widgetHelper = WidgetHelper(this)
        setupSideDrawer()
        setupRecommended()
        // Lightweight (v0.2.0): widgets pehli frame ke baad lagao, taake
        // home fori khule — AppWidgetHostView banana bhaari ho sakta hai.
        binding.root.post { setupWidgets() }
        // Step 2 (v0.1.9): Hybrid redesign + NEWS hub wiring.
        setupStep2()
        // Royal theme (v0.2.0): home ka chrome gold + black.
        applyRoyalHomeStyling()
        // Styled enter animation: halka fade + scale-in (220ms, light).
        if (RoyalTheme.isStyled(this)) {
            binding.launcherRoot.alpha = 0f
            binding.launcherRoot.scaleX = 0.98f
            binding.launcherRoot.scaleY = 0.98f
            binding.launcherRoot.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(220).start()
        }
        // v0.1.7: bundled packs (Vosk + Piper) background mein tayyar karo,
        // launcher home screen hai, is liye yahan bhi.
        BundledPacks.prepareAllInBackground(this)

        // v0.2.0 home redesign: hamburger se side drawer, dim par tap
        // ya back par drawer band. Home par aur koi button nahi.
        binding.btnHamburger.setOnClickListener { openDrawer() }
        binding.drawerDim.setOnClickListener { closeDrawer() }
        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (drawerOpen) closeDrawer() else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        )
        // Stage 3 Step 1: orbital ring — core tap par assistant, app tap par app.
        binding.orbitalRing.onCoreTap = {
            Log.d("RaeesCoreTap", "core tap: MainActivity auto_listen=true khol raha hun")
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        binding.orbitalRing.onAppTap = { app -> launchApp(app) }
        // Royal feature ring (v0.2.0): ring par apps ki jagah 8 feature
        // buttons (Chat, Tools, Vision, Media, Code, Memory, Search,
        // Tasks) — Royal mockup jesa. Baaki themes mein app ring rehta hai.
        if (RoyalTheme.isStyled(this)) {
            binding.orbitalRing.useFeatures = true
            binding.orbitalRing.setFeatures(royalFeatures())
            binding.orbitalRing.onFeatureTap = { handleRoyalFeature(it) }
        }
        // Stage 3 Step 1: strip — mosam par tap par detail, battery par tap par setting.
        binding.homeStrip.onWeatherClick = { showWeatherDetailDialog() }
        binding.homeStrip.onBatteryClick = {
            startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        binding.launcherMic.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        // v0.1.7: khali jagah par double tap = screen lock.
        doubleTapDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (LauncherPrefs.doubleTapLockOn(this@LauncherActivity)) lockScreenNow()
                return true
            }
        })
        binding.root.setOnTouchListener { _, event ->
            doubleTapDetector.onTouchEvent(event)
            false
        }
        // Default home app wala system dialog pehli launch par NAHI
        // khulta (robot test 14 Dec 2026: dialog ne screen map rok diya
        // tha, aur naya user bhi app dekhne se pehle atakta tha). Ab ye
        // sirf side drawer ke Settings button se khulta hai.
        // v0.2.0: update notification par tap — download poora ho to install prompt.
        maybePromptInstall()
    }

    override fun onStart() {
        super.onStart()
        widgetHelper.startListening()
    }

    override fun onStop() {
        super.onStop()
        widgetHelper.stopListening()
    }

    override fun onResume() {
        super.onResume()
        // Royal theme (v0.2.0): mic pulse animation shuru karo.
        startMicPulse()
        // v0.1.7 fix round 2: notification aate hi badge dikhe, onResume
        // ka wait na karna pare (pehle grid sirf onResume par banta tha).
        NotificationStore.addChangeListener(badgeRefreshListener)
        applyLauncherBackground()
        loadApps()
        refreshDrawerFolders()
        updateStatusLine()
        loadWeather()
    }

    override fun onPause() {
        super.onPause()
        // Royal mic pulse band karo (battery: sirf dikhe to chale).
        stopMicPulse()
        NotificationStore.removeChangeListener(badgeRefreshListener)
    }

    /** Gallery se chuna hua launcher background lagao. */
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyLauncherBackground() {
        try {
            binding.launcherRoot.background =
                ContextCompat.getDrawable(this, WallpaperStore.launcherBackgroundRes(this))
        } catch (e: Exception) {
            // Drawable na mile to dark background rehta hai.
        }
    }

    /** Double-tap lock: pehle Accessibility, phir device admin. */
    private fun lockScreenNow() {
        if (RaeesAccessibilityService.lockScreen()) {
            Toast.makeText(this, "Screen lock kar di", Toast.LENGTH_SHORT).show()
            return
        }
        if (ScreenLockHelper.isAdmin(this)) {
            try {
                val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
                dpm.lockNow()
                Toast.makeText(this, "Screen lock kar di", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, R.string.lock_need_access, Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, R.string.lock_need_access, Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    /** Neeche status line: version, neural link, battery. Mockup jaisi feel. */
    private fun updateStatusLine() {
        val battery = try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        } catch (e: Exception) {
            -1
        }
        binding.launcherStatusLine.text = if (battery >= 0) {
            getString(R.string.launcher_status_line, BuildConfig.VERSION_NAME, battery)
        } else {
            "JARVIS ${BuildConfig.VERSION_NAME} • NEURAL LINK: ACTIVE • SECURE"
        }
    }

    /** Mausam (Rahim Yar Khan, Open-Meteo, koi key nahi). Offline ho to wahi likho.
     *  Stage 3 Step 1: mosam strip par dikhta hai, purana panel khatam. */
    private fun loadWeather() {
        if (weatherLoaded) return
        Thread {
            val w = OfflineUtils.weatherNow(this)
            runOnUiThread {
                if (w != null) {
                    lastWeatherText = w.text
                    binding.homeStrip.setWeather(w.text, weatherIconFor(w.code))
                    weatherLoaded = true
                } else {
                    binding.homeStrip.setWeather(
                        getString(R.string.launcher_weather_fail),
                        R.drawable.ic_weather_cloud
                    )
                }
            }
        }.start()
    }

    /** Strip par mosam tap: detail dialog (mosam ka text). */
    private fun showWeatherDetailDialog() {
        val text = lastWeatherText ?: getString(R.string.launcher_weather_fail)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.weather_detail_title))
            .setMessage(text)
            .setPositiveButton("Theek hai", null)
            .show()
    }

    /** WMO weather code se icon: suraj, badal, barish, baraf, dhund. */
    private fun weatherIconFor(code: Int): Int = when (code) {
        0 -> R.drawable.ic_weather_sun
        1, 2, 3 -> R.drawable.ic_weather_cloud
        45, 48 -> R.drawable.ic_weather_fog
        51, 53, 55, 61, 63, 65, 95 -> R.drawable.ic_weather_rain
        71, 73, 75 -> R.drawable.ic_weather_snow
        else -> R.drawable.ic_weather_cloud
    }

    // ---------------- Tiles ----------------

    /**
     * v0.2.0 home redesign: tile grid home se hata diya gaya — quick
     * actions ab side drawer mein hain. Actions wahi hain, sirf jagah
     * badli hai; koi function remove nahi hua.
     */
    private fun quickActions(): List<Pair<String, () -> Unit>> {
        return listOf(
            // Step 3 (v0.1.9): gol dialer khule, system dialer nahi.
            getString(R.string.tile_call) to {
                startActivity(Intent(this, DialerActivity::class.java))
            },
            getString(R.string.tile_sms) to {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
                startActivity(intent)
            },
            getString(R.string.tile_music) to {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
                startActivity(intent)
            },
            getString(R.string.tile_search) to {
                startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
            },
            getString(R.string.tile_flash) to { toggleTorch() },
            getString(R.string.tile_wifi) to {
                startActivity(Intent(Settings.Panel.ACTION_WIFI))
            },
            getString(R.string.tile_wallpaper) to {
                startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
            },
            getString(R.string.tile_settings) to {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            },
            getString(R.string.tile_notify) to { openNotificationShade() },
            // Step 2 (v0.1.9): NEWS hub tile.
            getString(R.string.tile_news) to {
                startActivity(Intent(this, NewsHub::class.java))
            },
            // Step 4 (v0.1.9): routines aur modes ki screen.
            getString(R.string.tile_routines) to {
                startActivity(Intent(this, RoutinesActivity::class.java))
            },
            // Step 5 (v0.1.9): video copilot, shop copilot, din shuru/khatam.
            getString(R.string.tile_copilot) to {
                startActivity(Intent(this, CopilotActivity::class.java))
            }
        )
    }

    // ---------------- Step 2 (v0.1.9): Hybrid redesign + NEWS hub ----------------

    /** Step 2 wiring: theme default, 3D core, search pill, category chips. */
    private fun setupStep2() {
        ThemeEngine.applyDefaultIfNeeded(this)
        // 3D core: ReactorCoreView peeche, OrbitalRingView ka canvas core band.
        // EGL fail ho to fallback par canvas core wapas.
        binding.reactorCore.onFallback = {
            binding.orbitalRing.use3dCore = false
        }
        binding.orbitalRing.use3dCore = true
        // Search pill: tap par AppDrawerActivity (A-Z, voice search, contacts).
        binding.searchPill.setOnClickListener {
            HapticHelper.tap(binding.searchPill)
            startActivity(Intent(this, AppDrawerActivity::class.java))
        }
        setupCategoryChips()
    }

    /**
     * Royal theme (v0.2.0): home screen ka chrome gold + black.
     * Sirf Royal mein chalta hai; baaki themes mein XML wale rang
     * (cyan) wese hi rehte hain. Tagline, mic, 3 buttons, search
     * pill, section titles, tiles aur folder buttons gold hote hain.
     */
    private fun applyRoyalHomeStyling() {
        if (!RoyalTheme.isStyled(this)) return
        val palette = RoyalTheme.palette(this)
        val arc = ArcTheme.isArc(this)
        binding.root.setBackgroundColor(palette.bg)
        binding.brandText.setTextColor(palette.accent)
        binding.brandText.textSize = 36f
        binding.brandTagline.text =
            getString(if (arc) R.string.arc_tagline else R.string.royal_tagline)
        binding.brandTagline.setTextColor(
            if (arc) palette.accent2 else RoyalTheme.RED_BRIGHT
        )
        binding.launcherMic.setBackgroundResource(
            if (arc) R.drawable.mic_bg_arc else R.drawable.mic_bg_royal
        )
        binding.launcherMic.setColorFilter(palette.accent)
        binding.launcherVoiceState.text =
            getString(if (arc) R.string.arc_mic_hint else R.string.royal_mic_hint)
        binding.launcherVoiceState.setTextColor(palette.textDim)
        binding.launcherWaveform.background = RoyalTheme.glassPanel(this, palette.accent)
        binding.searchPill.background = RoyalTheme.glassPanel(this, palette.accent)
        binding.searchPill.setTextColor(palette.accent2)
        binding.homeAppsTitle.setTextColor(palette.accent2)
        binding.recommendedTitle.setTextColor(palette.accent2)
        binding.launcherStatusLine.setTextColor(palette.textDim)
        addPressScale(binding.launcherMic)
    }

    /** Royal feature ring ke 8 buttons (Royal mockup jese). */
    private fun royalFeatures(): List<OrbitalRingView.FeatureItem> {
        return listOf(
            OrbitalRingView.FeatureItem("chat", getString(R.string.royal_feat_chat), R.drawable.ic_feat_chat),
            OrbitalRingView.FeatureItem("tools", getString(R.string.royal_feat_tools), R.drawable.ic_feat_tools),
            OrbitalRingView.FeatureItem("vision", getString(R.string.royal_feat_vision), R.drawable.ic_feat_vision),
            OrbitalRingView.FeatureItem("media", getString(R.string.royal_feat_media), R.drawable.ic_feat_media),
            OrbitalRingView.FeatureItem("code", getString(R.string.royal_feat_code), R.drawable.ic_feat_code),
            OrbitalRingView.FeatureItem("memory", getString(R.string.royal_feat_memory), R.drawable.ic_feat_memory),
            OrbitalRingView.FeatureItem("search", getString(R.string.royal_feat_search), R.drawable.ic_feat_search),
            OrbitalRingView.FeatureItem("tasks", getString(R.string.royal_feat_tasks), R.drawable.ic_feat_tasks)
        )
    }

    /** Royal feature ring tap: har button kaam karta hai, koi dead
     *  button nahi. Code = Copilot (agent workbench), Memory = chat
     *  (Memory card MainActivity HUD mein hai). */
    private fun handleRoyalFeature(feature: OrbitalRingView.FeatureItem) {
        HapticHelper.tap(binding.orbitalRing)
        when (feature.id) {
            "chat" -> startActivity(Intent(this, MainActivity::class.java))
            "tools" -> showLauncherSettingsDialog()
            "vision" -> startActivity(Intent(this, VisionOnboardingActivity::class.java))
            "media" -> {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
                startActivity(intent)
            }
            "code" -> startActivity(Intent(this, CopilotActivity::class.java))
            "memory" -> startActivity(Intent(this, MainActivity::class.java))
            "search" -> startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
            "tasks" -> startActivity(Intent(this, RoutinesActivity::class.java))
        }
    }

    /** Button dabane par halki press animation (Royal): 0.94 scale,
     *  phir wapas. 90ms down + 120ms up — halki aur tez, locked GUI
     *  rule (fast, responsive, light animation) barkarar. */
    private fun addPressScale(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
    }

    /** Mic pulse animation (Royal): halka scale 1.0 se 1.07, 1.4s
     *  reverse loop. Sirf dikhe to chalta hai (onResume/onPause). */
    private fun startMicPulse() {
        if (!RoyalTheme.isStyled(this)) return
        stopMicPulse()
        micPulseAnimator = ValueAnimator.ofFloat(1f, 1.07f).apply {
            duration = 1400L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                val s = it.animatedValue as Float
                binding.launcherMic.scaleX = s
                binding.launcherMic.scaleY = s
            }
            start()
        }
    }

    private fun stopMicPulse() {
        micPulseAnimator?.cancel()
        micPulseAnimator = null
        if (::binding.isInitialized) {
            binding.launcherMic.scaleX = 1f
            binding.launcherMic.scaleY = 1f
        }
    }

    /** Category chips: Sab / Social / Music / Shopping / Baaki + user categories. */
    private fun setupCategoryChips() {
        val cats = listOf(AppCategories.ALL) + AppCategories.allCategories(this)
        binding.categoryChips.removeAllViews()
        for (cat in cats) {
            val chip = TextView(this).apply {
                text = cat
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                FontHelper.applyTo(this)
                val selected = cat == selectedCategory
                val styled = RoyalTheme.isStyled(this@LauncherActivity)
                val palette = RoyalTheme.palette(this@LauncherActivity)
                background = if (selected) {
                    if (styled) RoyalTheme.glassPanel(this@LauncherActivity, palette.accent)
                    else HybridTheme.glassPanel(this@LauncherActivity, HybridTheme.GOLD)
                } else {
                    if (styled) RoyalTheme.glassPanel(this@LauncherActivity, palette.textDim)
                    else HybridTheme.glassPanel(this@LauncherActivity, HybridTheme.CYAN)
                }
                setTextColor(
                    if (selected) {
                        if (styled) palette.accent2 else HybridTheme.GOLD
                    } else {
                        if (styled) palette.textDim else HybridTheme.CYAN
                    }
                )
                setOnClickListener {
                    if (selectedCategory != cat) {
                        selectedCategory = cat
                        setupCategoryChips()
                        setupHomePages(allApps)
                    }
                }
            }
            val params = android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, dp(8), 0)
            binding.categoryChips.addView(chip, params)
        }
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: run {
                Toast.makeText(this, "Is phone me torch nahi hai", Toast.LENGTH_SHORT).show()
                return
            }
            // Shared state: voice command (OfflineCommands.setTorch) bhi yahi
            // parhta aur update karta hai, taake dono ka state aik ho.
            val on = !TokenStore.isTorchOn(this)
            cm.setTorchMode(id, on)
            TokenStore.setTorchOn(this, on)
            Toast.makeText(
                this,
                if (on) getString(R.string.cmd_flash_on) else getString(R.string.cmd_flash_off),
                Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Torch nahi chal saka", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openNotificationShade() {
        if (RaeesAccessibilityService.expandNotifications()) return
        Toast.makeText(this, R.string.notify_need_access, Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    // ---------------- Default launcher ----------------

    private fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        return false
    }

    /**
     * Default home app ka system dialog sirf user ke button dabane par
     * khulta hai (side drawer, Settings). Pehli launch par khud nahi
     * khulta, taake naya user pehle app dekh sake.
     */
    private fun requestDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    // ---------------- App drawer + search ----------------

    // ---------------- v0.2.0 home redesign: side drawer ----------------

    /** Side drawer: hamburger se khulta hai. Sections — Settings,
     *  Apps, Quick actions, Folders, Update. Dashboard yahan
     *  BILKUL NAHI hai — dashboard sirf website par hai
     *  (https://raees.pheonixshop.store), app mein kahin nahi.
     *  Items code se bante hain, taake Royal gold styling aik jagah se lage. */
    private fun setupSideDrawer() {
        val content = binding.drawerContent
        val palette = RoyalTheme.palette(this)
        val header = TextView(this).apply {
            text = "Raees"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(palette.accent)
            FontHelper.applyTo(this, true)
        }
        content.addView(header)
        val sub = TextView(this).apply {
            text = getString(R.string.royal_tagline)
            textSize = 12f
            setTextColor(palette.textDim)
        }
        content.addView(sub)

        drawerSection(getString(R.string.drawer_settings_section))
        drawerItem(getString(R.string.drawer_default_home)) {
            if (isDefaultLauncher()) {
                Toast.makeText(this, "Raees pehle se default home app hai", Toast.LENGTH_SHORT).show()
            } else {
                requestDefaultLauncher()
            }
        }
        drawerItem(getString(R.string.launcher_settings_title)) { showLauncherSettingsDialog() }
        drawerItem(getString(R.string.theme_title)) { showThemeDialog() }
        drawerItem(getString(R.string.font_title)) { showFontDialog() }
        drawerItem(getString(R.string.icon_pack_title)) { showIconPackDialog() }
        drawerItem(getString(R.string.wallpaper_title)) { showWallpaperDialog() }
        drawerItem(getString(R.string.live_wallpaper_title)) { openLiveWallpaperPicker() }
        drawerItem(getString(R.string.reactor_settings_title)) { showReactorSettingsDialog() }

        drawerSection(getString(R.string.drawer_apps_section))
        drawerItem(getString(R.string.drawer_all_apps)) {
            startActivity(Intent(this, AppDrawerActivity::class.java))
        }
        drawerItem(getString(R.string.drawer_add_widget)) {
            widgetPickLauncher.launch(widgetHelper.pickWidget())
        }

        drawerSection(getString(R.string.drawer_quick_section))
        for ((label, action) in quickActions()) {
            drawerItem(label) { action() }
        }

        drawerSection(getString(R.string.drawer_folders_section))
        drawerFoldersBox = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        content.addView(drawerFoldersBox)
        drawerItem(getString(R.string.drawer_new_folder)) { showNewFolderDialog() }

        // Update: naya version ho to us ka tag dikhao, warna sirf "Update".
        val pendingTag = UpdateChecker.pendingUpdateTag(this)
        val updateLabel = if (pendingTag != null) {
            "${getString(R.string.drawer_update)} — $pendingTag"
        } else {
            getString(R.string.drawer_update)
        }
        drawerItem(updateLabel) { checkUpdateFromDrawer() }
    }

    private fun drawerSection(title: String) {
        val palette = RoyalTheme.palette(this)
        val tv = TextView(this).apply {
            text = title
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(palette.accent)
            setPadding(0, dp(18), 0, dp(6))
            FontHelper.applyTo(this, true)
        }
        binding.drawerContent.addView(tv)
    }

    private fun drawerItem(text: String, onClick: () -> Unit) {
        val palette = RoyalTheme.palette(this)
        val tv = TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(palette.text)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            FontHelper.applyTo(this)
            setOnClickListener {
                HapticHelper.tap(this)
                closeDrawer()
                onClick()
            }
        }
        if (RoyalTheme.isStyled(this)) addPressScale(tv)
        binding.drawerContent.addView(tv)
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        refreshDrawerFolders()
        binding.drawerDim.visibility = View.VISIBLE
        binding.drawerDim.alpha = 0f
        binding.drawerDim.animate().alpha(1f).setDuration(180).start()
        binding.sideDrawer.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        binding.drawerDim.animate().alpha(0f).setDuration(180)
            .withEndAction { binding.drawerDim.visibility = View.GONE }.start()
        val offPx = -320f * resources.displayMetrics.density
        binding.sideDrawer.animate().translationX(offPx).setDuration(220).start()
    }

    /** Drawer mein folders ki list: har folder aik row, tap par us ki
     *  apps; long-press par delete. Home par folders ki row nahi hai. */
    private fun refreshDrawerFolders() {
        val box = drawerFoldersBox ?: return
        box.removeAllViews()
        for (folder in FolderStore.getFolders(this)) {
            val btn = Button(this).apply {
                text = "${folder.name} (${folder.apps.size})"
                FontHelper.applyTo(this)
                if (RoyalTheme.isStyled(this@LauncherActivity)) {
                    background = RoyalTheme.goldButton(this@LauncherActivity)
                    setTextColor(RoyalTheme.palette(this@LauncherActivity).accent2)
                    addPressScale(this)
                }
                setOnClickListener { showFolderContents(folder) }
                setOnLongClickListener {
                    DialogHelper.builder(this@LauncherActivity)
                        .setTitle(getString(R.string.action_delete_folder))
                        .setMessage(folder.name)
                        .setPositiveButton("Delete karein") { _, _ ->
                            FolderStore.deleteFolder(this@LauncherActivity, folder.name)
                            refreshDrawerFolders()
                        }
                        .setNegativeButton("Radd karein", null)
                        .show()
                    true
                }
            }
            box.addView(btn)
        }
    }

    // ---------------- v0.2.0 home redesign: Recommended apps ----------------

    /** Recommended apps: sab se zyada khulne wali apps, horizontal row.
     *  Khaali ho (fresh install) to section chhupa rehta hai. */
    private fun setupRecommended() {
        recommendedAdapter = RecommendedAdapter(emptyList())
        binding.recommendedList.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recommendedList.adapter = recommendedAdapter
    }

    private fun loadRecommended(apps: List<AppInfo>) {
        val top = FolderStore.getTopLaunched(this, 8)
        val pm = packageManager
        val recommended = top.mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                apps.firstOrNull { it.packageName == pkg }
                    ?: AppInfo(
                        pm.getApplicationLabel(info).toString(),
                        pkg,
                        pm.getApplicationIcon(info)
                    )
            } catch (e: Exception) {
                null
            }
        }
        val show = recommended.isNotEmpty()
        binding.recommendedTitle.visibility = if (show) View.VISIBLE else View.GONE
        binding.recommendedList.visibility = if (show) View.VISIBLE else View.GONE
        recommendedAdapter?.update(recommended)
    }

    inner class RecommendedAdapter(private var apps: List<AppInfo>) :
        RecyclerView.Adapter<RecommendedAdapter.Holder>() {

        fun update(newApps: List<AppInfo>) {
            apps = newApps
            notifyDataSetChanged()
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.appIcon)
            val name: TextView = view.findViewById(R.id.appName)
            val badge: TextView = view.findViewById(R.id.badgeCount)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app, parent, false)
            view.layoutParams = RecyclerView.LayoutParams(
                (120 * view.resources.displayMetrics.density).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            bindAppCell(holder.icon, holder.name, holder.badge, holder.itemView, apps[position])
        }

        override fun getItemCount(): Int = apps.size
    }

    // ---------------- v0.2.0: drawer se in-app update ----------------

    /** Drawer se update check: pehle GitHub releases, naya mile to
     *  download dialog; nahi mile to "latest version" toast.
     *  Download poora ho gaya ho to pehle install karwao. */
    private fun checkUpdateFromDrawer() {
        val pendingFile = UpdateChecker.pendingApkPath(this)?.let { java.io.File(it) }
        if (pendingFile != null && pendingFile.exists()) {
            showInstallPrompt(pendingFile)
            return
        }
        Toast.makeText(this, getString(R.string.update_checking), Toast.LENGTH_SHORT).show()
        Thread {
            val info = UpdateChecker.checkGitHubRelease()
                ?: UpdateChecker.checkForUpdate(
                    TokenStore.getServer(this), TokenStore.getToken(this)
                )
            runOnUiThread {
                if (info == null) {
                    Toast.makeText(this, getString(R.string.update_check_failed), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                if (!UpdateChecker.isUpdateAvailable(this, info)) {
                    Toast.makeText(this, getString(R.string.update_no_update), Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                UpdateChecker.savePendingUpdate(this, info.versionName, info.apkUrl)
                DialogHelper.builder(this)
                    .setTitle(getString(R.string.update_available) + " " + info.versionName)
                    .setMessage(
                        if (info.changelog.isNotBlank()) info.changelog
                        else getString(R.string.update_available_msg)
                    )
                    .setPositiveButton(getString(R.string.update_download)) { _, _ ->
                        val id = UpdateChecker.downloadApk(this, info)
                        UpdateChecker.saveDownloadId(this, id)
                        Toast.makeText(this, getString(R.string.update_downloading), Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(getString(R.string.update_later), null)
                    .show()
            }
        }.start()
    }

    /** Install prompt: system install dialog aik tap mangta hai —
     *  Play Store ke baghair zero-tap update nahi hota — lekin
     *  uninstall nahi hota aur data mehfooz rehta hai. */
    private fun showInstallPrompt(file: java.io.File) {
        DialogHelper.builder(this)
            .setTitle(getString(R.string.update_downloaded))
            .setMessage(getString(R.string.update_install_msg))
            .setPositiveButton(getString(R.string.update_install_now)) { _, _ ->
                if (!UpdateChecker.canInstall(this)) {
                    UpdateChecker.openInstallPermissionSettings(this)
                    Toast.makeText(this, getString(R.string.update_need_permission), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                if (UpdateChecker.installDownloadedApk(this, file)) {
                    UpdateChecker.clearPendingApk(this)
                } else {
                    Toast.makeText(this, getString(R.string.update_install_failed), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.update_later), null)
            .show()
    }

    /** Update notification par tap: download poora ho to install prompt. */
    private fun maybePromptInstall() {
        if (intent?.getBooleanExtra("update_install", false) != true) return
        val file = UpdateChecker.pendingApkPath(this)?.let { java.io.File(it) }
        if (file != null && file.exists()) showInstallPrompt(file)
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val infos: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
            // v0.1.7: hidden apps gayab, icon pack ka icon pehle.
            val hidden = LauncherPrefs.hiddenApps(this@LauncherActivity)
            val packPkg = LauncherPrefs.getIconPack(this@LauncherActivity)
            if (packPkg != iconPackPkg) {
                iconPackMapping = if (packPkg.isBlank()) emptyMap()
                else IconPackManager.loadMapping(this@LauncherActivity, packPkg)
                iconPackPkg = packPkg
            }
            val mapping = iconPackMapping
            val apps = infos.mapNotNull {
                val pkg = it.activityInfo.packageName
                if (hidden.contains(pkg)) {
                    null
                } else {
                    val component = ComponentName(pkg, it.activityInfo.name)
                    val packIcon = if (packPkg.isNotBlank()) {
                        IconPackManager.packIcon(this@LauncherActivity, packPkg, mapping, component)
                    } else {
                        null
                    }
                    AppInfo(
                        it.loadLabel(pm).toString(),
                        pkg,
                        packIcon ?: it.loadIcon(pm),
                        it.activityInfo.name
                    )
                }
            }.sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps = apps
                setupHomePages(apps)
                loadRecommended(apps)
                // Stage 3 Step 1: ring par pehli 12 apps.
                binding.orbitalRing.setApps(apps)
            }
        }.start()
    }

    /** Homepage: SAARI apps, pages mein, normal mobile ki tarah.
     *  Har page par cols x 3 apps (grid setting se), swipe se page
     *  badlo, neeche dots, page badalte waqt zoom+fade transition.
     *  "Quick apps" (sirf pehli 12) khatam — baqi apps bhi home par hain.
     *  A-Z list aur search ab AppDrawerActivity mein hai. */
    private fun setupHomePages(apps: List<AppInfo>) {
        // Step 2: category chip chuni ho to sirf us category ki apps.
        // Ring ko hamesha saari apps milti hain (loadApps mein setApps).
        val shown = AppCategories.appsIn(this, selectedCategory, apps)
        val cols = LauncherPrefs.getGridCols(this)
        val perPage = cols * 3
        val pages = if (shown.isEmpty()) emptyList() else shown.chunked(perPage)
        homePageCount = pages.size
        if (binding.homePager.currentItem >= pages.size) {
            binding.homePager.setCurrentItem(0, false)
        }
        val adapter = homePagerAdapter ?: HomePagerAdapter(pages, cols).also {
            homePagerAdapter = it
            binding.homePager.adapter = it
        }
        adapter.update(pages, cols)
        updatePageDots(pages.size, binding.homePager.currentItem)
    }

    /** Page indicator dots: aik dot har page ke liye, current accent rang. */
    private fun updatePageDots(pageCount: Int, current: Int) {
        binding.pageDots.removeAllViews()
        binding.pageDots.visibility = if (pageCount > 1) View.VISIBLE else View.GONE
        val accent = LauncherPrefs.accentColor(this)
        val dim = ContextCompat.getColor(this, R.color.jarvis_text_dim)
        for (i in 0 until pageCount) {
            val dot = TextView(this).apply {
                text = "●"
                textSize = 12f
                setPadding(10, 0, 10, 0)
                setTextColor(if (i == current) accent else dim)
            }
            binding.pageDots.addView(dot)
        }
    }

    /** Page swipe transition: zoom out + halka fade (ViewPager2 ka apna
     *  slide rehta hai, ye us ke upar hai). Translation nahi badalte,
     *  warna paging kharab hoti hai. */
    private class ZoomOutPageTransformer : ViewPager2.PageTransformer {
        override fun transformPage(page: View, position: Float) {
            val a = abs(position)
            page.alpha = (1f - 0.35f * a).coerceAtLeast(0.65f)
            val scale = (1f - 0.12f * a).coerceAtLeast(0.88f)
            page.scaleX = scale
            page.scaleY = scale
        }
    }

    /** ViewPager2 adapter: har page aik RecyclerView grid hai. */
    private inner class HomePagerAdapter(
        private var pages: List<List<AppInfo>>,
        private var cols: Int
    ) : RecyclerView.Adapter<HomePagerAdapter.PageHolder>() {

        inner class PageHolder(val grid: RecyclerView) : RecyclerView.ViewHolder(grid) {
            var pageAdapter: PageAppAdapter? = null
        }

        fun update(newPages: List<List<AppInfo>>, newCols: Int) {
            pages = newPages
            cols = newCols
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val grid = RecyclerView(parent.context).apply {
                layoutManager = GridLayoutManager(parent.context, cols)
                isNestedScrollingEnabled = false
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            return PageHolder(grid)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            (holder.grid.layoutManager as? GridLayoutManager)?.spanCount = cols
            val pageAdapter = holder.pageAdapter ?: PageAppAdapter(pages[position]).also {
                holder.pageAdapter = it
                holder.grid.adapter = it
            }
            pageAdapter.update(pages[position])
        }

        override fun getItemCount(): Int = pages.size
    }

    /** Aik page ke apps: wahi cell, wahi kaam (kholo, long-press, badge). */
    private inner class PageAppAdapter(
        private var apps: List<AppInfo>
    ) : RecyclerView.Adapter<PageAppAdapter.Holder>() {

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.appIcon)
            val name: TextView = view.findViewById(R.id.appName)
            val badge: TextView = view.findViewById(R.id.badgeCount)
        }

        fun update(newApps: List<AppInfo>) {
            apps = newApps
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app_page, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            bindAppCell(holder.icon, holder.name, holder.badge, holder.itemView, apps[position])
        }

        override fun getItemCount(): Int = apps.size
    }

    /** App cell binding, aik jagah se: icon, label, badge, tap, long-press.
     *  Home pages aur drawer dono yehi use karte hain, taake look aur
     *  kaam aik jese rahein. */
    private fun bindAppCell(
        icon: ImageView,
        name: TextView,
        badge: TextView,
        cell: View,
        app: AppInfo
    ) {
        val ctx = cell.context
        val sizePx = (LauncherPrefs.getIconSizeDp(ctx) * cell.resources.displayMetrics.density).toInt()
        // Step 2: WidgetPolish — icon override, dynamic icon, themed tint.
        icon.setImageDrawable(WidgetPolish.displayIcon(ctx, app, sizePx))
        icon.layoutParams.width = sizePx
        icon.layoutParams.height = sizePx
        name.text = WidgetPolish.displayLabel(ctx, app.packageName, app.label)
        name.visibility = if (LauncherPrefs.labelsOn(ctx)) View.VISIBLE else View.GONE
        FontHelper.applyTo(name)
        // v0.1.7 badges: unread count, amber dot.
        val count = if (LauncherPrefs.badgesOn(ctx)) NotificationStore.count(app.packageName) else 0
        if (count > 0) {
            badge.text = if (count > 99) "99+" else count.toString()
            badge.visibility = View.VISIBLE
        } else {
            badge.visibility = View.GONE
        }
        cell.setOnClickListener {
            HapticHelper.tap(cell)
            launchApp(app)
        }
        cell.setOnLongClickListener {
            HapticHelper.longPress(cell)
            showAppActions(app)
            true
        }
    }

    fun launchApp(app: AppInfo) {
        val intent = packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        // v0.1.7 fix round 2: app khulne ki slide transition, normal
        // mobile jesi (nayi activity daayein se andar, launcher baayein).
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        // App khul gayi to us ka badge clear.
        NotificationStore.clearCount(app.packageName)
        FolderStore.recordRecent(this, app.packageName)
        // v0.2.0 home redesign: Recommended apps ke liye launch count.
        FolderStore.recordLaunch(this, app.packageName)
    }

    private fun showAppActions(app: AppInfo) {
        val canHide = app.packageName != packageName
        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add(getString(R.string.action_open) to { launchApp(app) })
        items.add(getString(R.string.action_folder) to { showAddToFolderDialog(app) })
        items.add(getString(R.string.action_uninstall) to {
            val intent = Intent(
                Intent.ACTION_DELETE,
                Uri.parse("package:${app.packageName}")
            )
            startActivity(intent)
        })
        items.add(getString(R.string.action_info) to {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${app.packageName}")
            )
            startActivity(intent)
        })
        if (canHide) {
            items.add(getString(R.string.hide_app) to {
                LauncherPrefs.hideApp(this, app.packageName)
                Toast.makeText(this, getString(R.string.app_hidden, app.label), Toast.LENGTH_SHORT).show()
                loadApps()
            })
        }
        // Step 2: naam badlo, icon badlo, category badlo.
        items.add(getString(R.string.action_rename) to { showRenameDialog(app) })
        items.add(getString(R.string.action_icon) to { showIconOverrideDialog(app) })
        items.add(getString(R.string.action_category) to { showCategoryDialog(app) })
        val names = items.map { it.first }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle(app.label)
            .setItems(names) { _, which -> items[which].second() }
            .show()
    }

    /** Step 2: app ka naam badlo (sirf launcher mein dikhta hai). */
    private fun showRenameDialog(app: AppInfo) {
        val input = EditText(this).apply {
            hint = getString(R.string.action_rename)
            setText(WidgetPolish.displayLabel(this@LauncherActivity, app.packageName, app.label))
        }
        DialogHelper.builder(this)
            .setTitle(app.label)
            .setView(input)
            .setPositiveButton("Badlo") { _, _ ->
                WidgetPolish.setLabel(this, app.packageName, input.text.toString())
                loadApps()
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    /** Step 2: is app ka icon installed pack se badlo, ya system icon wapas. */
    private fun showIconOverrideDialog(app: AppInfo) {
        val packs = IconPackManager.installedPacks(this)
        if (packs.isEmpty()) {
            Toast.makeText(this, R.string.icon_pack_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val names = packs.map { it.label }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.action_icon))
            .setItems(names) { _, which ->
                val packPkg = packs[which].packageName
                val mapping = IconPackManager.loadMapping(this, packPkg)
                val component = ComponentName(app.packageName, app.activityName)
                val icon = IconPackManager.packIcon(this, packPkg, mapping, component)
                if (icon == null) {
                    Toast.makeText(this, R.string.icon_not_in_pack, Toast.LENGTH_SHORT).show()
                    return@setItems
                }
                WidgetPolish.setIconOverride(this, app.packageName, packPkg, app.activityName)
                loadApps()
            }
            .setNeutralButton(getString(R.string.icon_reset)) { _, _ ->
                WidgetPolish.setIconOverride(this, app.packageName, "", "")
                loadApps()
            }
            .show()
    }

    /** Step 2: app ko aik category se doosri mein le jao, ya nayi category banao. */
    private fun showCategoryDialog(app: AppInfo) {
        val cats = AppCategories.allCategories(this)
        val current = AppCategories.categoryOf(this, app.packageName)
        val currentIdx = cats.indexOf(current).coerceAtLeast(0)
        val names = (cats + getString(R.string.category_new)).toTypedArray()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.action_category))
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                if (which == cats.size) {
                    val input = EditText(this).apply {
                        hint = getString(R.string.category_name_hint)
                    }
                    DialogHelper.builder(this)
                        .setTitle(getString(R.string.category_new))
                        .setView(input)
                        .setPositiveButton("Banao") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isNotEmpty() && AppCategories.addCategory(this, name)) {
                                AppCategories.moveApp(this, app.packageName, name)
                                Toast.makeText(this, R.string.category_moved, Toast.LENGTH_SHORT).show()
                                loadApps()
                            }
                        }
                        .setNegativeButton("Radd karein", null)
                        .show()
                } else {
                    AppCategories.moveApp(this, app.packageName, cats[which])
                    Toast.makeText(this, R.string.category_moved, Toast.LENGTH_SHORT).show()
                    loadApps()
                }
                dialog.dismiss()
            }
            .show()
    }

    // ---------------- Folders ----------------

    private fun showNewFolderDialog() {
        val input = EditText(this).apply { hint = getString(R.string.folder_name_hint) }
        DialogHelper.builder(this)
            .setTitle(getString(R.string.btn_new_folder))
            .setView(input)
            .setPositiveButton("Banao") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    FolderStore.createFolder(this, name)
                    refreshDrawerFolders()
                }
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    private fun showAddToFolderDialog(app: AppInfo) {
        val folders = FolderStore.getFolders(this)
        if (folders.isEmpty()) {
            Toast.makeText(this, "Pehle naya folder banao", Toast.LENGTH_SHORT).show()
            return
        }
        val names = folders.map { it.name }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.action_folder))
            .setItems(names) { _, which ->
                FolderStore.addToFolder(this, names[which], app.packageName)
                refreshDrawerFolders()
                Toast.makeText(this, "${app.label} folder me daal diya", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showFolderContents(folder: FolderStore.Folder) {
        val pm = packageManager
        val apps = folder.apps.mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                AppInfo(pm.getApplicationLabel(info).toString(), pkg, pm.getApplicationIcon(info))
            } catch (e: Exception) {
                null
            }
        }
        if (apps.isEmpty()) {
            Toast.makeText(this, "Folder khali hai", Toast.LENGTH_SHORT).show()
            return
        }
        val names = apps.map { it.label }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle(folder.name)
            .setItems(names) { _, which ->
                launchApp(apps[which])
            }
            .setNeutralButton("Folder delete karein") { _, _ ->
                FolderStore.deleteFolder(this, folder.name)
                refreshDrawerFolders()
            }
            .show()
    }

    // ---------------- Widgets ----------------

    private fun setupWidgets() {
        restoreWidgets()
    }

    private fun widgetPrefs() = getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)

    private fun addWidgetView(view: android.appwidget.AppWidgetHostView, widgetId: Int) {
        applyWidgetSize(view, widgetId)
        view.setOnLongClickListener {
            showWidgetSizeDialog(widgetId, view)
            true
        }
        binding.widgetContainer.addView(view)
        saveWidgetId(widgetId)
        Toast.makeText(this, R.string.widget_added, Toast.LENGTH_SHORT).show()
    }

    /** Widget polish (Step 2): save hua size lagao (Chhota 120dp, Bara 260dp, Normal wrap). */
    private fun applyWidgetSize(view: android.appwidget.AppWidgetHostView, widgetId: Int) {
        val heightDp = WidgetPolish.widgetHeightDp(this, widgetId)
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (heightDp > 0) (heightDp * resources.displayMetrics.density).toInt()
            else ViewGroup.LayoutParams.WRAP_CONTENT
        )
        view.minimumHeight = 160
    }

    /** Widget par long-press: size badlo (Chhota / Normal / Bara). */
    private fun showWidgetSizeDialog(widgetId: Int, view: android.appwidget.AppWidgetHostView) {
        val sizes = arrayOf(
            getString(R.string.widget_size_small),
            getString(R.string.widget_size_normal),
            getString(R.string.widget_size_large)
        )
        val current = WidgetPolish.widgetSize(this, widgetId)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.widget_size_title))
            .setSingleChoiceItems(sizes, current) { dialog, which ->
                WidgetPolish.setWidgetSize(this, widgetId, which)
                applyWidgetSize(view, widgetId)
                dialog.dismiss()
            }
            .show()
    }

    private fun saveWidgetId(widgetId: Int) {
        val ids = getSavedWidgetIds().toMutableList()
        if (!ids.contains(widgetId)) ids.add(widgetId)
        widgetPrefs().edit().putString("widget_ids", JSONArray(ids).toString()).apply()
    }

    private fun getSavedWidgetIds(): List<Int> {
        val raw = widgetPrefs().getString("widget_ids", "[]") ?: "[]"
        val out = mutableListOf<Int>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.getInt(i))
        } catch (e: Exception) {
        }
        return out
    }

    private fun restoreWidgets() {
        for (id in getSavedWidgetIds()) {
            val view = widgetHelper.createView(id)
            if (view != null) {
                applyWidgetSize(view, id)
                view.setOnLongClickListener {
                    showWidgetSizeDialog(id, view)
                    true
                }
                binding.widgetContainer.addView(view)
            }
        }
    }

    // ---------------- v0.1.7 launcher settings ----------------

    /** One-tap theme dialog (Step 2): aik tap mein icons, rang, font, wallpaper. */
    private fun showThemeDialog() {
        val names = ThemeEngine.THEMES.map { getString(it.labelRes) }.toTypedArray()
        val current = ThemeEngine.THEMES
            .indexOfFirst { it.id == ThemeEngine.currentThemeId(this) }
            .coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.theme_title))
            .setSingleChoiceItems(names, current) { dialog, which ->
                ThemeEngine.applyTheme(this, ThemeEngine.THEMES[which].id)
                Toast.makeText(this, R.string.theme_applied, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                recreate()
            }
            .show()
    }

    /** Font picker: Orbitron, Rajdhani, Exo 2, System. Royal theme mein
     *  aik hi family (serif) lagti hai, baaki themes mein chuna hua font. */
    private fun showFontDialog() {
        val fonts = FontHelper.FONTS.map { it.second }.toTypedArray()
        val current = FontHelper.FONTS.indexOfFirst { it.first == FontHelper.getFontId(this) }
            .coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.font_title))
            .setSingleChoiceItems(fonts, current) { dialog, which ->
                FontHelper.setFontId(this, FontHelper.FONTS[which].first)
                dialog.dismiss()
                recreate()
            }
            .show()
    }

    /** Launcher settings dialog: icon pack, theme, font, grid, hide, badges, wallpaper. */
    private fun showLauncherSettingsDialog() {
        val layout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
        }
        fun actionButton(text: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                this.text = text
                setBackgroundColor(ContextCompat.getColor(this@LauncherActivity, R.color.jarvis_panel))
                setTextColor(ContextCompat.getColor(this@LauncherActivity, R.color.jarvis_text))
                setOnClickListener { onClick() }
                layout.addView(this)
            }
        }
        actionButton(getString(R.string.icon_pack_title)) { showIconPackDialog() }
        // Step 2 (v0.1.9): one-tap theme (Hybrid / Classic / Emerald).
        actionButton(getString(R.string.theme_title)) { showThemeDialog() }
        // Stage 3 Step 1: reactor settings (rang, size, pulse rings, raftaar).
        actionButton(getString(R.string.reactor_settings_title)) { showReactorSettingsDialog() }
        actionButton(getString(R.string.accent_title)) {
            val accents = arrayOf(
                getString(R.string.accent_cyan),
                getString(R.string.accent_amber),
                getString(R.string.accent_emerald),
                getString(R.string.accent_crimson),
                getString(R.string.accent_gold)
            )
            val current = when (LauncherPrefs.getAccent(this)) {
                LauncherPrefs.ACCENT_AMBER -> 1
                LauncherPrefs.ACCENT_EMERALD -> 2
                LauncherPrefs.ACCENT_CRIMSON -> 3
                LauncherPrefs.ACCENT_GOLD -> 4
                else -> 0
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.accent_title))
                .setSingleChoiceItems(accents, current) { dialog, which ->
                    val pick = when (which) {
                        1 -> LauncherPrefs.ACCENT_AMBER
                        2 -> LauncherPrefs.ACCENT_EMERALD
                        3 -> LauncherPrefs.ACCENT_CRIMSON
                        4 -> LauncherPrefs.ACCENT_GOLD
                        else -> LauncherPrefs.ACCENT_CYAN
                    }
                    LauncherPrefs.setAccent(this, pick)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.font_title)) { showFontDialog() }
        actionButton(getString(R.string.grid_title)) {
            val cols = arrayOf(getString(R.string.grid_4), getString(R.string.grid_5))
            val current = if (LauncherPrefs.getGridCols(this) == 5) 1 else 0
            DialogHelper.builder(this)
                .setTitle(getString(R.string.grid_title))
                .setSingleChoiceItems(cols, current) { dialog, which ->
                    LauncherPrefs.setGridCols(this, if (which == 1) 5 else 4)
                    dialog.dismiss()
                    loadApps()
                }
                .show()
        }
        actionButton(getString(R.string.icon_size_title)) {
            val sizes = arrayOf("48dp", "56dp", "64dp")
            val current = when (LauncherPrefs.getIconSizeDp(this)) {
                56 -> 1
                64 -> 2
                else -> 0
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.icon_size_title))
                .setSingleChoiceItems(sizes, current) { dialog, which ->
                    LauncherPrefs.setIconSizeDp(this, when (which) { 1 -> 56; 2 -> 64; else -> 48 })
                    dialog.dismiss()
                    loadApps()
                }
                .show()
        }
        actionButton(
            if (LauncherPrefs.labelsOn(this)) getString(R.string.labels_on) else getString(R.string.labels_off)
        ) {
            LauncherPrefs.setLabelsOn(this, !LauncherPrefs.labelsOn(this))
            loadApps()
            Toast.makeText(
                this,
                if (LauncherPrefs.labelsOn(this)) getString(R.string.labels_on) else getString(R.string.labels_off),
                Toast.LENGTH_SHORT
            ).show()
        }
        actionButton(getString(R.string.unhide_apps_title)) { showUnhideDialog() }
        actionButton(
            if (LauncherPrefs.badgesOn(this)) getString(R.string.badges_on) else getString(R.string.badges_off)
        ) {
            val next = !LauncherPrefs.badgesOn(this)
            LauncherPrefs.setBadgesOn(this, next)
            if (next) {
                val enabled = android.provider.Settings.Secure.getString(
                    contentResolver, "enabled_notification_listeners"
                )?.contains(packageName) == true
                if (!enabled) {
                    Toast.makeText(this, R.string.badges_need_access, Toast.LENGTH_LONG).show()
                }
            }
            loadApps()
        }
        actionButton(
            if (LauncherPrefs.doubleTapLockOn(this)) getString(R.string.double_tap_lock_on) else getString(R.string.double_tap_lock_off)
        ) {
            LauncherPrefs.setDoubleTapLockOn(this, !LauncherPrefs.doubleTapLockOn(this))
            Toast.makeText(
                this,
                if (LauncherPrefs.doubleTapLockOn(this)) getString(R.string.double_tap_lock_on) else getString(R.string.double_tap_lock_off),
                Toast.LENGTH_SHORT
            ).show()
        }
        actionButton(getString(R.string.wallpaper_title)) { showWallpaperDialog() }
        actionButton(getString(R.string.live_wallpaper_title)) { openLiveWallpaperPicker() }
        val dialog = DialogHelper.builder(this)
            .setTitle(getString(R.string.launcher_settings_title))
            .setView(layout)
            .setNegativeButton("Band karein", null)
            .create()
        dialog.show()
        DialogHelper.darkWindow(dialog)
    }

    /** Reactor settings (Stage 3 Step 1): rang, size, pulse rings, raftaar.
     *  Setting save hote hi activity recreate hoti hai, taake home, HUD
     *  aur wallpaper teeno par lag jaye. */
    private fun showReactorSettingsDialog() {
        val layout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
        }
        fun actionButton(text: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                this.text = text
                setBackgroundColor(ContextCompat.getColor(this@LauncherActivity, R.color.jarvis_panel))
                setTextColor(ContextCompat.getColor(this@LauncherActivity, R.color.jarvis_text))
                setOnClickListener { onClick() }
                layout.addView(this)
            }
        }
        actionButton(getString(R.string.reactor_color)) {
            val colors = arrayOf(
                getString(R.string.reactor_color_cyan),
                getString(R.string.reactor_color_amber),
                getString(R.string.reactor_color_green),
                getString(R.string.reactor_color_gold)
            )
            val current = when (ReactorSettings.getAccent(this)) {
                ReactorSettings.ACCENT_AMBER -> 1
                ReactorSettings.ACCENT_GREEN -> 2
                ReactorSettings.ACCENT_GOLD -> 3
                else -> 0
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.reactor_color))
                .setSingleChoiceItems(colors, current) { dialog, which ->
                    val pick = when (which) {
                        1 -> ReactorSettings.ACCENT_AMBER
                        2 -> ReactorSettings.ACCENT_GREEN
                        3 -> ReactorSettings.ACCENT_GOLD
                        else -> ReactorSettings.ACCENT_CYAN
                    }
                    ReactorSettings.setAccent(this, pick)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.reactor_size)) {
            val sizes = arrayOf(
                getString(R.string.reactor_size_small),
                getString(R.string.reactor_size_normal),
                getString(R.string.reactor_size_large)
            )
            val current = when (ReactorSettings.getSize(this)) {
                ReactorSettings.SIZE_SMALL -> 0
                ReactorSettings.SIZE_LARGE -> 2
                else -> 1
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.reactor_size))
                .setSingleChoiceItems(sizes, current) { dialog, which ->
                    val pick = when (which) {
                        0 -> ReactorSettings.SIZE_SMALL
                        2 -> ReactorSettings.SIZE_LARGE
                        else -> ReactorSettings.SIZE_NORMAL
                    }
                    ReactorSettings.setSize(this, pick)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.reactor_pulse_rings)) {
            val counts = arrayOf("1", "2", "3")
            val current = ReactorSettings.getPulseRings(this) - 1
            DialogHelper.builder(this)
                .setTitle(getString(R.string.reactor_pulse_rings))
                .setSingleChoiceItems(counts, current) { dialog, which ->
                    ReactorSettings.setPulseRings(this, which + 1)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        actionButton(getString(R.string.reactor_pulse_speed)) {
            val speeds = arrayOf(
                getString(R.string.reactor_speed_slow),
                getString(R.string.reactor_speed_normal),
                getString(R.string.reactor_speed_fast)
            )
            val current = when (ReactorSettings.getPulseSpeed(this)) {
                ReactorSettings.SPEED_SLOW -> 0
                ReactorSettings.SPEED_FAST -> 2
                else -> 1
            }
            DialogHelper.builder(this)
                .setTitle(getString(R.string.reactor_pulse_speed))
                .setSingleChoiceItems(speeds, current) { dialog, which ->
                    val pick = when (which) {
                        0 -> ReactorSettings.SPEED_SLOW
                        2 -> ReactorSettings.SPEED_FAST
                        else -> ReactorSettings.SPEED_NORMAL
                    }
                    ReactorSettings.setPulseSpeed(this, pick)
                    dialog.dismiss()
                    recreate()
                }
                .show()
        }
        val dialog = DialogHelper.builder(this)
            .setTitle(getString(R.string.reactor_settings_title))
            .setView(layout)
            .setNegativeButton("Band karein", null)
            .create()
        dialog.show()
        DialogHelper.darkWindow(dialog)
    }

    /** Icon pack chunein (ADW standard) ya Play Store se pack lo. */
    private fun showIconPackDialog() {
        val packs = IconPackManager.installedPacks(this)
        val names = mutableListOf<String>()
        names.add(getString(R.string.icon_pack_none))
        names.addAll(packs.map { it.label })
        names.add(getString(R.string.icon_pack_get))
        DialogHelper.builder(this)
            .setTitle(getString(R.string.icon_pack_title))
            .setItems(names.toTypedArray()) { dialog, which ->
                when {
                    which == 0 -> {
                        LauncherPrefs.setIconPack(this, "")
                        iconPackMapping = emptyMap()
                        iconPackPkg = ""
                        loadApps()
                        Toast.makeText(this, R.string.icon_pack_none, Toast.LENGTH_SHORT).show()
                    }
                    which == names.size - 1 -> {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/search?q=icon%20pack&c=apps")
                            )
                        )
                    }
                    else -> {
                        val pack = packs[which - 1]
                        LauncherPrefs.setIconPack(this, pack.packageName)
                        iconPackMapping = IconPackManager.loadMapping(this, pack.packageName)
                        iconPackPkg = pack.packageName
                        loadApps()
                        Toast.makeText(this, getString(R.string.icon_pack_applied, pack.label), Toast.LENGTH_SHORT).show()
                    }
                }
                dialog.dismiss()
            }
            .show()
    }

    /** Chhupi hui apps wapas lao. */
    private fun showUnhideDialog() {
        val hidden = LauncherPrefs.hiddenApps(this).toList()
        if (hidden.isEmpty()) {
            Toast.makeText(this, "Koi app chhupi hui nahi hai", Toast.LENGTH_SHORT).show()
            return
        }
        val pm = packageManager
        val labels = hidden.map { pkg ->
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                pkg
            }
        }.toTypedArray()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.unhide_apps_title))
            .setItems(labels) { dialog, which ->
                LauncherPrefs.unhideApp(this, hidden[which])
                Toast.makeText(this, getString(R.string.app_unhidden, labels[which]), Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                loadApps()
            }
            .show()
    }

    /** Static wallpaper gallery: pehle wallpaper, phir home/lock/dono. */
    private fun showWallpaperDialog() {
        val options = WallpaperStore.OPTIONS
        val names = options.map { it.label }.toTypedArray()
        val current = options.indexOfFirst { it.id == LauncherPrefs.getWallpaperChoice(this) }
            .coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.wallpaper_gallery_title))
            .setSingleChoiceItems(names, current) { dialog, which ->
                dialog.dismiss()
                showWallpaperTargetDialog(options[which])
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    private fun showWallpaperTargetDialog(opt: WallpaperStore.WallpaperOption) {
        val targets = arrayOf(
            getString(R.string.wallpaper_home),
            getString(R.string.wallpaper_lock),
            getString(R.string.wallpaper_both)
        )
        DialogHelper.builder(this)
            .setTitle(opt.label)
            .setItems(targets) { dialog, which ->
                val target = when (which) {
                    0 -> "home"
                    1 -> "lock"
                    else -> "both"
                }
                LauncherPrefs.setWallpaperChoice(this, opt.id)
                LauncherPrefs.setWallpaperTarget(this, target)
                val ok = WallpaperStore.applySystemWallpaper(this, opt.resId, target)
                applyLauncherBackground()
                Toast.makeText(
                    this,
                    if (ok) getString(R.string.wallpaper_set) else "Wallpaper nahi lag saka",
                    Toast.LENGTH_SHORT
                ).show()
                dialog.dismiss()
            }
            .show()
    }

    /** Live wallpaper: system picker khulta hai, user confirm kare to lagta hai. */
    private fun openLiveWallpaperPicker() {
        try {
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this@LauncherActivity, RaeesWallpaperService::class.java)
                )
            }
            startActivity(intent)
            Toast.makeText(this, R.string.live_wallpaper_note, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Live wallpaper picker nahi khul saka", Toast.LENGTH_SHORT).show()
        }
    }
}
