package com.raees.assistant

import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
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
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.raees.assistant.databinding.ActivityLauncherBinding
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    data class AppInfo(val label: String, val packageName: String, val icon: Drawable)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // LOCKED BRANDING: kabhi change nahi hoti.
        Branding.applyTo(binding.brandText)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.launcherRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Launcher background: apni dark HUD photo, taake launcher hamesha
        // mockup jaisa lage, chahe system wallpaper kuch bhi ho.
        try {
            binding.launcherRoot.background =
                androidx.core.content.ContextCompat.getDrawable(this, R.drawable.launcher_bg)
        } catch (e: Exception) {
            // Drawable na mile to dark background rehta hai.
        }

        widgetHelper = WidgetHelper(this)
        setupTiles()
        setupDrawer()
        setupFolders()
        setupWidgets()

        binding.btnOpenRaees.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        binding.btnSetDefaultLauncher.setOnClickListener { requestDefaultLauncher() }
        binding.btnAddWidget.setOnClickListener {
            widgetPickLauncher.launch(widgetHelper.pickWidget())
        }
        binding.btnNewFolder.setOnClickListener { showNewFolderDialog() }
        binding.launcherReactor.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        binding.launcherMic.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("auto_listen", true))
        }
        updateDate()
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
        loadApps()
        loadRecent()
        loadFolders()
        updateDate()
        updateStatusLine()
        loadWeather()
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

    private fun updateDate() {
        val fmt = SimpleDateFormat(getString(R.string.date_format), Locale.getDefault())
        binding.launcherDate.text = fmt.format(Date())
    }

    /** Mausam (Rahim Yar Khan, Open-Meteo, koi key nahi). Offline ho to wahi likho. */
    private fun loadWeather() {
        if (weatherLoaded) return
        Thread {
            val w = OfflineUtils.weatherNow(this)
            runOnUiThread {
                if (w != null) {
                    binding.launcherWeather.text = w.text
                    binding.launcherWeatherIcon.setImageResource(weatherIconFor(w.code))
                    binding.launcherWeatherIcon.visibility = View.VISIBLE
                    weatherLoaded = true
                } else {
                    binding.launcherWeather.text = getString(R.string.launcher_weather_fail)
                }
            }
        }.start()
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
            getString(R.string.tile_call) to { startActivity(Intent(Intent.ACTION_DIAL)) },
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
            getString(R.string.tile_notify) to { openNotificationShade() }
        )
        val inflater = LayoutInflater.from(this)
        tiles.forEachIndexed { index, (label, action) ->
            val tv = inflater.inflate(R.layout.item_tile, binding.tileGrid, false) as TextView
            tv.text = label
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
            val apps = infos.map {
                AppInfo(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    it.loadIcon(pm)
                )
            }.sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps = apps
                appAdapter.update(apps)
                showAppGrid(apps)
            }
        }.start()
    }

    /** Mockup jaisa 4-column app grid: pehli 12 apps, icon upar naam neeche. */
    private fun showAppGrid(apps: List<AppInfo>) {
        binding.appGrid.removeAllViews()
        val shown = apps.take(12)
        val inflater = LayoutInflater.from(this)
        shown.forEachIndexed { index, app ->
            val cell = inflater.inflate(R.layout.item_app_grid, binding.appGrid, false) as ViewGroup
            val icon = cell.findViewById<ImageView>(R.id.appIcon)
            val name = cell.findViewById<TextView>(R.id.appName)
            val sizePx = (48 * resources.displayMetrics.density).toInt()
            icon.setImageDrawable(IconHelper.processIcon(this, app.icon, sizePx))
            name.text = app.label
            cell.setOnClickListener {
                HapticHelper.tap(cell)
                launchApp(app)
            }
            cell.setOnLongClickListener {
                HapticHelper.longPress(cell)
                showAppActions(app)
                true
            }
            val row = index / 4
            val col = index % 4
            val params = GridLayout.LayoutParams(
                GridLayout.spec(row), GridLayout.spec(col, 1f)
            ).apply { width = 0 }
            cell.layoutParams = params
            binding.appGrid.addView(cell)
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
        FolderStore.recordRecent(this, app.packageName)
        loadRecent()
    }

    private fun showAppActions(app: AppInfo) {
        val options = arrayOf(
            getString(R.string.action_open),
            getString(R.string.action_folder),
            getString(R.string.action_uninstall),
            getString(R.string.action_info)
        )
        DialogHelper.builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchApp(app)
                    1 -> showAddToFolderDialog(app)
                    2 -> {
                        val intent = Intent(
                            Intent.ACTION_DELETE,
                            Uri.parse("package:${app.packageName}")
                        )
                        startActivity(intent)
                    }
                    3 -> {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.packageName}")
                        )
                        startActivity(intent)
                    }
                }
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
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        view.minimumHeight = 160
        binding.widgetContainer.addView(view)
        saveWidgetId(widgetId)
        Toast.makeText(this, R.string.widget_added, Toast.LENGTH_SHORT).show()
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
                view.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                view.minimumHeight = 160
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
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = filtered[position]
            val sizePx = (56 * holder.itemView.resources.displayMetrics.density).toInt()
            holder.icon.setImageDrawable(IconHelper.processIcon(holder.itemView.context, app.icon, sizePx))
            holder.name.text = app.label
            holder.itemView.setOnClickListener {
                HapticHelper.tap(holder.itemView)
                launchApp(app)
            }
            holder.itemView.setOnLongClickListener {
                HapticHelper.longPress(holder.itemView)
                showAppActions(app)
                true
            }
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
            holder.itemView.setOnClickListener { launchApp(app) }
        }

        override fun getItemCount(): Int = apps.size
    }
}
