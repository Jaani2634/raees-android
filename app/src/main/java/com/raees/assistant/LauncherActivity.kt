package com.raees.assistant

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
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.graphics.Typeface
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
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
    private lateinit var appAdapter: AppAdapter
    private lateinit var recentAdapter: RecentAdapter
    private var weatherLoaded = false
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
        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // LOCKED BRANDING: kabhi change nahi hoti.
        Branding.applyTo(binding.brandText)
        // v0.1.7 fix round 2: chuna hua font section labels par bhi lagao,
        // taake font picker ka asar dikhe (pehle sirf brand par Orbitron
        // tha, aur applyTo kahin call hi nahi hota tha).
        FontHelper.applyTo(binding.homeAppsTitle)
        FontHelper.applyTo(binding.recentTitle)
        FontHelper.applyTo(binding.foldersTitle)
        FontHelper.applyTo(binding.drawerTitle)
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
        setupTiles()
        setupDrawer()
        setupFolders()
        setupWidgets()
        // Step 2 (v0.1.9): Hybrid redesign + NEWS hub wiring.
        setupStep2()
        // Step 6 (v0.1.9, Section 11.5): simple home — 3 bare button.
        setupStep6()
        // v0.1.7: bundled packs (Vosk + Piper) background mein tayyar karo,
        // launcher home screen hai, is liye yahan bhi.
        BundledPacks.prepareAllInBackground(this)

        binding.btnOpenRaees.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        binding.btnSetDefaultLauncher.setOnClickListener { requestDefaultLauncher() }
        // Stage 3 Step 1: orbital ring — core tap par assistant, app tap par app.
        binding.orbitalRing.onCoreTap = {
            Log.d("RaeesCoreTap", "core tap: MainActivity auto_listen=true khol raha hun")
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        binding.orbitalRing.onAppTap = { app -> launchApp(app) }
        // Stage 3 Step 1: strip — mosam par tap par detail, battery par tap par setting.
        binding.homeStrip.onWeatherClick = { showWeatherDetailDialog() }
        binding.homeStrip.onBatteryClick = {
            startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        binding.btnLauncherSettings.setOnClickListener { showLauncherSettingsDialog() }
        binding.btnAddWidget.setOnClickListener {
            widgetPickLauncher.launch(widgetHelper.pickWidget())
        }
        binding.btnNewFolder.setOnClickListener { showNewFolderDialog() }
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
        maybeAskDefaultLauncher()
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
        // v0.1.7 fix round 2: notification aate hi badge dikhe, onResume
        // ka wait na karna pare (pehle grid sirf onResume par banta tha).
        NotificationStore.addChangeListener(badgeRefreshListener)
        applyLauncherBackground()
        loadApps()
        loadRecent()
        loadFolders()
        updateStatusLine()
        loadWeather()
    }

    override fun onPause() {
        super.onPause()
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

    private fun setupTiles() {
        val tiles = listOf(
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
        val inflater = LayoutInflater.from(this)
        tiles.forEachIndexed { index, (label, action) ->
            val tv = inflater.inflate(R.layout.item_tile, binding.tileGrid, false) as TextView
            tv.text = label
            FontHelper.applyTo(tv)
            tv.setOnClickListener {
                HapticHelper.tap(tv)
                action()
            }
            val row = index / 3
            val col = index % 3
            val params = GridLayout.LayoutParams(
                GridLayout.spec(row), GridLayout.spec(col, 1f)
            ).apply { width = 0 }
            tv.layoutParams = params
            binding.tileGrid.addView(tv)
        }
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

    /** Step 6 (v0.1.9, Section 11.5): simple home — mic ke neeche
     * sirf 3 bare button: Mic (bolo), Chat (likh kar poochho),
     * Settings (aik tap theme aur keys). */
    private fun setupStep6() {
        binding.btnHomeMic.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        binding.btnHomeChat.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        binding.btnHomeSettings.setOnClickListener { showLauncherSettingsDialog() }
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
                background = if (selected) {
                    HybridTheme.glassPanel(this@LauncherActivity, HybridTheme.GOLD)
                } else {
                    HybridTheme.glassPanel(this@LauncherActivity, HybridTheme.CYAN)
                }
                setTextColor(if (selected) HybridTheme.GOLD else HybridTheme.CYAN)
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
     * Pehli dafa launcher khule aur default na ho to aik dafa clear dialog:
     * steps batao aur button se requestDefaultLauncher chalao.
     */
    private fun maybeAskDefaultLauncher() {
        if (isDefaultLauncher()) return
        if (widgetPrefs().getBoolean("default_launcher_asked", false)) return
        widgetPrefs().edit().putBoolean("default_launcher_asked", true).apply()
        DialogHelper.builder(this)
            .setTitle(getString(R.string.default_launcher_title))
            .setMessage(getString(R.string.default_launcher_steps))
            .setPositiveButton(getString(R.string.btn_set_default_launcher)) { _, _ ->
                requestDefaultLauncher()
            }
            .setNegativeButton("Baad mein", null)
            .show()
    }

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

    private fun setupDrawer() {
        appAdapter = AppAdapter(emptyList())
        binding.appList.layoutManager = LinearLayoutManager(this)
        binding.appList.adapter = appAdapter

        recentAdapter = RecentAdapter(emptyList())
        binding.recentList.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recentList.adapter = recentAdapter

        binding.searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                appAdapter.filter(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) {}
        })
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
                appAdapter.update(apps)
                setupHomePages(apps)
                // Stage 3 Step 1: ring par pehli 12 apps.
                binding.orbitalRing.setApps(apps)
            }
        }.start()
    }

    /** Homepage: SAARI apps, pages mein, normal mobile ki tarah.
     *  Har page par cols x 3 apps (grid setting se), swipe se page
     *  badlo, neeche dots, page badalte waqt zoom+fade transition.
     *  "Quick apps" (sirf pehli 12) khatam — baqi apps bhi home par hain.
     *  Drawer (neeche appList + search) wesa hi hai. */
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

    private fun loadRecent() {
        val pkgs = FolderStore.getRecent(this)
        val pm = packageManager
        val recent = pkgs.mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                AppInfo(
                    pm.getApplicationLabel(info).toString(),
                    pkg,
                    pm.getApplicationIcon(info)
                )
            } catch (e: Exception) {
                null
            }
        }
        recentAdapter.update(recent)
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
        loadRecent()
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

    private fun setupFolders() {
        binding.btnNewFolder.setOnClickListener { showNewFolderDialog() }
    }

    private fun loadFolders() {
        binding.folderRow.removeAllViews()
        val folders = FolderStore.getFolders(this)
        for (folder in folders) {
            val btn = Button(this).apply {
                text = "${folder.name} (${folder.apps.size})"
                FontHelper.applyTo(this)
                setOnClickListener { showFolderContents(folder) }
                setOnLongClickListener {
                    DialogHelper.builder(this@LauncherActivity)
                        .setTitle(getString(R.string.action_delete_folder))
                        .setMessage(folder.name)
                        .setPositiveButton("Delete karein") { _, _ ->
                            FolderStore.deleteFolder(this@LauncherActivity, folder.name)
                            loadFolders()
                        }
                        .setNegativeButton("Radd karein", null)
                        .show()
                    true
                }
            }
            binding.folderRow.addView(btn)
        }
    }

    private fun showNewFolderDialog() {
        val input = EditText(this).apply { hint = getString(R.string.folder_name_hint) }
        DialogHelper.builder(this)
            .setTitle(getString(R.string.btn_new_folder))
            .setView(input)
            .setPositiveButton("Banao") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    FolderStore.createFolder(this, name)
                    loadFolders()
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
                loadFolders()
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
                loadFolders()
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

    // ---------------- Adapters ----------------

    inner class AppAdapter(private var apps: List<AppInfo>) :
        RecyclerView.Adapter<AppAdapter.Holder>() {

        private var filtered: List<AppInfo> = apps

        fun update(newApps: List<AppInfo>) {
            apps = newApps
            filtered = newApps
            notifyDataSetChanged()
        }

        fun filter(query: String) {
            filtered = if (query.isBlank()) apps
            else apps.filter { it.label.lowercase().contains(query.lowercase()) }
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
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = filtered[position]
            bindAppCell(holder.icon, holder.name, holder.badge, holder.itemView, app)
        }

        override fun getItemCount(): Int = filtered.size
    }

    inner class RecentAdapter(private var apps: List<AppInfo>) :
        RecyclerView.Adapter<RecentAdapter.Holder>() {

        fun update(newApps: List<AppInfo>) {
            apps = newApps
            notifyDataSetChanged()
        }

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.appIcon)
            val name: TextView = view.findViewById(R.id.appName)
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
            val app = apps[position]
            val sizePx = (48 * holder.itemView.resources.displayMetrics.density).toInt()
            holder.icon.setImageDrawable(IconHelper.processIcon(holder.itemView.context, app.icon, sizePx))
            holder.name.text = app.label
            FontHelper.applyTo(holder.name)
            holder.itemView.setOnClickListener { launchApp(app) }
        }

        override fun getItemCount(): Int = apps.size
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
        actionButton(getString(R.string.font_title)) {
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
