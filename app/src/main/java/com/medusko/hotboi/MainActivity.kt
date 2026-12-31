package com.medusko.hotboi

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.medusko.hotboi.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences
    private lateinit var assetLoader: WebViewAssetLoader
    private val refreshHandler = Handler(Looper.getMainLooper())
    private var isPageLoaded = false
    private var loadedCacheKey: String? = null
    private var hasPromptedPingMismatch = false
    private var hasPerformedInitialRefresh = false
    private var isShowingFirstLaunchDialog = false
    private var lastWebSafeBottomCssPx = 0
    private var lastWebSafeLeftCssPx = 0
    private var lastWebSafeRightCssPx = 0

    companion object {
        private const val ASSET_ORIGIN = "https://appassets.androidplatform.net"
        private const val LOCAL_DASHBOARD_URL = "$ASSET_ORIGIN/assets/dashboard.html"
        private const val AUTO_REFRESH_INTERVAL_MS = 60_000L
        private const val DEMO_AUTO_REFRESH_INTERVAL_MS = 5_000L
        private const val KEY_FIRST_LAUNCH = "first_launch_done"
    }

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                Toast.makeText(this, "Push notifications enabled", Toast.LENGTH_SHORT).show()
            }
        }

    private fun currentAutoRefreshIntervalMs(): Long {
        val mode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH
        return if (mode == SshCollector.MODE_DEMO) DEMO_AUTO_REFRESH_INTERVAL_MS else AUTO_REFRESH_INTERVAL_MS
    }

    private fun restartForegroundAutoRefresh() {
        refreshHandler.removeCallbacks(autoRefreshRunnable)
        refreshHandler.postDelayed(autoRefreshRunnable, currentAutoRefreshIntervalMs())
    }

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isScreenActive = powerManager?.isInteractive ?: true
            if (isScreenActive) {
                triggerDataRefresh(isSilent = true)
            }
            refreshHandler.postDelayed(this, currentAutoRefreshIntervalMs())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(SshCollector.PREFS_NAME, Context.MODE_PRIVATE)
        applyEdgeToEdgeSystemBars()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        if (prefs.getString(SshCollector.KEY_DEVICE_NAME, null) == "UniFi Cloud Gateway Fiber (White Bean)") {
            prefs.edit { putString(SshCollector.KEY_DEVICE_NAME, SshCollector.DEFAULT_DEVICE_NAME) }
        }

        checkAndRequestNotificationPermission()
        setupWindowInsets()
        setupBackNavigation()
        setupWebView()
        setupListeners()
        applyNativeThemeColors()
        updateStatusBadgeForMode()
        setupAds()

        binding.webView.loadUrl(LOCAL_DASHBOARD_URL)

        if (!prefs.getBoolean(KEY_FIRST_LAUNCH, false)) {
            isShowingFirstLaunchDialog = true
            prefs.edit { putBoolean(KEY_FIRST_LAUNCH, true) }
            showSettingsDialog(isFirstLaunch = true)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyNativeThemeColors()
        updateWebViewDisplayPreferences()
    }

    private fun checkAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun applyEdgeToEdgeSystemBars() {
        val isNight = isNightModeActive()
        val barStyle = if (isNight) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }
    }

    private fun pushSafeAreaInsetsToWebView() {
        if (!isPageLoaded || isFinishing || isDestroyed) return
        val msg = JSONObject().apply {
            put("type", "insets")
            put("bottom", lastWebSafeBottomCssPx)
            put("left", lastWebSafeLeftCssPx)
            put("right", lastWebSafeRightCssPx)
        }.toString()
        postJsonMessageToWebView(
            msg,
            "window.applySafeAreaInsets && window.applySafeAreaInsets($lastWebSafeBottomCssPx, $lastWebSafeLeftCssPx, $lastWebSafeRightCssPx);"
        )
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { _, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )

            binding.topBar.updatePadding(
                top = safeInsets.top + dpToPx(8),
                bottom = dpToPx(8),
                left = safeInsets.left + dpToPx(12),
                right = safeInsets.right + dpToPx(12)
            )
            binding.adContainer.updatePadding(
                left = safeInsets.left,
                right = safeInsets.right,
                bottom = safeInsets.bottom
            )

            val density = resources.displayMetrics.density.coerceAtLeast(1f)
            val adAbsorbsBottom = binding.adContainer.visibility == View.VISIBLE
            val webBottomPx = if (adAbsorbsBottom) 0 else (safeInsets.bottom / density).toInt()
            val webLeftPx = (safeInsets.left / density).toInt()
            val webRightPx = (safeInsets.right / density).toInt()
            if (
                webBottomPx != lastWebSafeBottomCssPx ||
                webLeftPx != lastWebSafeLeftCssPx ||
                webRightPx != lastWebSafeRightCssPx
            ) {
                lastWebSafeBottomCssPx = webBottomPx
                lastWebSafeLeftCssPx = webLeftPx
                lastWebSafeRightCssPx = webRightPx
                pushSafeAreaInsetsToWebView()
            }
            insets
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    /**
     * Configures hardened Android WebView served over virtual HTTPS [WebViewAssetLoader] origin.
     * Blocks all file://, content://, mixed-content, and external network requests inside the WebView.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = binding.webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT

        binding.webView.setBackgroundColor(Color.TRANSPARENT)

        binding.webView.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                if (BuildConfig.DEBUG) {
                    Log.d("HotBoiJS", "${consoleMessage?.message()} -- line ${consoleMessage?.lineNumber()}")
                }
                return true
            }
        }

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url ?: return null
                val intercepted = assetLoader.shouldInterceptRequest(url)
                if (intercepted != null) return intercepted
                // Block all external network fetches inside the dashboard WebView
                return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return true
                return url.host != "appassets.androidplatform.net"
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isPageLoaded = true
                loadedCacheKey = null
                binding.swipeRefresh.isRefreshing = false
                binding.progressBar.visibility = View.GONE

                pushSafeAreaInsetsToWebView()
                injectTelemetryIntoWebView()

                if (!hasPerformedInitialRefresh && !isShowingFirstLaunchDialog) {
                    hasPerformedInitialRefresh = true
                    triggerDataRefresh(isSilent = true)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    binding.swipeRefresh.isRefreshing = false
                    binding.progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun postJsonMessageToWebView(jsonPayload: String, fallbackJsCall: String) {
        if (!isPageLoaded || isFinishing || isDestroyed) return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.POST_WEB_MESSAGE)) {
            WebViewCompat.postWebMessage(
                binding.webView,
                WebMessageCompat(jsonPayload),
                Uri.parse(ASSET_ORIGIN)
            )
        } else {
            binding.webView.evaluateJavascript(fallbackJsCall, null)
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun createRoundedDrawable(
        fillColor: Int,
        cornerRadiusPx: Float,
        strokeWidthPx: Int = 0,
        strokeColor: Int = Color.TRANSPARENT
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusPx
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

    private fun getResolvedTheme(): String {
        val themeMode = prefs.getString(SshCollector.KEY_THEME_MODE, SshCollector.THEME_SYSTEM)
        val nightFlags = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isSystemNight = nightFlags == Configuration.UI_MODE_NIGHT_YES
        return SshCollector.resolveEffectiveTheme(themeMode, isSystemNight)
    }

    private fun isNightModeActive(): Boolean {
        return getResolvedTheme() != SshCollector.THEME_LIGHT
    }

    private fun isOledModeActive(): Boolean {
        return getResolvedTheme() == SshCollector.THEME_OLED
    }

    private data class ThemeColors(
        val bgMain: Int,
        val bgDark: Int,
        val cardBg: Int,
        val cardBorder: Int,
        val brandBlue: Int,
        val cobaltBlue: Int,
        val cyan: Int,
        val green: Int,
        val amber: Int,
        val alertRed: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val textMuted: Int
    )

    private fun getActiveThemeColors(): ThemeColors {
        return when (getResolvedTheme()) {
            SshCollector.THEME_OLED -> ThemeColors(
                bgMain = Color.parseColor("#000000"),
                bgDark = Color.parseColor("#0D1016"),
                cardBg = Color.parseColor("#000000"),
                cardBorder = Color.parseColor("#384152"),
                brandBlue = Color.parseColor("#60A5FA"),
                cobaltBlue = Color.parseColor("#2E6BD9"),
                cyan = Color.parseColor("#60A5FA"),
                green = Color.parseColor("#34D399"),
                amber = Color.parseColor("#FBBF24"),
                alertRed = Color.parseColor("#FF5252"),
                textPrimary = Color.parseColor("#F1F3F8"),
                textSecondary = Color.parseColor("#B8C2D4"),
                textMuted = Color.parseColor("#8B95A5")
            )
            SshCollector.THEME_DARK -> ThemeColors(
                bgMain = Color.parseColor("#101216"),
                bgDark = Color.parseColor("#222631"),
                cardBg = Color.parseColor("#191C23"),
                cardBorder = Color.parseColor("#2E3342"),
                brandBlue = Color.parseColor("#60A5FA"),
                cobaltBlue = Color.parseColor("#2E6BD9"),
                cyan = Color.parseColor("#60A5FA"),
                green = Color.parseColor("#34D399"),
                amber = Color.parseColor("#FBBF24"),
                alertRed = Color.parseColor("#FF5252"),
                textPrimary = Color.parseColor("#F1F3F8"),
                textSecondary = Color.parseColor("#B8C2D4"),
                textMuted = Color.parseColor("#8B95A5")
            )
            else -> ThemeColors(
                bgMain = Color.parseColor("#F6F1E8"),
                bgDark = Color.parseColor("#ECE5D9"),
                cardBg = Color.parseColor("#FFFDF9"),
                cardBorder = Color.parseColor("#DCD4C6"),
                brandBlue = Color.parseColor("#2E6BD9"),
                cobaltBlue = Color.parseColor("#2E6BD9"),
                cyan = Color.parseColor("#2E6BD9"),
                green = Color.parseColor("#065F46"),
                amber = Color.parseColor("#B45309"),
                alertRed = Color.parseColor("#DC2626"),
                textPrimary = Color.parseColor("#1E1A16"),
                textSecondary = Color.parseColor("#6B6358"),
                textMuted = Color.parseColor("#948B7D")
            )
        }
    }

    private fun computeSafeDialogDimensions(
        widthFraction: Float,
        maxHeightFraction: Float? = null
    ): Pair<Int, Int> {
        val (usableWidth, usableHeight) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val sysInsets = metrics.windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
            )
            val w = (metrics.bounds.width() - sysInsets.left - sysInsets.right).coerceAtLeast(dpToPx(280))
            val h = (metrics.bounds.height() - sysInsets.top - sysInsets.bottom).coerceAtLeast(dpToPx(240))
            Pair(w, h)
        } else {
            Pair(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        }
        val targetWidth = (usableWidth * widthFraction).toInt()
        val targetHeight = if (maxHeightFraction != null) {
            (usableHeight * maxHeightFraction).toInt()
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        return Pair(targetWidth, targetHeight)
    }

    private fun applyNativeThemeColors() {
        val isOled = isOledModeActive()
        val tc = getActiveThemeColors()
        val density = resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val pillFill = if (isOled) tc.bgDark else tc.cardBg

        applyEdgeToEdgeSystemBars()
        window.setBackgroundDrawable(ColorDrawable(tc.bgMain))

        binding.rootLayout.setBackgroundColor(tc.bgMain)
        binding.topBar.setBackgroundColor(tc.bgMain)
        binding.adContainer.setBackgroundColor(tc.bgMain)
        binding.divider.setBackgroundColor(tc.cardBorder)
        binding.topBarDivider.setBackgroundColor(tc.cardBorder)

        binding.swipeRefresh.setColorSchemeColors(tc.brandBlue)
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(pillFill)

        binding.tvAppTitle.setTextColor(tc.textPrimary)
        binding.btnUnitToggle.setTextColor(tc.brandBlue)

        val pills = listOf(
            binding.tvStatus,
            binding.btnUnitToggle,
            binding.btnErrorLog,
            binding.btnAbout,
            binding.btnThemeToggle,
            binding.btnRefresh,
            binding.btnSettings
        )
        for (pill in pills) {
            pill.background = createRoundedDrawable(
                fillColor = pillFill,
                cornerRadiusPx = 12f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
        }

        binding.ivAboutIcon.setColorFilter(tc.textPrimary)
        binding.ivRefreshIcon.setColorFilter(tc.textPrimary)
        binding.ivSettingsIcon.setColorFilter(tc.textPrimary)

        updateThemeIcon()
        updateStatusBadgeForMode()
    }

    private fun updateThemeIcon() {
        val tc = getActiveThemeColors()
        when (getResolvedTheme()) {
            SshCollector.THEME_OLED -> {
                binding.ivThemeIcon.setImageResource(R.drawable.ic_oled_mode)
                binding.ivThemeIcon.setColorFilter(tc.brandBlue)
            }
            SshCollector.THEME_DARK -> {
                binding.ivThemeIcon.setImageResource(R.drawable.ic_dark_mode)
                binding.ivThemeIcon.setColorFilter(tc.textPrimary)
            }
            else -> {
                binding.ivThemeIcon.setImageResource(R.drawable.ic_light_mode)
                binding.ivThemeIcon.setColorFilter(tc.textPrimary)
            }
        }
    }

    private fun toggleTheme() {
        val currentPref = prefs.getString(SshCollector.KEY_THEME_MODE, SshCollector.THEME_SYSTEM)
        val nightFlags = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isSystemNight = nightFlags == Configuration.UI_MODE_NIGHT_YES
        val newTheme = SshCollector.nextQuickToggleTheme(currentPref, isSystemNight)
        prefs.edit { putString(SshCollector.KEY_THEME_MODE, newTheme) }

        when (newTheme) {
            SshCollector.THEME_LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            SshCollector.THEME_DARK, SshCollector.THEME_OLED -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        }
        applyNativeThemeColors()
        updateWebViewDisplayPreferences()
        HotBoiWidgetProvider.updateAllWidgets(this)
        val label = when (newTheme) {
            SshCollector.THEME_OLED -> "Dark OLED Mode activated"
            SshCollector.THEME_DARK -> "Dark Mode activated"
            else -> "Light Mode activated"
        }
        Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
    }

    private fun updateUnitButtonLabel() {
        val current = prefs.getString(SshCollector.KEY_TEMP_UNIT, SshCollector.UNIT_CELSIUS) ?: SshCollector.UNIT_CELSIUS
        binding.btnUnitToggle.text = if (current == SshCollector.UNIT_FAHRENHEIT) "°F" else "°C"
    }

    private fun setStatusBadgeContent(label: String, iconRes: Int, colorInt: Int) {
        binding.tvStatus.text = label
        binding.tvStatus.setTextColor(colorInt)
        val drawable = ContextCompat.getDrawable(this, iconRes)?.mutate()
        if (drawable != null) {
            val sizePx = dpToPx(13)
            drawable.setBounds(0, 0, sizePx, sizePx)
            DrawableCompat.setTint(drawable, colorInt)
            binding.tvStatus.setCompoundDrawablesRelative(drawable, null, null, null)
        } else {
            binding.tvStatus.setCompoundDrawablesRelative(null, null, null, null)
        }
    }

    private fun updateStatusBadgeForMode() {
        val tc = getActiveThemeColors()
        val mode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH
        if (binding.btnErrorLog.visibility == View.VISIBLE && mode != SshCollector.MODE_OFFLINE && mode != SshCollector.MODE_DEMO) {
            val currentLabel = binding.tvStatus.text?.toString().orEmpty()
            val errLabel = if (currentLabel.startsWith("Error") || currentLabel.startsWith("No Module")) currentLabel else "Error"
            setStatusBadgeContent(errLabel, R.drawable.ic_warning, tc.alertRed)
            return
        }
        when (mode) {
            SshCollector.MODE_SSH -> {
                val sfpIface = prefs.getString(SshCollector.KEY_SFP_INTERFACE, SshCollector.DEFAULT_SFP_INTERFACE) ?: SshCollector.DEFAULT_SFP_INTERFACE
                val lbl = if (binding.tvStatus.text?.toString()?.contains("(") == true) "SSH ($sfpIface)" else "Direct SSH"
                setStatusBadgeContent(lbl, R.drawable.ic_mode_ssh, tc.brandBlue)
            }
            SshCollector.MODE_MAC_SERVER -> setStatusBadgeContent("macOS", R.drawable.ic_os_macos, tc.brandBlue)
            SshCollector.MODE_WIN_SERVER -> setStatusBadgeContent("Windows", R.drawable.ic_os_windows, tc.brandBlue)
            SshCollector.MODE_LINUX_SERVER -> setStatusBadgeContent("Linux", R.drawable.ic_os_linux, tc.brandBlue)
            SshCollector.MODE_SERVER -> setStatusBadgeContent("Server", R.drawable.ic_mode_server, tc.brandBlue)
            SshCollector.MODE_DEMO -> setStatusBadgeContent("Demo", R.drawable.ic_radar, tc.green)
            else -> setStatusBadgeContent("Offline", R.drawable.ic_mode_offline, tc.textSecondary)
        }
    }

    private fun setupListeners() {
        updateUnitButtonLabel()
        updateThemeIcon()

        binding.btnUnitToggle.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val current = prefs.getString(SshCollector.KEY_TEMP_UNIT, SshCollector.UNIT_CELSIUS) ?: SshCollector.UNIT_CELSIUS
            val newUnit = if (current == SshCollector.UNIT_CELSIUS) SshCollector.UNIT_FAHRENHEIT else SshCollector.UNIT_CELSIUS
            prefs.edit { putString(SshCollector.KEY_TEMP_UNIT, newUnit) }
            updateUnitButtonLabel()
            updateWebViewDisplayPreferences()
            HotBoiWidgetProvider.updateAllWidgets(this)
            val label = if (newUnit == SshCollector.UNIT_FAHRENHEIT) "Switched to Fahrenheit (°F)" else "Switched to Celsius (°C)"
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
        }

        binding.btnAbout.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showAboutHotBoiDialog()
        }

        binding.btnThemeToggle.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            toggleTheme()
        }

        binding.swipeRefresh.setOnRefreshListener {
            binding.swipeRefresh.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            triggerDataRefresh(isSilent = false)
        }

        binding.btnRefresh.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            binding.swipeRefresh.isRefreshing = true
            triggerDataRefresh(isSilent = false)
        }

        binding.btnSettings.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showSettingsDialog(isFirstLaunch = false)
        }

        binding.btnErrorLog.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showErrorDetailsDialog()
        }

        binding.tvStatus.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showErrorDetailsDialog()
        }
    }

    private fun updateWebViewDisplayPreferences() {
        if (!isPageLoaded) {
            injectTelemetryIntoWebView()
            return
        }
        val unit = prefs.getString(SshCollector.KEY_TEMP_UNIT, SshCollector.UNIT_CELSIUS) ?: SshCollector.UNIT_CELSIUS
        val resolvedTheme = getResolvedTheme()
        val isLight = resolvedTheme == SshCollector.THEME_LIGHT
        val isOled = resolvedTheme == SshCollector.THEME_OLED
        val msg = JSONObject().apply {
            put("type", "prefs")
            put("tempUnit", unit)
            put("isLight", isLight)
            put("isOled", isOled)
            put("theme", resolvedTheme)
        }.toString()
        postJsonMessageToWebView(msg, "window.applyDisplayPreferences('$unit', $isLight, $isOled);")
    }

    /**
     * Sends full historical bundle to WebView (used on initial load or when mode/interface changes).
     */
    private fun injectTelemetryIntoWebView() {
        val mode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH
        val targetCacheKey = TelemetryRepository.resolveCacheKey(this, mode)
        lifecycleScope.launch(Dispatchers.IO) {
            val bundleJson = TelemetryRepository.toJsonBundle(this@MainActivity, mode)
            withContext(Dispatchers.Main) {
                loadedCacheKey = targetCacheKey
                postJsonMessageToWebView(bundleJson, "window.renderDashboardWithData($bundleJson);")
            }
        }
    }

    /**
     * Sends a ~300-byte single-sample incremental delta when [loadedCacheKey] matches,
     * falling back to full bundle injection only if the active mode or SFP+ interface changed.
     */
    private fun pushSampleUpdateToWebView(sample: TelemetrySample, mode: String) {
        val targetCacheKey = TelemetryRepository.resolveCacheKey(this, mode)
        if (!isPageLoaded || loadedCacheKey != targetCacheKey) {
            injectTelemetryIntoWebView()
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val deltaJson = TelemetryRepository.toIncrementalDeltaJson(this@MainActivity, sample, mode)
            withContext(Dispatchers.Main) {
                postJsonMessageToWebView(deltaJson, "window.appendTelemetrySample($deltaJson);")
            }
        }
    }

    private fun triggerDataRefresh(isSilent: Boolean) {
        val mode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH

        if (!isSilent) {
            binding.progressBar.visibility = View.VISIBLE
        }

        when (mode) {
            SshCollector.MODE_SSH -> {
                lifecycleScope.launch(Dispatchers.IO) {
                    val host = prefs.getString(SshCollector.KEY_GATEWAY_HOST, SshCollector.DEFAULT_HOST) ?: SshCollector.DEFAULT_HOST
                    val sfpIface = prefs.getString(SshCollector.KEY_SFP_INTERFACE, SshCollector.DEFAULT_SFP_INTERFACE) ?: SshCollector.DEFAULT_SFP_INTERFACE
                    val result = SshCollector.collectViaSsh(this@MainActivity, usePool = true)
                    if (result.isSuccess) {
                        val sample = result.getOrThrow()
                        TelemetryRepository.addSample(this@MainActivity, sample, SshCollector.MODE_SSH)
                    }

                    withContext(Dispatchers.Main) {
                        binding.progressBar.visibility = View.GONE
                        binding.swipeRefresh.isRefreshing = false

                        if (result.isSuccess) {
                            val sample = result.getOrThrow()
                            pushSampleUpdateToWebView(sample, SshCollector.MODE_SSH)
                            NotificationHelper.checkThresholdAndAlert(this@MainActivity, sample)
                            HotBoiWidgetProvider.updateAllWidgets(this@MainActivity)

                            binding.btnErrorLog.visibility = View.GONE
                            setStatusBadgeContent("SSH ($sfpIface)", R.drawable.ic_mode_ssh, getActiveThemeColors().brandBlue)
                        } else {
                            val err = result.exceptionOrNull()
                            val msg = err?.message ?: "Unknown SSH Error"
                            ErrorLogManager.logError("SSH Direct Probe ($host • $sfpIface)", err ?: Exception(msg))

                            injectTelemetryIntoWebView()

                            binding.btnErrorLog.visibility = View.VISIBLE
                            val badgeLabel = if (msg.contains("No SFP+ transceiver", ignoreCase = true)) {
                                "No Module ($sfpIface)"
                            } else {
                                "Error (SSH)"
                            }
                            setStatusBadgeContent(badgeLabel, R.drawable.ic_warning, getActiveThemeColors().alertRed)

                            if (!isSilent) {
                                showErrorDetailsDialog()
                            }
                        }
                    }
                }
            }

            SshCollector.MODE_MAC_SERVER, SshCollector.MODE_WIN_SERVER, SshCollector.MODE_LINUX_SERVER, SshCollector.MODE_SERVER -> {
                val serverName = when (mode) {
                    SshCollector.MODE_MAC_SERVER -> "macOS"
                    SshCollector.MODE_WIN_SERVER -> "Windows"
                    SshCollector.MODE_LINUX_SERVER -> "Linux"
                    else -> "Server"
                }
                val serverUrl = CollectorHttpClient.resolveServerUrlForMode(this, mode)

                lifecycleScope.launch(Dispatchers.IO) {
                    val fetchRes = CollectorHttpClient.fetchTelemetrySample(this@MainActivity, serverUrl)
                    if (fetchRes.isSuccess) {
                        val (validatedBase, sample) = fetchRes.getOrThrow()
                        TelemetryRepository.addSample(this@MainActivity, sample, mode)
                        withContext(Dispatchers.Main) {
                            binding.progressBar.visibility = View.GONE
                            binding.swipeRefresh.isRefreshing = false
                            pushSampleUpdateToWebView(sample, mode)
                            NotificationHelper.checkThresholdAndAlert(this@MainActivity, sample)
                            HotBoiWidgetProvider.updateAllWidgets(this@MainActivity)

                            binding.btnErrorLog.visibility = View.GONE
                            setStatusBadgeContent(serverName, R.drawable.ic_mode_server, getActiveThemeColors().brandBlue)
                        }

                        if (!hasPromptedPingMismatch) {
                            val serverPing = CollectorHttpClient.fetchServerPingConfig(this@MainActivity, validatedBase)
                            val appPing = prefs.getString(SshCollector.KEY_PING_TARGET, SshCollector.DEFAULT_PING_TARGET) ?: SshCollector.DEFAULT_PING_TARGET
                            if (!serverPing.isNullOrEmpty() && serverPing != appPing) {
                                withContext(Dispatchers.Main) {
                                    hasPromptedPingMismatch = true
                                    showPingTargetMismatchDialog(validatedBase, serverName, serverPing, appPing)
                                }
                            }
                        }
                    } else {
                        val err = fetchRes.exceptionOrNull() ?: Exception("Unknown server error")
                        ErrorLogManager.logError("$serverName Probe ($serverUrl)", err)
                        withContext(Dispatchers.Main) {
                            binding.progressBar.visibility = View.GONE
                            binding.swipeRefresh.isRefreshing = false
                            binding.btnErrorLog.visibility = View.VISIBLE
                            setStatusBadgeContent("Error ($serverName)", R.drawable.ic_warning, getActiveThemeColors().alertRed)

                            if (!isSilent) {
                                showErrorDetailsDialog()
                            }
                        }
                    }
                }
            }

            SshCollector.MODE_DEMO -> {
                lifecycleScope.launch(Dispatchers.IO) {
                    TelemetryRepository.initialize(this@MainActivity, SshCollector.MODE_DEMO)
                    val sample = DemoTelemetryGenerator.nextSample()
                    TelemetryRepository.addSample(this@MainActivity, sample, SshCollector.MODE_DEMO)
                    withContext(Dispatchers.Main) {
                        binding.progressBar.visibility = View.GONE
                        binding.swipeRefresh.isRefreshing = false
                        binding.btnErrorLog.visibility = View.GONE
                        pushSampleUpdateToWebView(sample, SshCollector.MODE_DEMO)
                        NotificationHelper.checkThresholdAndAlert(this@MainActivity, sample)
                        HotBoiWidgetProvider.updateAllWidgets(this@MainActivity)
                        setStatusBadgeContent("Demo", R.drawable.ic_radar, getActiveThemeColors().green)
                    }
                }
            }

            else -> {
                injectTelemetryIntoWebView()
                HotBoiWidgetProvider.updateAllWidgets(this)
                binding.btnErrorLog.visibility = View.GONE
                setStatusBadgeContent("Offline", R.drawable.ic_mode_offline, getActiveThemeColors().textSecondary)
                binding.swipeRefresh.isRefreshing = false
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun showPingTargetMismatchDialog(serverBase: String, serverName: String, serverPing: String, appPing: String) {
        if (isFinishing || isDestroyed) return

        AlertDialog.Builder(this)
            .setTitle("Ping Target Discrepancy")
            .setMessage(
                "Host Collector ($serverName) is currently pinging:\n• $serverPing\n\n" +
                    "HotBoi on this device is configured for:\n• $appPing\n\n" +
                    "Would you like to push the app's ping configuration to the host server, or inherit the server's ping target?"
            )
            .setPositiveButton("Push to Server ($appPing)") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val pushRes = CollectorHttpClient.pushServerPingConfig(this@MainActivity, serverBase, appPing)
                    withContext(Dispatchers.Main) {
                        if (pushRes.isSuccess) {
                            val code = pushRes.getOrThrow()
                            if (code in 200..299) {
                                Toast.makeText(this@MainActivity, "Successfully pushed $appPing to $serverName", Toast.LENGTH_LONG).show()
                                triggerDataRefresh(isSilent = true)
                            } else {
                                Toast.makeText(this@MainActivity, "Server returned HTTP $code", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(this@MainActivity, "Push failed: ${pushRes.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("Inherit from Server ($serverPing)") { _, _ ->
                prefs.edit {
                    putString(SshCollector.KEY_PING_TARGET, serverPing)
                    putString(SshCollector.KEY_PING_TARGET_LABEL, serverPing)
                }
                injectTelemetryIntoWebView()
                Toast.makeText(this@MainActivity, "Inherited $serverPing from $serverName", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Keep Separate", null)
            .show()
    }

    private fun showAboutHotBoiDialog() {
        val density = resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val tc = getActiveThemeColors()
        val vName = BuildConfig.VERSION_NAME
        val vCode = BuildConfig.VERSION_CODE

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(18), dpToPx(20), dpToPx(18))
            background = createRoundedDrawable(
                fillColor = tc.cardBg,
                cornerRadiusPx = 20f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpToPx(12)
            }
        }

        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_info)
            setColorFilter(tc.cyan)
            layoutParams = LinearLayout.LayoutParams(dpToPx(22), dpToPx(22)).apply {
                marginEnd = dpToPx(8)
            }
        }
        titleRow.addView(iconView)

        val titleText = TextView(this).apply {
            text = "About HotBoi"
            setTextColor(tc.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleRow.addView(titleText)

        val topCloseBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(tc.textSecondary)
            val pad = dpToPx(5)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(dpToPx(28), dpToPx(28))
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
            setBackgroundResource(outValue.resourceId)
            contentDescription = "Close"
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
            }
        }
        titleRow.addView(topCloseBtn)
        container.addView(titleRow)

        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val scrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val accentSubtleBg = Color.argb(36, Color.red(tc.cyan), Color.green(tc.cyan), Color.blue(tc.cyan))
        val accentSubtleBorder = Color.argb(96, Color.red(tc.cyan), Color.green(tc.cyan), Color.blue(tc.cyan))

        fun createSectionHeader(label: String, topMarginDp: Int = 14): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(tc.cyan)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                letterSpacing = 0.07f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpToPx(topMarginDp)
                }
            }
        }

        // 1. HERO IDENTITY CARD
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(12))
            background = createRoundedDrawable(
                fillColor = tc.bgDark,
                cornerRadiusPx = 14f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val heroTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val appIconFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)).apply {
                marginEnd = dpToPx(12)
            }
            background = createRoundedDrawable(
                fillColor = Color.parseColor("#101216"),
                cornerRadiusPx = 12f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            clipToOutline = true
        }
        appIconFrame.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_art)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        })
        heroTopRow.addView(appIconFrame)

        val identityTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val identityTitleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        identityTitleRow.addView(TextView(this).apply {
            text = "HotBoi"
            setTextColor(tc.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        })
        identityTitleRow.addView(TextView(this).apply {
            text = "Android"
            setTextColor(tc.cyan)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2))
            background = createRoundedDrawable(
                fillColor = accentSubtleBg,
                cornerRadiusPx = 6f * density,
                strokeWidthPx = 0,
                strokeColor = Color.TRANSPARENT
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpToPx(6)
            }
        })
        identityTextCol.addView(identityTitleRow)
        identityTextCol.addView(TextView(this).apply {
            text = "SFP+ / SFP28 Optical & Gateway Thermal Monitor"
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(2)
            }
        })
        heroTopRow.addView(identityTextCol)

        val heroVersionCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpToPx(8)
            }
        }
        heroVersionCol.addView(TextView(this).apply {
            text = "v$vName"
            setTextColor(tc.cyan)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dpToPx(7), dpToPx(3), dpToPx(7), dpToPx(3))
            background = createRoundedDrawable(
                fillColor = accentSubtleBg,
                cornerRadiusPx = 6f * density,
                strokeWidthPx = strokePx,
                strokeColor = accentSubtleBorder
            )
        })
        heroVersionCol.addView(TextView(this).apply {
            text = "Build $vCode"
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(2)
            }
        })
        heroTopRow.addView(heroVersionCol)
        heroCard.addView(heroTopRow)

        heroCard.addView(View(this).apply {
            setBackgroundColor(tc.cardBorder)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, strokePx).apply {
                topMargin = dpToPx(10)
                bottomMargin = dpToPx(9)
            }
        })

        val currentMode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH
        val (modeLabel, modeColor) = when (currentMode) {
            SshCollector.MODE_SSH -> Pair("SSH Direct", tc.green)
            SshCollector.MODE_MAC_SERVER, SshCollector.MODE_SERVER, SshCollector.MODE_WIN_SERVER, SshCollector.MODE_LINUX_SERVER -> Pair("Collector Server", tc.green)
            SshCollector.MODE_DEMO -> Pair("Live Demo", tc.green)
            else -> Pair("Offline", tc.textSecondary)
        }
        val activeIface = prefs.getString(SshCollector.KEY_SFP_INTERFACE, SshCollector.DEFAULT_SFP_INTERFACE) ?: SshCollector.DEFAULT_SFP_INTERFACE
        val activeUnit = prefs.getString(SshCollector.KEY_TEMP_UNIT, SshCollector.UNIT_CELSIUS) ?: SshCollector.UNIT_CELSIUS

        val heroStatusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val statusLeft = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
        }
        statusLeft.addView(View(this).apply {
            background = createRoundedDrawable(fillColor = modeColor, cornerRadiusPx = 10f * density, strokeWidthPx = 0, strokeColor = Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dpToPx(7), dpToPx(7)).apply {
                marginEnd = dpToPx(5)
            }
        })
        statusLeft.addView(TextView(this).apply {
            text = modeLabel
            setTextColor(modeColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
        })
        heroStatusRow.addView(statusLeft)

        heroStatusRow.addView(TextView(this).apply {
            text = "Port: $activeIface"
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        heroStatusRow.addView(TextView(this).apply {
            text = "Unit: °$activeUnit"
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f)
        })
        heroCard.addView(heroStatusRow)
        scrollContent.addView(heroCard)

        // 2. OVERVIEW & FEATURE HIGHLIGHTS
        scrollContent.addView(createSectionHeader("SFP+ & GATEWAY TELEMETRY", topMarginDp = 14))

        scrollContent.addView(TextView(this).apply {
            text = "HotBoi is a standalone on-device thermal and optical telemetry monitor for network gateways, switches, and SFP+ / SFP28 optical transceivers.\n\n" +
                "Designed for network engineers and homelab operators, HotBoi connects directly from your Android device over pooled SSH (Ed25519, RSA, or password) or authenticated host collector servers to stream live laser optics thermals, dual-core CPU temperatures, optical Rx/Tx signal power (dBm), laser bias current (mA), and ICMP round-trip ping latency with automated threshold alerts."
            setTextColor(tc.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dpToPx(3).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(6)
            }
        })

        val featuresBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
            background = createRoundedDrawable(
                fillColor = tc.bgDark,
                cornerRadiusPx = 12f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(10)
            }
        }

        fun addFeatureItem(title: String, description: String, isFirst: Boolean = false) {
            val itemCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (!isFirst) topMargin = dpToPx(9)
                }
            }
            itemCol.addView(TextView(this).apply {
                text = "• $title"
                setTextColor(tc.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
            })
            itemCol.addView(TextView(this).apply {
                text = description
                setTextColor(tc.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setLineSpacing(dpToPx(2).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dpToPx(2)
                }
            })
            featuresBox.addView(itemCol)
        }

        addFeatureItem(
            title = "Pooled On-Device SSH Telemetry Engine",
            description = "Pure POSIX /bin/sh and awk optical DOM probe over Ed25519, RSA, or password SSH with automatic interface discovery and zero gateway Python dependencies.",
            isFirst = true
        )
        addFeatureItem(
            title = "4x2 Home Screen Thermal Widget & Dark OLED",
            description = "Glanceable Optic Temp, CPU 0 Temp, Rx Power, Ping Latency, PLOAM link state, and 1-tap live refresh across Dark Obsidian, Dark OLED, and Warm Linen.",
        )
        addFeatureItem(
            title = "Automated Background Thermal Watchdog",
            description = "WorkManager background polling with configurable °C or °F trip thresholds and high-priority thermal alert notifications."
        )
        addFeatureItem(
            title = "Hardware Keystore & TOFU Fingerprint Pinning",
            description = "Fail-closed AES-256-GCM credential encryption, strict TOFU ssh_known_hosts pinning, and WAN HTTPS enforcement."
        )
        scrollContent.addView(featuresBox)

        // 3. RELEASE NOTES & WHAT'S NEW
        scrollContent.addView(createSectionHeader("RELEASE NOTES & WHAT'S NEW", topMarginDp = 14))

        val whatsNewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
            background = createRoundedDrawable(
                fillColor = tc.bgDark,
                cornerRadiusPx = 12f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(6)
            }
        }

        whatsNewBox.addView(TextView(this).apply {
            text = "• v$vName: Full Android 15 and 16 edge-to-edge system bars, display cutout safe areas, and IME keyboard inset handling\n" +
                "• True Black Dark OLED Mode across main dashboard, charts, dialogs, and Home Screen Thermal Widget\n" +
                "• Live Demo Mode with simulated SFP+ optical thermals, CPU telemetry, optical power, and ping latency\n" +
                "• Medusko Home Screen Thermal Widget with live 2x2 KPI grid, link state pill, and 1-tap refresh\n" +
                "• Pooled SSH session engine and pure POSIX shell probe (~150 ms polls, zero python3 gateway requirement)\n" +
                "• Hardened TOFU SSH host-key pinning, fail-closed AES-256-GCM Keystore encryption, and WAN HTTPS enforcement"
            setTextColor(tc.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setLineSpacing(dpToPx(3).toFloat(), 1f)
        })
        scrollContent.addView(whatsNewBox)

        // 4. LINKS & RESOURCES
        scrollContent.addView(createSectionHeader("LINKS & RESOURCES", topMarginDp = 14))

        fun createLinkButton(label: String, url: String, startMarginDp: Int = 0, endMarginDp: Int = 0): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(tc.cyan)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dpToPx(4), dpToPx(7), dpToPx(4), dpToPx(7))
                background = createRoundedDrawable(
                    fillColor = tc.bgDark,
                    cornerRadiusPx = 8f * density,
                    strokeWidthPx = strokePx,
                    strokeColor = tc.cardBorder
                )
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dpToPx(startMarginDp)
                    marginEnd = dpToPx(endMarginDp)
                }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, "Could not open browser", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        val linksRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(6)
            }
        }
        linksRow.addView(createLinkButton("Changelog", "https://github.com/medusko/HotBoi/blob/main/CHANGELOG.md", endMarginDp = 3))
        linksRow.addView(createLinkButton("Releases", "https://github.com/medusko/HotBoi/releases", startMarginDp = 3, endMarginDp = 3))
        linksRow.addView(createLinkButton("Source", "https://github.com/medusko/HotBoi", startMarginDp = 3, endMarginDp = 3))
        linksRow.addView(createLinkButton("Sponsor", "https://github.com/sponsors/Zlatty", startMarginDp = 3))
        scrollContent.addView(linksRow)

        val contactBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(12), dpToPx(9), dpToPx(12), dpToPx(9))
            background = createRoundedDrawable(
                fillColor = tc.bgDark,
                cornerRadiusPx = 10f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(8)
            }
        }

        fun createContactRow(label: String, value: String, url: String, suffix: String? = null): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dpToPx(2)
                    bottomMargin = dpToPx(2)
                }
                addView(TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(tc.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(dpToPx(64), ViewGroup.LayoutParams.WRAP_CONTENT)
                })
                addView(TextView(this@MainActivity).apply {
                    text = value
                    setTextColor(tc.cyan)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {}
                    }
                })
                if (suffix != null) {
                    addView(TextView(this@MainActivity).apply {
                        text = suffix
                        setTextColor(tc.textSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    })
                }
            }
        }

        contactBox.addView(createContactRow("Website:", "medusko.com", "https://medusko.com"))
        contactBox.addView(createContactRow("Support:", "support@medusko.com", "mailto:support@medusko.com"))
        contactBox.addView(createContactRow("Privacy:", "medusko.github.io/privacy", "https://medusko.github.io/privacy/#hotboi"))
        contactBox.addView(createContactRow("Social:", "@meduskodev", "https://twitter.com/meduskodev", " (on Twitter)"))
        scrollContent.addView(contactBox)

        scrollContent.addView(TextView(this).apply {
            text = "Android is a trademark of Google LLC. All other trademarks, service marks, trade names, and product names referenced herein are the property of their respective owners. HotBoi is an independent product developed by Medusko and is not affiliated with, endorsed by, or sponsored by Google LLC or any other referenced hardware vendor. Use of third-party names or marks is for identification and compatibility purposes only and does not imply any association with or endorsement by the trademark holders."
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setLineSpacing(dpToPx(2).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(12)
            }
        })

        scrollContent.addView(TextView(this).apply {
            text = "HotBoi v$vName (Build $vCode) • Built for Android • Designed & Engineered by Medusko"
            setTextColor(tc.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(10)
                bottomMargin = dpToPx(4)
            }
        })

        scrollView.addView(scrollContent)
        container.addView(scrollView)

        val closeBtn = TextView(this).apply {
            text = "Close"
            setTextColor(tc.cyan)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10))
            background = createRoundedDrawable(
                fillColor = tc.bgDark,
                cornerRadiusPx = 10f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpToPx(10)
            }
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
            }
        }
        container.addView(closeBtn)

        dialog.setContentView(container)
        dialog.show()
        val (width, maxHeight) = computeSafeDialogDimensions(widthFraction = 0.92f, maxHeightFraction = 0.86f)
        dialog.window?.setLayout(width, maxHeight)
    }

    private fun showErrorDetailsDialog() {
        val tc = getActiveThemeColors()
        val density = resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_error_details, null)
        val diagCardContainer = dialogView.findViewById<LinearLayout>(R.id.diagCardContainer)
        val svErrorConsole = dialogView.findViewById<ScrollView>(R.id.svErrorConsole)
        val tvActiveMode = dialogView.findViewById<TextView>(R.id.tvActiveSystemMode)
        val tvSummary = dialogView.findViewById<TextView>(R.id.tvErrorSummary)
        val tvDetails = dialogView.findViewById<TextView>(R.id.tvErrorDetails)
        val btnClear = dialogView.findViewById<Button>(R.id.btnClearError)
        val btnCopy = dialogView.findViewById<Button>(R.id.btnCopyError)
        val btnRetry = dialogView.findViewById<Button>(R.id.btnRetryNow)
        val btnCloseDiagTop = dialogView.findViewById<ImageView>(R.id.btnCloseDiagTop)
        val btnCloseDiagBottom = dialogView.findViewById<Button>(R.id.btnCloseDiagBottom)

        diagCardContainer.background = createRoundedDrawable(
            fillColor = tc.cardBg,
            cornerRadiusPx = 20f * density,
            strokeWidthPx = strokePx,
            strokeColor = tc.cardBorder
        )
        svErrorConsole.background = createRoundedDrawable(
            fillColor = if (isOledModeActive()) tc.bgDark else Color.parseColor("#0B0D11"),
            cornerRadiusPx = 10f * density,
            strokeWidthPx = strokePx,
            strokeColor = tc.cardBorder
        )

        val currentMode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH)
        val (modeText, modeIcon) = when (currentMode) {
            SshCollector.MODE_MAC_SERVER, SshCollector.MODE_SERVER -> {
                val url = prefs.getString(SshCollector.KEY_MAC_SERVER_URL, SshCollector.DEFAULT_MAC_SERVER_URL)
                Pair("Active System: macOS Server ($url)", R.drawable.ic_os_macos)
            }
            SshCollector.MODE_WIN_SERVER -> {
                val url = prefs.getString(SshCollector.KEY_WIN_SERVER_URL, SshCollector.DEFAULT_WIN_SERVER_URL)
                Pair("Active System: Windows Server ($url)", R.drawable.ic_os_windows)
            }
            SshCollector.MODE_LINUX_SERVER -> {
                val url = prefs.getString(SshCollector.KEY_LINUX_SERVER_URL, SshCollector.DEFAULT_LINUX_SERVER_URL)
                Pair("Active System: Linux Server ($url)", R.drawable.ic_os_linux)
            }
            SshCollector.MODE_DEMO -> Pair("Active System: Live Demo Mode (Simulated SFP+ Gateway)", R.drawable.ic_radar)
            SshCollector.MODE_OFFLINE -> Pair("Active System: Offline Cache Mode", R.drawable.ic_mode_offline)
            else -> {
                val host = prefs.getString(SshCollector.KEY_GATEWAY_HOST, SshCollector.DEFAULT_HOST)
                val port = prefs.getInt(SshCollector.KEY_GATEWAY_PORT, SshCollector.DEFAULT_PORT)
                val iface = prefs.getString(SshCollector.KEY_SFP_INTERFACE, SshCollector.DEFAULT_SFP_INTERFACE)
                Pair("Active System: Direct SSH ($host:$port • $iface)", R.drawable.ic_mode_ssh)
            }
        }
        tvActiveMode.text = modeText
        tvActiveMode.setTextColor(tc.brandBlue)
        val iconDrawable = ContextCompat.getDrawable(this, modeIcon)?.mutate()
        if (iconDrawable != null) {
            val sizePx = dpToPx(15)
            iconDrawable.setBounds(0, 0, sizePx, sizePx)
            DrawableCompat.setTint(iconDrawable, tc.brandBlue)
            tvActiveMode.setCompoundDrawablesRelative(iconDrawable, null, null, null)
        }

        val err = ErrorLogManager.lastError
        if (err != null) {
            tvSummary.text = "[${err.timestamp}] ${err.summary}"
            tvDetails.text = "${err.details}\n\n--- Stacktrace ---\n${err.stackTrace}"
        } else {
            tvSummary.text = "No active errors recorded."
            tvDetails.text = "All systems operational. Telemetry engine active."
        }

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setContentView(dialogView)

        btnCloseDiagTop.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }
        btnCloseDiagBottom.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }
        btnCloseDiagBottom.background = createRoundedDrawable(
            fillColor = tc.cobaltBlue,
            cornerRadiusPx = 8f * density
        )

        btnClear.setOnClickListener {
            ErrorLogManager.clearErrors()
            binding.btnErrorLog.visibility = View.GONE
            updateStatusBadgeForMode()
            dialog.dismiss()
            Toast.makeText(this, "Error history cleared", Toast.LENGTH_SHORT).show()
        }

        btnCopy.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("HotBoi Error Diagnostic", "System: $modeText\nSummary: ${tvSummary.text}\nDetails:\n${tvDetails.text}")
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Copied error diagnostics to clipboard", Toast.LENGTH_SHORT).show()
        }

        btnRetry.setOnClickListener {
            dialog.dismiss()
            binding.swipeRefresh.isRefreshing = true
            triggerDataRefresh(isSilent = false)
        }

        dialog.show()
        val (width, height) = computeSafeDialogDimensions(widthFraction = 0.90f)
        dialog.window?.setLayout(width, height)
    }

    private fun persistCredentialsSafely(
        host: String,
        port: Int,
        user: String,
        pass: String,
        key: String
    ): Boolean {
        val encPass = CryptoHelper.encryptOrNull(pass)
        val encKey = CryptoHelper.encryptOrNull(key)
        if (encPass == null || encKey == null) {
            Toast.makeText(this, "Android Keystore unavailable: refused to store plaintext credentials", Toast.LENGTH_LONG).show()
            return false
        }
        prefs.edit {
            putString(SshCollector.KEY_GATEWAY_HOST, host)
            putInt(SshCollector.KEY_GATEWAY_PORT, port)
            putString(SshCollector.KEY_GATEWAY_USER, user)
            putString(SshCollector.KEY_GATEWAY_PASSWORD, encPass)
            putString(SshCollector.KEY_GATEWAY_SSH_KEY, encKey)
        }
        return true
    }

    private fun showSettingsDialog(isFirstLaunch: Boolean) {
        val dialog = Dialog(this, R.style.Theme_HotBoi)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        dialog.setContentView(dialogView)

        val tc = getActiveThemeColors()
        dialog.window?.let { dialogWindow ->
            WindowCompat.enableEdgeToEdge(dialogWindow)
            dialogWindow.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            dialogWindow.setBackgroundDrawable(ColorDrawable(tc.bgMain))
            WindowCompat.getInsetsController(dialogWindow, dialogWindow.decorView).apply {
                val isNight = isNightModeActive()
                isAppearanceLightStatusBars = !isNight
                isAppearanceLightNavigationBars = !isNight
            }
        }

        val topSettingsBar = dialogView.findViewById<LinearLayout>(R.id.topSettingsBar)
        val settingsScrollView = dialogView.findViewById<ScrollView>(R.id.settingsScrollView)
        val bottomSettingsBar = dialogView.findViewById<LinearLayout>(R.id.bottomSettingsBar)
        val tvSettingsHeaderTitle = dialogView.findViewById<TextView>(R.id.tvSettingsHeaderTitle)
        val btnCancelSettings = dialogView.findViewById<Button>(R.id.btnCancelSettings)
        val btnSaveSettingsBottom = dialogView.findViewById<Button>(R.id.btnSaveSettingsBottom)

        ViewCompat.setOnApplyWindowInsetsListener(dialogView) { _, insets ->
            val safeBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomInset = maxOf(safeBars.bottom, ime.bottom)
            topSettingsBar.updatePadding(
                top = safeBars.top + dpToPx(10),
                bottom = dpToPx(10),
                left = safeBars.left + dpToPx(16),
                right = safeBars.right + dpToPx(16)
            )
            settingsScrollView.updatePadding(
                left = safeBars.left,
                right = safeBars.right
            )
            bottomSettingsBar.updatePadding(
                left = safeBars.left + dpToPx(18),
                right = safeBars.right + dpToPx(18),
                top = dpToPx(12),
                bottom = bottomInset + dpToPx(12)
            )
            insets
        }

        tvSettingsHeaderTitle.text = if (isFirstLaunch) "Welcome to HotBoi (Initial Setup)" else getString(R.string.settings)

        val etDeviceName = dialogView.findViewById<EditText>(R.id.etDeviceName)
        val spSfp = dialogView.findViewById<Spinner>(R.id.spSfpInterface)
        val etCustomSfp = dialogView.findViewById<EditText>(R.id.etCustomSfp)
        val btnScanPorts = dialogView.findViewById<Button>(R.id.btnScanPorts)

        val btnQuickStartDemo = dialogView.findViewById<Button>(R.id.btnQuickStartDemo)

        val rgMode = dialogView.findViewById<RadioGroup>(R.id.rgCollectionMethod)
        val rbSsh = dialogView.findViewById<RadioButton>(R.id.rbModeDirectSsh)
        val rbMacServer = dialogView.findViewById<RadioButton>(R.id.rbModeMacServer)
        val rbWinServer = dialogView.findViewById<RadioButton>(R.id.rbModeWinServer)
        val rbLinuxServer = dialogView.findViewById<RadioButton>(R.id.rbModeLinuxServer)
        val rbDemo = dialogView.findViewById<RadioButton>(R.id.rbModeDemo)
        val rbOffline = dialogView.findViewById<RadioButton>(R.id.rbModeOffline)

        val sectionSsh = dialogView.findViewById<LinearLayout>(R.id.sectionSshSettings)
        val sectionServer = dialogView.findViewById<LinearLayout>(R.id.sectionServerSettings)
        val tvServerTitle = dialogView.findViewById<TextView>(R.id.tvServerSectionTitle)
        val tvServerBetaNote = dialogView.findViewById<TextView>(R.id.tvServerBetaNote)
        val etServerUrl = dialogView.findViewById<EditText>(R.id.etServerUrl)
        val etServerApiToken = dialogView.findViewById<EditText>(R.id.etServerApiToken)

        val etHost = dialogView.findViewById<EditText>(R.id.etHost)
        val etPort = dialogView.findViewById<EditText>(R.id.etPort)
        val etUser = dialogView.findViewById<EditText>(R.id.etUser)
        val etPassword = dialogView.findViewById<EditText>(R.id.etPassword)
        val etSshKey = dialogView.findViewById<EditText>(R.id.etSshKey)
        val btnLoadMacKey = dialogView.findViewById<Button>(R.id.btnLoadMacKey)
        val cbPonStickAutoIp = dialogView.findViewById<CheckBox>(R.id.cbPonStickAutoIp)
        val tvKnownHostsStatus = dialogView.findViewById<TextView>(R.id.tvKnownHostsStatus)
        val btnResetKnownHosts = dialogView.findViewById<Button>(R.id.btnResetKnownHosts)
        val btnTest = dialogView.findViewById<Button>(R.id.btnTestConnection)

        val spPing = dialogView.findViewById<Spinner>(R.id.spPingTarget)
        val etCustomPing = dialogView.findViewById<EditText>(R.id.etCustomPingTarget)

        val cbBg = dialogView.findViewById<CheckBox>(R.id.cbBackgroundSync)
        val spInterval = dialogView.findViewById<Spinner>(R.id.spInterval)
        val layoutCustomInterval = dialogView.findViewById<LinearLayout>(R.id.layoutCustomInterval)
        val etCustomInterval = dialogView.findViewById<EditText>(R.id.etCustomInterval)
        val etThreshold = dialogView.findViewById<EditText>(R.id.etThreshold)
        val tvThresholdUnit = dialogView.findViewById<TextView>(R.id.tvThresholdUnit)
        val tvThresholdConverted = dialogView.findViewById<TextView>(R.id.tvThresholdConverted)
        val btnThresholdInfo = dialogView.findViewById<View>(R.id.btnThresholdInfo)
        val btnTestNotification = dialogView.findViewById<Button>(R.id.btnTestNotification)

        val rgTempUnit = dialogView.findViewById<RadioGroup>(R.id.rgTempUnit)
        val rbUnitCelsius = dialogView.findViewById<RadioButton>(R.id.rbUnitCelsius)
        val rbUnitFahrenheit = dialogView.findViewById<RadioButton>(R.id.rbUnitFahrenheit)

        val rgThemeMode = dialogView.findViewById<RadioGroup>(R.id.rgThemeMode)
        val rbThemeSystem = dialogView.findViewById<RadioButton>(R.id.rbThemeSystem)
        val rbThemeLight = dialogView.findViewById<RadioButton>(R.id.rbThemeLight)
        val rbThemeDark = dialogView.findViewById<RadioButton>(R.id.rbThemeDark)
        val rbThemeOled = dialogView.findViewById<RadioButton>(R.id.rbThemeOled)
        val btnAddWidget = dialogView.findViewById<Button>(R.id.btnAddWidget)
        val cardQuickStartDemo = dialogView.findViewById<LinearLayout>(R.id.cardQuickStartDemo)

        val density = resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val isOledDialog = isOledModeActive()
        val fieldFill = if (isOledDialog) tc.bgDark else tc.cardBg
        dialogView.setBackgroundColor(tc.bgMain)
        topSettingsBar.setBackgroundColor(tc.bgMain)
        bottomSettingsBar.setBackgroundColor(tc.bgMain)

        fun styleSettingsTree(node: View) {
            if (node !is ViewGroup) {
                val lpHeight = node.layoutParams?.height ?: 0
                if (lpHeight in 1..dpToPx(2)) {
                    node.setBackgroundColor(tc.cardBorder)
                }
                if (node is EditText) {
                    node.background = createRoundedDrawable(
                        fillColor = fieldFill,
                        cornerRadiusPx = 12f * density,
                        strokeWidthPx = strokePx,
                        strokeColor = tc.cardBorder
                    )
                }
                return
            }
            for (i in 0 until node.childCount) {
                styleSettingsTree(node.getChildAt(i))
            }
        }
        styleSettingsTree(dialogView)
        val styledContainers = listOfNotNull(
            cardQuickStartDemo,
            spSfp.parent as? View,
            spPing.parent as? View,
            spInterval.parent as? View
        )
        for (box in styledContainers) {
            box.background = createRoundedDrawable(
                fillColor = fieldFill,
                cornerRadiusPx = 12f * density,
                strokeWidthPx = strokePx,
                strokeColor = tc.cardBorder
            )
        }

        btnAddWidget.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            requestPinThermalWidget()
        }

        etDeviceName.setText(prefs.getString(SshCollector.KEY_DEVICE_NAME, SshCollector.DEFAULT_DEVICE_NAME))

        data class PortEntry(val iface: String, val displayLabel: String, val shortLabel: String, val isCustom: Boolean = false)

        val portEntries = mutableListOf(
            PortEntry("eth6", "Port 7 SFP+ (eth6)", "Port 7 SFP+ (eth6)"),
            PortEntry("eth7", "Port 8 SFP+ (eth7)", "Port 8 SFP+ (eth7)"),
            PortEntry("eth8", "Port 9 SFP+ (eth8)", "Port 9 SFP+ (eth8)"),
            PortEntry("eth9", "Port 10 SFP+ (eth9)", "Port 10 SFP+ (eth9)"),
            PortEntry("eth10", "Port 11 SFP+ (eth10)", "Port 11 SFP+ (eth10)"),
            PortEntry("sfp1", "SFP+ Port 1 (sfp1)", "SFP+ Port 1 (sfp1)"),
            PortEntry("custom", "Custom Interface Name...", "Custom SFP+", isCustom = true)
        )

        fun refreshPortSpinner(selectedIface: String) {
            val labels = portEntries.map { it.displayLabel }
            val sfpAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
            spSfp.adapter = sfpAdapter
            val matchIdx = portEntries.indexOfFirst { !it.isCustom && it.iface == selectedIface }
            if (matchIdx >= 0) {
                spSfp.setSelection(matchIdx)
                etCustomSfp.visibility = View.GONE
            } else {
                val customIdx = portEntries.indexOfFirst { it.isCustom }
                spSfp.setSelection(if (customIdx >= 0) customIdx else portEntries.lastIndex)
                etCustomSfp.visibility = View.VISIBLE
                etCustomSfp.setText(selectedIface)
            }
        }

        val savedIface = prefs.getString(SshCollector.KEY_SFP_INTERFACE, SshCollector.DEFAULT_SFP_INTERFACE) ?: SshCollector.DEFAULT_SFP_INTERFACE
        refreshPortSpinner(savedIface)

        spSfp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val entry = portEntries.getOrNull(position)
                etCustomSfp.visibility = if (entry?.isCustom == true) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        fun refreshKnownHostsLabel() {
            lifecycleScope.launch(Dispatchers.IO) {
                val summary = SshCollector.getKnownHostsSummary(this@MainActivity)
                withContext(Dispatchers.Main) {
                    tvKnownHostsStatus.text = summary
                }
            }
        }
        refreshKnownHostsLabel()

        btnResetKnownHosts.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            AlertDialog.Builder(this)
                .setTitle("Reset Pinned SSH Host Keys?")
                .setMessage("Only clear pinned host keys if you replaced or reinstalled your gateway hardware. The next SSH connection will pin the new host key (TOFU).")
                .setPositiveButton("Reset Keys") { _, _ ->
                    if (SshCollector.clearKnownHosts(this)) {
                        refreshKnownHostsLabel()
                        Toast.makeText(this, "Cleared pinned SSH host keys", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        btnScanPorts.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val host = etHost.text.toString().trim().ifEmpty { SshCollector.DEFAULT_HOST }
            val port = etPort.text.toString().trim().toIntOrNull() ?: SshCollector.DEFAULT_PORT
            val user = etUser.text.toString().trim().ifEmpty { SshCollector.DEFAULT_USER }
            val pass = etPassword.text.toString()
            val key = etSshKey.text.toString().trim()

            if (!persistCredentialsSafely(host, port, user, pass, key)) return@setOnClickListener

            btnScanPorts.isEnabled = false
            btnScanPorts.text = "Scanning..."

            lifecycleScope.launch(Dispatchers.IO) {
                val res = SshCollector.discoverPorts(this@MainActivity)
                withContext(Dispatchers.Main) {
                    btnScanPorts.isEnabled = true
                    btnScanPorts.text = "Scan Gateway Ports"
                    refreshKnownHostsLabel()
                    if (res.isSuccess) {
                        val discovered = res.getOrThrow()
                        if (discovered.isNotEmpty()) {
                            portEntries.clear()
                            for (dp in discovered) {
                                val shortLbl = if (dp.hasOpticDom) "${dp.iface} (Optical SFP+)" else "${dp.iface} (${dp.operState.uppercase(Locale.US)})"
                                portEntries.add(PortEntry(dp.iface, dp.toDisplayLabel(), shortLbl))
                            }
                            portEntries.add(PortEntry("custom", "Custom Interface Name...", "Custom SFP+", isCustom = true))
                            val preferred = discovered.firstOrNull { it.hasOpticDom }?.iface ?: savedIface
                            refreshPortSpinner(preferred)
                            Toast.makeText(this@MainActivity, "Discovered ${discovered.size} interfaces on $host", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@MainActivity, "Connected, but no eth/sfp interfaces found", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Port scan failed: ${res.exceptionOrNull()?.localizedMessage ?: "Check SSH credentials"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        val currentMode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH)
        var macUrlDraft = prefs.getString(SshCollector.KEY_MAC_SERVER_URL, SshCollector.DEFAULT_MAC_SERVER_URL) ?: SshCollector.DEFAULT_MAC_SERVER_URL
        var winUrlDraft = prefs.getString(SshCollector.KEY_WIN_SERVER_URL, SshCollector.DEFAULT_WIN_SERVER_URL) ?: SshCollector.DEFAULT_WIN_SERVER_URL
        var linuxUrlDraft = prefs.getString(SshCollector.KEY_LINUX_SERVER_URL, SshCollector.DEFAULT_LINUX_SERVER_URL) ?: SshCollector.DEFAULT_LINUX_SERVER_URL
        var activeServerModeInDialog: String? = null

        fun captureCurrentServerDraft() {
            val currentInput = etServerUrl.text?.toString()?.trim().orEmpty()
            if (currentInput.isEmpty()) return
            when (activeServerModeInDialog) {
                SshCollector.MODE_MAC_SERVER -> macUrlDraft = currentInput
                SshCollector.MODE_WIN_SERVER -> winUrlDraft = currentInput
                SshCollector.MODE_LINUX_SERVER -> linuxUrlDraft = currentInput
            }
        }

        fun configureServerSection(modeKey: String, title: String, note: String, url: String) {
            sectionSsh.visibility = View.GONE
            sectionServer.visibility = View.VISIBLE
            tvServerTitle.text = title
            tvServerBetaNote.text = note
            activeServerModeInDialog = modeKey
            etServerUrl.setText(url)
        }

        when (currentMode) {
            SshCollector.MODE_MAC_SERVER -> {
                rbMacServer.isChecked = true
                configureServerSection(
                    SshCollector.MODE_MAC_SERVER,
                    "MACOS BACKGROUND SERVER (BETA)",
                    "LAN HTTP (e.g. http://192.168.0.134:8080 with --bind 0.0.0.0) or remote HTTPS.",
                    macUrlDraft
                )
            }
            SshCollector.MODE_WIN_SERVER -> {
                rbWinServer.isChecked = true
                configureServerSection(
                    SshCollector.MODE_WIN_SERVER,
                    "WINDOWS BACKGROUND SERVER (BETA)",
                    "LAN HTTP (e.g. http://192.168.0.171:8080 with --bind 0.0.0.0) or remote HTTPS.",
                    winUrlDraft
                )
            }
            SshCollector.MODE_LINUX_SERVER -> {
                rbLinuxServer.isChecked = true
                configureServerSection(
                    SshCollector.MODE_LINUX_SERVER,
                    "LINUX BACKGROUND SERVER (BETA)",
                    "LAN HTTP (e.g. http://192.168.0.150:8080 with --bind 0.0.0.0) or remote HTTPS.",
                    linuxUrlDraft
                )
            }
            SshCollector.MODE_DEMO -> {
                rbDemo.isChecked = true
                sectionSsh.visibility = View.GONE
                sectionServer.visibility = View.GONE
            }
            SshCollector.MODE_OFFLINE -> {
                rbOffline.isChecked = true
                sectionSsh.visibility = View.GONE
                sectionServer.visibility = View.GONE
            }
            else -> {
                rbSsh.isChecked = true
                sectionSsh.visibility = View.VISIBLE
                sectionServer.visibility = View.GONE
            }
        }

        rgMode.setOnCheckedChangeListener { _, checkedId ->
            captureCurrentServerDraft()
            when (checkedId) {
                R.id.rbModeDirectSsh -> {
                    activeServerModeInDialog = null
                    sectionSsh.visibility = View.VISIBLE
                    sectionServer.visibility = View.GONE
                }
                R.id.rbModeMacServer -> {
                    configureServerSection(
                        SshCollector.MODE_MAC_SERVER,
                        "MACOS BACKGROUND SERVER (BETA)",
                        "LAN HTTP (e.g. http://192.168.0.134:8080 with --bind 0.0.0.0) or remote HTTPS.",
                        macUrlDraft
                    )
                }
                R.id.rbModeWinServer -> {
                    configureServerSection(
                        SshCollector.MODE_WIN_SERVER,
                        "WINDOWS BACKGROUND SERVER (BETA)",
                        "LAN HTTP (e.g. http://192.168.0.171:8080 with --bind 0.0.0.0) or remote HTTPS.",
                        winUrlDraft
                    )
                }
                R.id.rbModeLinuxServer -> {
                    configureServerSection(
                        SshCollector.MODE_LINUX_SERVER,
                        "LINUX BACKGROUND SERVER (BETA)",
                        "LAN HTTP (e.g. http://192.168.0.150:8080 with --bind 0.0.0.0) or remote HTTPS.",
                        linuxUrlDraft
                    )
                }
                R.id.rbModeDemo, R.id.rbModeOffline -> {
                    activeServerModeInDialog = null
                    sectionSsh.visibility = View.GONE
                    sectionServer.visibility = View.GONE
                }
            }
        }

        val pingOptions = arrayOf("1.1.1.1 (Cloudflare)", "8.8.8.8 (Google)", "9.9.9.9 (Quad9)", "Custom Target...")
        spPing.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, pingOptions)

        val savedPing = prefs.getString(SshCollector.KEY_PING_TARGET, SshCollector.DEFAULT_PING_TARGET) ?: SshCollector.DEFAULT_PING_TARGET
        when (savedPing) {
            "1.1.1.1" -> spPing.setSelection(0)
            "8.8.8.8" -> spPing.setSelection(1)
            "9.9.9.9" -> spPing.setSelection(2)
            else -> {
                spPing.setSelection(3)
                etCustomPing.visibility = View.VISIBLE
                etCustomPing.setText(savedPing)
            }
        }

        spPing.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                etCustomPing.visibility = if (position == 3) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val intervalOptions = arrayOf(
            "1 minute",
            "5 minutes",
            "10 minutes",
            "15 minutes (Recommended)",
            "30 minutes",
            "Custom..."
        )
        spInterval.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, intervalOptions)

        val savedInterval = prefs.getInt(SshCollector.KEY_BG_INTERVAL_MIN, SshCollector.DEFAULT_BG_INTERVAL_MIN)
        when (savedInterval) {
            1 -> spInterval.setSelection(0)
            5 -> spInterval.setSelection(1)
            10 -> spInterval.setSelection(2)
            15 -> spInterval.setSelection(3)
            30 -> spInterval.setSelection(4)
            else -> {
                spInterval.setSelection(5)
                layoutCustomInterval.visibility = View.VISIBLE
                etCustomInterval.setText(savedInterval.toString())
            }
        }

        spInterval.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val isCustom = position == 5
                layoutCustomInterval.visibility = if (isCustom) View.VISIBLE else View.GONE
                if (isCustom && etCustomInterval.text.isNullOrBlank()) {
                    etCustomInterval.setText(SshCollector.DEFAULT_BG_INTERVAL_MIN.toString())
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        etHost.setText(prefs.getString(SshCollector.KEY_GATEWAY_HOST, SshCollector.DEFAULT_HOST))
        etPort.setText(prefs.getInt(SshCollector.KEY_GATEWAY_PORT, SshCollector.DEFAULT_PORT).toString())
        etUser.setText(prefs.getString(SshCollector.KEY_GATEWAY_USER, SshCollector.DEFAULT_USER))
        etPassword.setText(CryptoHelper.decrypt(prefs.getString(SshCollector.KEY_GATEWAY_PASSWORD, "")))
        etSshKey.setText(CryptoHelper.decrypt(prefs.getString(SshCollector.KEY_GATEWAY_SSH_KEY, "")))
        etServerApiToken.setText(CryptoHelper.decrypt(prefs.getString(SshCollector.KEY_SERVER_API_TOKEN, "")))
        cbPonStickAutoIp.isChecked = prefs.getBoolean(SshCollector.KEY_PON_STICK_AUTO_IP, false)
        cbBg.isChecked = prefs.getBoolean(SshCollector.KEY_BG_ENABLED, false)

        val currentUnit = prefs.getString(SshCollector.KEY_TEMP_UNIT, SshCollector.UNIT_CELSIUS) ?: SshCollector.UNIT_CELSIUS
        val savedThresholdC = prefs.getFloat(SshCollector.KEY_ALERT_THRESHOLD, SshCollector.DEFAULT_ALERT_THRESHOLD.toFloat())

        fun updateThresholdConversion(inputVal: Float?, isFahrenheit: Boolean) {
            if (inputVal == null) {
                tvThresholdConverted.text = ""
                return
            }
            if (isFahrenheit) {
                val c = (inputVal - 32f) * 5f / 9f
                tvThresholdConverted.text = String.format(Locale.US, "(≈ %.1f °C)", c)
            } else {
                val f = (inputVal * 9f / 5f) + 32f
                tvThresholdConverted.text = String.format(Locale.US, "(≈ %.1f °F)", f)
            }
        }

        if (currentUnit == SshCollector.UNIT_FAHRENHEIT) {
            rbUnitFahrenheit.isChecked = true
            val initialF = (savedThresholdC * 9f / 5f) + 32f
            etThreshold.setText(String.format(Locale.US, "%.1f", initialF))
            tvThresholdUnit.text = "°F"
            updateThresholdConversion(initialF, isFahrenheit = true)
        } else {
            rbUnitCelsius.isChecked = true
            etThreshold.setText(String.format(Locale.US, "%.1f", savedThresholdC))
            tvThresholdUnit.text = "°C"
            updateThresholdConversion(savedThresholdC, isFahrenheit = false)
        }

        rgTempUnit.setOnCheckedChangeListener { _, checkedId ->
            val isF = checkedId == R.id.rbUnitFahrenheit
            val curVal = etThreshold.text.toString().trim().toFloatOrNull()
            if (curVal != null) {
                if (isF) {
                    val f = (curVal * 9f / 5f) + 32f
                    etThreshold.setText(String.format(Locale.US, "%.1f", f))
                    tvThresholdUnit.text = "°F"
                    updateThresholdConversion(f, true)
                } else {
                    val c = (curVal - 32f) * 5f / 9f
                    etThreshold.setText(String.format(Locale.US, "%.1f", c))
                    tvThresholdUnit.text = "°C"
                    updateThresholdConversion(c, false)
                }
            } else {
                tvThresholdUnit.text = if (isF) "°F" else "°C"
            }
        }

        etThreshold.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val v = s?.toString()?.trim()?.toFloatOrNull()
                updateThresholdConversion(v, rbUnitFahrenheit.isChecked)
            }
        })

        when (prefs.getString(SshCollector.KEY_THEME_MODE, SshCollector.THEME_SYSTEM)) {
            SshCollector.THEME_LIGHT -> rbThemeLight.isChecked = true
            SshCollector.THEME_DARK -> rbThemeDark.isChecked = true
            SshCollector.THEME_OLED -> rbThemeOled.isChecked = true
            else -> rbThemeSystem.isChecked = true
        }

        btnTestNotification.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            checkAndRequestNotificationPermission()
            val entered = etThreshold.text.toString().trim().toFloatOrNull() ?: SshCollector.DEFAULT_ALERT_THRESHOLD.toFloat()
            val thresholdC = if (rbUnitFahrenheit.isChecked) (entered - 32f) * 5f / 9f else entered
            val sample = TelemetryRepository.getLatestSample(this) ?: TelemetrySample(
                timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
                opticTemp = 42.8,
                cpu0Temp = 57.0,
                cpu1Temp = 55.4,
                ploam = "O5.1",
                rxPower = -22.1,
                txPower = 4.5,
                biasMa = 14.0,
                pingMs = 7.0
            )
            NotificationHelper.sendThermalAlert(this, sample, thresholdC.toDouble(), isTest = true)
            Toast.makeText(this, "Push notification sent! Check your notification shade.", Toast.LENGTH_SHORT).show()
        }

        btnThresholdInfo.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Push Notifications Architecture")
                .setMessage(
                    "Direct SSH Mode:\n" +
                        "On-device thermal trip alerts trigger directly on this phone via background workers.\n\n" +
                        "macOS, Windows, & Linux Server Modes:\n" +
                        "Telemetry collection and critical alerts run 24/7 on your dedicated host service even when your phone is asleep, closed, or off-network."
                )
                .setPositiveButton("Got It", null)
                .show()
        }

        btnLoadMacKey.text = "Paste from Clipboard"
        btnLoadMacKey.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!clipText.isNullOrEmpty()) {
                etSshKey.setText(clipText)
                Toast.makeText(this, "Pasted SSH key from clipboard", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            }
        }

        btnTest.setOnClickListener {
            val host = etHost.text.toString().trim().ifEmpty { SshCollector.DEFAULT_HOST }
            val port = etPort.text.toString().trim().toIntOrNull() ?: SshCollector.DEFAULT_PORT
            val user = etUser.text.toString().trim().ifEmpty { SshCollector.DEFAULT_USER }
            val pass = etPassword.text.toString()
            val key = etSshKey.text.toString().trim()

            if (!persistCredentialsSafely(host, port, user, pass, key)) return@setOnClickListener

            btnTest.isEnabled = false
            btnTest.text = "Testing..."

            lifecycleScope.launch(Dispatchers.IO) {
                val res = SshCollector.testConnection(this@MainActivity)
                withContext(Dispatchers.Main) {
                    btnTest.isEnabled = true
                    btnTest.text = "Test Connection"
                    refreshKnownHostsLabel()
                    if (res.isSuccess) {
                        Toast.makeText(this@MainActivity, res.getOrThrow(), Toast.LENGTH_LONG).show()
                    } else {
                        showErrorDetailsDialog()
                    }
                }
            }
        }

        fun saveAndApplySettings() {
            val chosenMode = when {
                rbMacServer.isChecked -> SshCollector.MODE_MAC_SERVER
                rbWinServer.isChecked -> SshCollector.MODE_WIN_SERVER
                rbLinuxServer.isChecked -> SshCollector.MODE_LINUX_SERVER
                rbDemo.isChecked -> SshCollector.MODE_DEMO
                rbOffline.isChecked -> SshCollector.MODE_OFFLINE
                else -> SshCollector.MODE_SSH
            }

            val devName = etDeviceName.text.toString().trim().ifEmpty { SshCollector.DEFAULT_DEVICE_NAME }
            val selectedEntry = portEntries.getOrNull(spSfp.selectedItemPosition)
            val (chosenIface, ifaceLabel) = if (selectedEntry == null || selectedEntry.isCustom) {
                val c = etCustomSfp.text.toString().trim().ifEmpty { "eth6" }
                Pair(c, "$c SFP+")
            } else {
                Pair(selectedEntry.iface, selectedEntry.shortLabel)
            }

            val host = etHost.text.toString().trim().ifEmpty { SshCollector.DEFAULT_HOST }
            val port = etPort.text.toString().trim().toIntOrNull() ?: SshCollector.DEFAULT_PORT
            val user = etUser.text.toString().trim().ifEmpty { SshCollector.DEFAULT_USER }
            val pass = etPassword.text.toString()
            val key = etSshKey.text.toString().trim()
            val serverToken = etServerApiToken.text.toString().trim()
            captureCurrentServerDraft()

            // Validate collector server URL security policy immediately when saving a Server mode
            if (chosenMode == SshCollector.MODE_MAC_SERVER || chosenMode == SshCollector.MODE_WIN_SERVER || chosenMode == SshCollector.MODE_LINUX_SERVER) {
                val activeUrl = when (chosenMode) {
                    SshCollector.MODE_WIN_SERVER -> winUrlDraft
                    SshCollector.MODE_LINUX_SERVER -> linuxUrlDraft
                    else -> macUrlDraft
                }
                try {
                    CollectorHttpClient.validateCollectorBaseUrl(activeUrl)
                } catch (se: SecurityException) {
                    Toast.makeText(this, se.message, Toast.LENGTH_LONG).show()
                    return
                }
            }

            val encPass = CryptoHelper.encryptOrNull(pass)
            val encKey = CryptoHelper.encryptOrNull(key)
            val encToken = CryptoHelper.encryptOrNull(serverToken)
            if (encPass == null || encKey == null || encToken == null) {
                Toast.makeText(this, "Android Keystore error: refused to store unencrypted credentials", Toast.LENGTH_LONG).show()
                return
            }

            val enteredThreshold = etThreshold.text.toString().trim().toFloatOrNull() ?: SshCollector.DEFAULT_ALERT_THRESHOLD.toFloat()
            val thresholdC = if (rbUnitFahrenheit.isChecked) {
                (enteredThreshold - 32f) * 5f / 9f
            } else {
                enteredThreshold
            }

            val (chosenTarget, targetLabel) = when (spPing.selectedItemPosition) {
                0 -> Pair("1.1.1.1", "1.1.1.1 (Cloudflare)")
                1 -> Pair("8.8.8.8", "8.8.8.8 (Google)")
                2 -> Pair("9.9.9.9", "9.9.9.9 (Quad9)")
                else -> {
                    val custom = etCustomPing.text.toString().trim()
                    if (custom.isNotEmpty()) Pair(custom, custom) else Pair("1.1.1.1", "1.1.1.1 (Cloudflare)")
                }
            }

            val intervalMin = when (spInterval.selectedItemPosition) {
                0 -> 1
                1 -> 5
                2 -> 10
                3 -> 15
                4 -> 30
                else -> {
                    etCustomInterval.text.toString().trim().toIntOrNull()?.coerceIn(1, 1440)
                        ?: SshCollector.DEFAULT_BG_INTERVAL_MIN
                }
            }

            val chosenUnit = if (rbUnitFahrenheit.isChecked) SshCollector.UNIT_FAHRENHEIT else SshCollector.UNIT_CELSIUS
            val chosenTheme = when {
                rbThemeLight.isChecked -> SshCollector.THEME_LIGHT
                rbThemeDark.isChecked -> SshCollector.THEME_DARK
                rbThemeOled.isChecked -> SshCollector.THEME_OLED
                else -> SshCollector.THEME_SYSTEM
            }

            val oldTheme = prefs.getString(SshCollector.KEY_THEME_MODE, SshCollector.THEME_SYSTEM)

            prefs.edit {
                putString(SshCollector.KEY_DEVICE_NAME, devName)
                putString(SshCollector.KEY_SFP_INTERFACE, chosenIface)
                putString(SshCollector.KEY_SFP_PORT_LABEL, ifaceLabel)
                putString(SshCollector.KEY_COLLECTION_MODE, chosenMode)
                putString(SshCollector.KEY_GATEWAY_HOST, host)
                putInt(SshCollector.KEY_GATEWAY_PORT, port)
                putString(SshCollector.KEY_GATEWAY_USER, user)
                putString(SshCollector.KEY_GATEWAY_PASSWORD, encPass)
                putString(SshCollector.KEY_GATEWAY_SSH_KEY, encKey)
                putBoolean(SshCollector.KEY_PON_STICK_AUTO_IP, cbPonStickAutoIp.isChecked)
                putString(SshCollector.KEY_MAC_SERVER_URL, macUrlDraft)
                putString(SshCollector.KEY_WIN_SERVER_URL, winUrlDraft)
                putString(SshCollector.KEY_LINUX_SERVER_URL, linuxUrlDraft)
                putString(SshCollector.KEY_SERVER_API_TOKEN, encToken)
                when (chosenMode) {
                    SshCollector.MODE_WIN_SERVER -> putString(SshCollector.KEY_SERVER_URL, winUrlDraft)
                    SshCollector.MODE_LINUX_SERVER -> putString(SshCollector.KEY_SERVER_URL, linuxUrlDraft)
                    SshCollector.MODE_MAC_SERVER -> putString(SshCollector.KEY_SERVER_URL, macUrlDraft)
                }
                putString(SshCollector.KEY_PING_TARGET, chosenTarget)
                putString(SshCollector.KEY_PING_TARGET_LABEL, targetLabel)
                putBoolean(SshCollector.KEY_BG_ENABLED, cbBg.isChecked)
                putInt(SshCollector.KEY_BG_INTERVAL_MIN, intervalMin)
                putFloat(SshCollector.KEY_ALERT_THRESHOLD, thresholdC)
                putString(SshCollector.KEY_TEMP_UNIT, chosenUnit)
                putString(SshCollector.KEY_THEME_MODE, chosenTheme)
            }

            if (chosenMode != SshCollector.MODE_SSH) {
                SshCollector.closePooledSession()
            }

            isShowingFirstLaunchDialog = false
            hasPerformedInitialRefresh = true
            loadedCacheKey = null
            updateUnitButtonLabel()
            updateStatusBadgeForMode()
            restartForegroundAutoRefresh()
            HotBoiApp.rescheduleBackgroundWork(this)

            if (oldTheme != chosenTheme) {
                when (chosenTheme) {
                    SshCollector.THEME_LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                    SshCollector.THEME_DARK, SshCollector.THEME_OLED -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                    else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                }
                applyNativeThemeColors()
            }

            dialog.dismiss()
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()

            hasPromptedPingMismatch = false
            injectTelemetryIntoWebView()
            HotBoiWidgetProvider.updateAllWidgets(this)
            triggerDataRefresh(isSilent = false)
        }

        btnQuickStartDemo.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            prefs.edit {
                putString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_DEMO)
            }
            SshCollector.closePooledSession()
            isShowingFirstLaunchDialog = false
            hasPerformedInitialRefresh = true
            loadedCacheKey = null
            binding.btnErrorLog.visibility = View.GONE
            updateStatusBadgeForMode()
            restartForegroundAutoRefresh()
            HotBoiApp.rescheduleBackgroundWork(this)
            dialog.dismiss()
            injectTelemetryIntoWebView()
            triggerDataRefresh(isSilent = false)
            Toast.makeText(this, "Live Demo Mode active (simulated SFP+ gateway)", Toast.LENGTH_SHORT).show()
        }

        btnSaveSettingsBottom.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            saveAndApplySettings()
        }
        btnCancelSettings.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            isShowingFirstLaunchDialog = false
            dialog.dismiss()
        }
        dialog.setOnCancelListener {
            isShowingFirstLaunchDialog = false
        }

        dialog.show()
        ViewCompat.requestApplyInsets(dialogView)
    }

    private fun requestPinThermalWidget() {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, HotBoiWidgetProvider::class.java)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            val refreshCallback = Intent(this, HotBoiWidgetProvider::class.java).apply {
                action = HotBoiWidgetProvider.ACTION_WIDGET_REFRESH
            }
            val successPi = PendingIntent.getBroadcast(
                this,
                2005,
                refreshCallback,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val requested = appWidgetManager.requestPinAppWidget(provider, null, successPi)
            if (!requested) {
                Toast.makeText(this, "Long-press your Home Screen → Widgets → HotBoi to add the widget", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "Long-press your Home Screen → Widgets → HotBoi to add the widget", Toast.LENGTH_LONG).show()
        }
    }

    private var adView: com.google.android.gms.ads.AdView? = null

    private fun setupAds() {
        if (!BuildConfig.SHOW_ADS) return
        try {
            val banner = com.google.android.gms.ads.AdView(this).apply {
                setAdSize(com.google.android.gms.ads.AdSize.BANNER)
                adUnitId = BuildConfig.ADMOB_BANNER_UNIT_ID
                adListener = object : com.google.android.gms.ads.AdListener() {
                    override fun onAdLoaded() {
                        if (!isFinishing && !isDestroyed && binding.adContainer.visibility != View.VISIBLE) {
                            binding.adContainer.visibility = View.VISIBLE
                            ViewCompat.requestApplyInsets(binding.rootLayout)
                        }
                    }

                    override fun onAdFailedToLoad(error: com.google.android.gms.ads.LoadAdError) {
                        if (!isFinishing && !isDestroyed && binding.adContainer.visibility != View.GONE) {
                            binding.adContainer.visibility = View.GONE
                            ViewCompat.requestApplyInsets(binding.rootLayout)
                        }
                    }
                }
            }
            adView = banner
            binding.adContainer.removeAllViews()
            binding.adContainer.addView(
                banner,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_HORIZONTAL
                )
            )
            binding.adContainer.visibility = View.GONE
            ViewCompat.requestApplyInsets(binding.rootLayout)
            val adRequest = com.google.android.gms.ads.AdRequest.Builder().build()
            banner.loadAd(adRequest)
        } catch (e: Exception) {
            Log.e("HotBoi", "Failed to load AdView", e)
        }
    }

    override fun onResume() {
        super.onResume()
        adView?.resume()
        binding.webView.onResume()
        binding.webView.resumeTimers()
        updateUnitButtonLabel()
        applyNativeThemeColors()
        refreshHandler.postDelayed(autoRefreshRunnable, currentAutoRefreshIntervalMs())
    }

    override fun onPause() {
        super.onPause()
        refreshHandler.removeCallbacks(autoRefreshRunnable)
        binding.webView.onPause()
        binding.webView.pauseTimers()
        adView?.pause()
    }

    override fun onStop() {
        super.onStop()
        SshCollector.closePooledSession()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            (binding.webView.parent as? ViewGroup)?.removeView(binding.webView)
            binding.webView.stopLoading()
            binding.webView.destroy()
        } catch (e: Exception) {
            Log.e("HotBoi", "Failed to destroy WebView", e)
        }
        try {
            adView?.destroy()
            adView = null
        } catch (e: Exception) {
            Log.e("HotBoi", "Failed to destroy AdView", e)
        }
    }
}
