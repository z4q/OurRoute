package my.ourtech.route

import androidx.compose.ui.res.stringResource
import androidx.core.content.edit

import android.annotation.SuppressLint
import android.Manifest
import android.app.NotificationManager
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.widget.ImageView
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import android.net.Uri
import androidx.core.net.toUri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.content.res.Configuration
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.registerForAuthenticationResult
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class AppChoice(val name: String, val packageName: String)
private data class AppInventorySnapshot(val apps: List<AppChoice>, val lastUsed: Map<String, Long>)
private data class PendingImport(val name: String, val config: String, val missingDns: Boolean)
private data class PendingConnection(val config: String, val packages: Set<String>, val launchPackage: String?, val mode: ApplicationRoutingMode)

class MainActivity : ComponentActivity() {
    private var profile by mutableStateOf<String?>(null)
    private var profiles by mutableStateOf(ProfileCatalog(null, emptyList()))
    private var presets by mutableStateOf(emptyList<RoutingPreset>())
    private var favoriteApps by mutableStateOf(emptySet<String>())
    private var favoriteProfiles by mutableStateOf(emptySet<String>())
    private var profileBusy by mutableStateOf(true)
    private var profileOperationId = 0
    private var pendingImport by mutableStateOf<PendingImport?>(null)
    private var duplicateProfile by mutableStateOf<StoredProfile?>(null)
    private var selected by mutableStateOf(setOf<String>())
    private var routingMode by mutableStateOf(ApplicationRoutingMode.INCLUDE_SELECTED)
    private var autoReconnect by mutableStateOf(true)
    private var connectTimeoutSeconds by mutableIntStateOf(30)
    private var appearanceMode by mutableStateOf("system")
    private var rememberPreferredDisplay by mutableStateOf(false)
    private var preferredDisplayName: String? = null
    private var displayPreferenceApplied = false
    private var pendingRoutingWarning by mutableStateOf<PendingConnection?>(null)
    private var pendingPresetSwitch by mutableStateOf<RoutingPreset?>(null)
    private var apps by mutableStateOf(listOf<AppChoice>())
    private var appLastUsed by mutableStateOf(emptyMap<String, Long>())
    private var usageAccessEnabled by mutableStateOf(false)
    private var appsLoading by mutableStateOf(true)
    private var appsAvailable by mutableStateOf(false)
    private var appLoadGeneration = 0
    private var notificationsEnabled by mutableStateOf(true)
    private var termsAccepted by mutableStateOf(false)
    private var showTermsPrompt by mutableStateOf(false)
    private var termsDeclinedThisSession = false
    private var showAppInventoryDisclosure by mutableStateOf(false)
    private var appInventoryDisclosureDeclinedThisSession = false
    private var appLockEnabled by mutableStateOf(false)
    private var appLocked by mutableStateOf(false)
    private var appLockEnablePending by mutableStateOf(false)
    private var appLockAuthenticationInFlight = false
    private var appLockNeedsManualRetry = false
    private var appLockMessage by mutableStateOf<String?>(null)
    private val appLockRequest by lazy {
        biometricRequest(title = getString(R.string.app_lock_unlock), Biometric.Fallback.DeviceCredential) {
            setSubtitle(getString(R.string.app_lock_subtitle))
            setMinStrength(Biometric.Strength.Class2)
        }
    }
    private val appLockLauncher = registerForAuthenticationResult(object : AuthenticationResultCallback {
        override fun onAuthResult(result: AuthenticationResult) {
            appLockAuthenticationInFlight = false
            when (result) {
                is AuthenticationResult.Success -> {
                    appLockEnablePending = false
                    appLockEnabled = true
                    appLocked = false
                    appLockNeedsManualRetry = false
                    appLockMessage = null
                    getSharedPreferences("security", MODE_PRIVATE).edit { putBoolean("app_lock_enabled", true) }
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
                else -> {
                    val wasEnabling = appLockEnablePending
                    appLockEnablePending = false
                    appLockEnabled = !wasEnabling && getSharedPreferences("security", MODE_PRIVATE).getBoolean("app_lock_enabled", false)
                    appLocked = appLockEnabled
                    appLockNeedsManualRetry = appLockEnabled
                    appLockMessage = getString(if (wasEnabling) R.string.app_lock_auth_canceled_enable else R.string.app_lock_auth_canceled_unlock)
                    if (wasEnabling) getSharedPreferences("security", MODE_PRIVATE).edit { putBoolean("app_lock_enabled", false) }
                    if (!appLockEnabled) window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        override fun onAuthAttemptFailed() {
            appLockMessage = getString(R.string.app_lock_no_match)
        }
    })
    private var otherDisplays by mutableStateOf<List<Display>>(emptyList())
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            refreshDisplays()
            displayPreferenceApplied = false
        }
        override fun onDisplayRemoved(displayId: Int) = refreshDisplays()
        override fun onDisplayChanged(displayId: Int) = refreshDisplays()
    }

    private fun currentDisplay(): Display? = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay

    private fun refreshDisplays() {
        val current = currentDisplay()?.displayId
        otherDisplays = getSystemService(DisplayManager::class.java).displays.filter {
            it.displayId != current && it.state != Display.STATE_OFF && it.flags and Display.FLAG_PRIVATE == 0
        }
    }

    private fun applyPreferredDisplay() {
        if (!PreferredDisplayPolicy.shouldMove(
                rememberPreference = rememberPreferredDisplay,
                alreadyApplied = displayPreferenceApplied,
                currentDisplayName = currentDisplay()?.name,
                preferredDisplayName = preferredDisplayName
            )) return
        displayPreferenceApplied = true
        val target = getSystemService(DisplayManager::class.java).displays.firstOrNull {
            it.name == preferredDisplayName && it.state != Display.STATE_OFF && it.flags and Display.FLAG_PRIVATE == 0
        } ?: return
        if (target.displayId != currentDisplay()?.displayId) moveToDisplay(target, savePreference = false)
    }

    private fun updateRememberPreferredDisplay(enabled: Boolean) {
        val preferences = getSharedPreferences("display_preferences", MODE_PRIVATE)
        if (enabled) {
            val name = currentDisplay()?.name
            rememberPreferredDisplay = name != null
            preferredDisplayName = name
            preferences.edit {
                putBoolean("remember_display", rememberPreferredDisplay)
                    .putString("preferred_display_name", name)
            }
        } else {
            rememberPreferredDisplay = false
            preferredDisplayName = null
            displayPreferenceApplied = true
            preferences.edit { putBoolean("remember_display", false).remove("preferred_display_name") }
        }
    }

    private fun moveToDisplay(target: Display, savePreference: Boolean = true) {
        try {
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(target.displayId).toBundle())
            if (savePreference && rememberPreferredDisplay) {
                preferredDisplayName = target.name
                getSharedPreferences("display_preferences", MODE_PRIVATE).edit {
                    putString("preferred_display_name", target.name)
                }
            }
        } catch (_: SecurityException) {
            message = getString(R.string.msg_this_display_does_not_allow__7f986da7)
        } catch (_: IllegalArgumentException) {
            message = getString(R.string.msg_that_display_is_no_longer_av_2fa2c4aa)
            refreshDisplays()
        }
    }
    private var busy: Boolean
        get() = Connection.busy
        set(value) { Connection.busy = value }
    private var message: String?
        get() = Connection.message
        set(value) { Connection.message = value }

    private val chooseProfile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) lifecycleScope.launch {
            val operation = ++profileOperationId
            profileBusy = true
            try {
                val text = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (out.size() <= 131072) {
                            val n = input.read(buffer, 0, minOf(buffer.size, 131073 - out.size()))
                            if (n < 0) break
                            if (n == 0) continue
                            out.write(buffer, 0, n)
                        }
                        out.toByteArray()
                    } ?: error("Unable to open the file.")
                }
                require(text.size <= 131072) { "Profile is too large." }
                val value = text.toString(Charsets.UTF_8)
                val name = withContext(Dispatchers.IO) { displayName(uri) }
                stageProfileImport(name, value)
            } catch (error: TunnelConfig.UnsupportedProfile) {
                message = ProfileImportErrors.safeMessage(error, getString(R.string.msg_could_not_read_this_wireguar_a0fb89a5), applicationContext)
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message = getString(R.string.msg_could_not_read_this_wireguar_a0fb89a5) }
            finally { if (profileOperationId == operation) profileBusy = false }
        }
    }
    private val chooseQrImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) lifecycleScope.launch {
            val operation = ++profileOperationId
            profileBusy = true
            try {
                val value = withContext(Dispatchers.IO) { decodeQrImage(uri) }
                val name = withContext(Dispatchers.IO) {
                    displayName(uri).removeSuffix(".png").removeSuffix(".jpg").removeSuffix(".jpeg")
                }
                stageProfileImport(name, value)
            } catch (error: TunnelConfig.UnsupportedProfile) {
                message = ProfileImportErrors.safeMessage(error, getString(R.string.msg_could_not_import_this_wiregu_6067a2a7), applicationContext)
            } catch (error: QrProfileDecoder.InvalidQrCode) {
                message = getString(error.messageResId)
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            // Parser exceptions can contain source text. Never surface raw parse
            // messages from an imported configuration because they may include keys.
            catch (error: Exception) { message = ProfileImportErrors.safeMessage(error, getString(R.string.msg_could_not_read_a_valid_wireg_5d5a361c), applicationContext) }
            finally { if (profileOperationId == operation) profileBusy = false }
        }
    }
    private val scanQrWithCamera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val config = result.data?.getStringExtra(WireGuardQrScannerActivity.EXTRA_CONFIGURATION)
            if (config.isNullOrBlank()) message = getString(R.string.msg_the_qr_scan_did_not_return_a_2584b6e4)
            else reviewImportedProfile(getString(R.string.profile_name_scanned), config)
        } else {
            result.data?.getStringExtra(WireGuardQrScannerActivity.EXTRA_ERROR)?.let { message = it }
        }
    }
    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCameraScanner()
        else message = getString(R.string.msg_camera_access_was_not_grante_90706164)
    }
    private val authorizeVpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pendingProfile = Connection.pendingProfile
        val pendingApps = Connection.pendingApps
        val pendingLaunchPackage = Connection.pendingLaunchPackage
        val pendingRoutingMode = Connection.pendingRoutingMode
        Connection.pendingProfile = null
        Connection.pendingApps = emptySet()
        Connection.pendingLaunchPackage = null
        Connection.pendingRoutingMode = ApplicationRoutingMode.INCLUDE_SELECTED
        if (!requireCurrentTerms()) return@registerForActivityResult
        if (result.resultCode != RESULT_OK) message = getString(R.string.msg_vpn_permission_was_not_grant_13fd4712)
        else if (pendingProfile == null) message = getString(R.string.msg_please_try_connecting_again_efcf2728)
        else connect(pendingProfile, pendingApps, pendingLaunchPackage, pendingRoutingMode)
    }
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshNotificationStatus()
    }

    override fun onResume() {
        super.onResume()
        appLockEnabled = getSharedPreferences("security", MODE_PRIVATE).getBoolean("app_lock_enabled", false)
        if (appLockEnabled) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            if (appLocked && !appLockAuthenticationInFlight && !appLockNeedsManualRetry) authenticateAppLock(enableAfterSuccess = false)
        }
        termsAccepted = TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion()
        if (!termsAccepted && !termsDeclinedThisSession) showTermsPrompt = true
        if (!termsAccepted) Connection.enforceTermsAcceptance(applicationContext)
        val connectionPreferences = getSharedPreferences("connection", MODE_PRIVATE)
        if (ConnectionRestorePolicy.shouldAttemptFromActivity(
                desired = connectionPreferences.getBoolean("desired_connected", false),
                busy = Connection.busy,
                connected = Connection.connected,
                state = Connection.state
            )
        ) {
            // If Android killed both the process and the sticky service, the
            // foreground dashboard can safely ask the service to restore the
            // saved tunnel. The service enforces both local consent gates.
            Connection.restoreDesiredConnection(applicationContext)
        }
        refreshDisplays()
        applyPreferredDisplay()
        refreshNotificationStatus()
        refreshApps()
    }

    override fun onPause() {
        if (appLockEnabled && !appLockAuthenticationInFlight) {
            appLocked = true
            appLockNeedsManualRetry = false
        }
        super.onPause()
    }

    private fun updateAppLock(enabled: Boolean) {
        if (!enabled) {
            getSharedPreferences("security", MODE_PRIVATE).edit { putBoolean("app_lock_enabled", false) }
            appLockEnabled = false
            appLockEnablePending = false
            appLocked = false
            appLockNeedsManualRetry = false
            appLockMessage = null
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            return
        }

        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            message = getString(R.string.msg_set_up_a_screen_lock_or_enro_16db3097)
            return
        }
        appLockMessage = null
        authenticateAppLock(enableAfterSuccess = true)
    }

    private fun authenticateAppLock(enableAfterSuccess: Boolean) {
        if (appLockAuthenticationInFlight) return
        appLockAuthenticationInFlight = true
        appLockEnablePending = enableAfterSuccess
        appLocked = true
        appLockNeedsManualRetry = false
        try {
            appLockLauncher.launch(appLockRequest)
        } catch (_: Exception) {
            appLockAuthenticationInFlight = false
            val wasEnabling = appLockEnablePending
            appLockEnablePending = false
            appLocked = appLockEnabled
            appLockNeedsManualRetry = appLockEnabled
            appLockMessage = getString(if (wasEnabling) R.string.app_lock_start_failed_enable else R.string.app_lock_start_failed_unlock)
        }
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        super.onDestroy()
    }

    private fun refreshNotificationStatus() {
        notificationsEnabled = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    private fun enableNotifications() {
        val preferences = getSharedPreferences("notification_permission", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!preferences.getBoolean("requested", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            preferences.edit { putBoolean("requested", true) }
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun requestCameraScan() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            message = getString(R.string.msg_this_device_has_no_camera_ch_1f978354)
        } else if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCameraScanner()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun openCameraScanner() {
        scanQrWithCamera.launch(Intent(this, WireGuardQrScannerActivity::class.java))
    }

    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, null)
        Connection.appContext = applicationContext
        if (Connection.backend == null) Connection.backend = GoBackend(applicationContext)
        termsAccepted = TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion()
        showTermsPrompt = !termsAccepted
        if (!termsAccepted) Connection.enforceTermsAcceptance(applicationContext)
        selected = getSharedPreferences("selection", MODE_PRIVATE).getStringSet("packages", emptySet())?.toSet() ?: emptySet()
        routingMode = ApplicationRoutingMode.fromStored(getSharedPreferences("selection", MODE_PRIVATE).getString("routing_mode", null))
        autoReconnect = getSharedPreferences("connection", MODE_PRIVATE).getBoolean("auto_reconnect", true)
        connectTimeoutSeconds = getSharedPreferences("connection", MODE_PRIVATE).getInt("connect_timeout_seconds", 30).coerceIn(15, 60)
        appearanceMode = getSharedPreferences("appearance", MODE_PRIVATE).getString("mode", "system") ?: "system"
        val displayPreferences = getSharedPreferences("display_preferences", MODE_PRIVATE)
        rememberPreferredDisplay = displayPreferences.getBoolean("remember_display", false)
        preferredDisplayName = displayPreferences.getString("preferred_display_name", null)
        appLockEnabled = getSharedPreferences("security", MODE_PRIVATE).getBoolean("app_lock_enabled", false)
        appLocked = appLockEnabled
        val favorites = getSharedPreferences("favorites", MODE_PRIVATE)
        favoriteApps = favorites.getStringSet("apps", emptySet())?.toSet() ?: emptySet()
        favoriteProfiles = favorites.getStringSet("profiles", emptySet())?.toSet() ?: emptySet()
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().read() } }
            catch (_: Exception) { message = getString(R.string.msg_could_not_load_routing_prese_0260dbbf) }
        }
        lifecycleScope.launch {
            try {
                Connection.responseBenchmarks = withContext(Dispatchers.IO) {
                    HandshakeResponseBenchmarkStore(ProfileVault(applicationContext, "handshake-benchmarks.enc", "ourroute-handshake-benchmarks-v1")).read()
                }
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message = getString(R.string.msg_could_not_read_saved_server__1bfbdd50) }
        }
        val loadOperation = profileOperationId
        lifecycleScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) { ProfileStore(ProfileVault(applicationContext)).read() }
                if (profileOperationId == loadOperation) {
                    applyProfiles(catalog)
                    Connection.activeProfileId = catalog.activeId
                }
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) {
                if (profileOperationId == loadOperation) message = getString(R.string.msg_could_not_load_the_saved_pro_6c9854ac)
            }
            finally { if (profileOperationId == loadOperation) profileBusy = false }
        }
        setContent {
            val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            val appVersionName = remember { runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: getString(R.string.common_unknown) }.getOrDefault(getString(R.string.common_unknown)) }
            val appVersionCode = remember { runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0)) }.getOrDefault(0L) }
            val connectionStatus = when (Connection.state) {
                Connection.State.DISCONNECTED -> R.string.state_vpn_disconnected
                Connection.State.CONNECTING -> R.string.state_connecting
                Connection.State.AWAITING_HANDSHAKE -> R.string.state_tunnel_awaiting_handshake
                Connection.State.CONNECTED -> R.string.state_vpn_connected
                Connection.State.DEGRADED -> R.string.state_vpn_degraded
                Connection.State.RECONNECTING -> R.string.state_reconnecting
                Connection.State.INTERRUPTED -> R.string.state_vpn_interrupted
                Connection.State.CONNECTION_FAILED -> R.string.state_connection_failed
            }
            var page by rememberSaveable { mutableStateOf("Home") }
            var search by rememberSaveable { mutableStateOf("") }
            var showPasteDialog by rememberSaveable { mutableStateOf(false) }
            var gameLaunchPackage by rememberSaveable { mutableStateOf(selected.firstOrNull().orEmpty()) }
            val routedAppPackages = remember(apps, selected, routingMode) {
                ApplicationRoutingPolicy.routedPackages(
                    allPackages = apps.map { it.packageName }.toSet(),
                    configuredPackages = selected,
                    mode = routingMode
                )
            }
            LaunchedEffect(routedAppPackages) {
                if (gameLaunchPackage !in routedAppPackages) gameLaunchPackage = routedAppPackages.firstOrNull().orEmpty()
            }
            var showLicenses by remember { mutableStateOf(false) }
            var showTermsFromSettings by rememberSaveable { mutableStateOf(false) }
            var showAppInventoryAccessSettings by rememberSaveable { mutableStateOf(false) }
            var showAppInventoryWithdrawConfirmation by rememberSaveable { mutableStateOf(false) }
            var legalDocument by rememberSaveable { mutableStateOf<String?>(null) }
            var showResetConfirmation by rememberSaveable { mutableStateOf(false) }
            var licenseText by remember { mutableStateOf("") }
            LaunchedEffect(showLicenses) {
                if (showLicenses && licenseText.isEmpty()) {
                    licenseText = withContext(Dispatchers.IO) {
                        listOf("THIRD_PARTY_NOTICES.txt", "RUNTIME_COMPONENTS.txt", "licenses/Apache-2.0.txt", "licenses/wireguard-go-MIT.txt", "licenses/go-BSD-3-Clause.txt", "licenses/go-PATENTS.txt", "licenses/desugar-jdk-gpl2-classpath.txt")
                            .joinToString("\n\n") { name -> "$name\n\n" + assets.open(name).bufferedReader().use { it.readText() } }
                    }
                }
            }
            val visibleApps = remember(apps, selected, search, favoriteApps, appLastUsed) {
                apps.filter { it.name.contains(search, ignoreCase = true) || it.packageName.contains(search, ignoreCase = true) }
                    .sortedWith(compareByDescending<AppChoice> { it.packageName in favoriteApps }
                        .thenByDescending { appLastUsed[it.packageName] ?: 0L }
                        .thenByDescending { it.packageName in selected }
                        .thenBy { it.name.lowercase() })
            }
            LaunchedEffect(Connection.recentHandshake, Connection.launchAfterHandshake, Connection.showOpenAppsAfterHandshake) {
                if (Connection.recentHandshake && Connection.connected) {
                    val launchPackage = Connection.launchAfterHandshake
                    if (launchPackage != null) {
                        Connection.launchAfterHandshake = null
                        launchGame(launchPackage)
                        Connection.showOpenAppsAfterHandshake = false
                    } else if (Connection.showOpenAppsAfterHandshake) {
                        Connection.showOpenAppsAfterHandshake = false
                        Connection.showOpenApps = true
                    }
                }
            }
            val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_NO
            val darkAppearance = when (appearanceMode) { "light" -> false; "dark", "amoled" -> true; else -> systemDark }
            val appColorScheme = when (appearanceMode) {
                "light" -> lightColorScheme(primary = Color(0xFF294FC1), background = Color(0xFFF6F7FB), surface = Color.White, surfaceVariant = Color(0xFFE8EBF4))
                "amoled" -> darkColorScheme(primary = Color(0xFF9CB5FF), onPrimary = Color(0xFF071541), background = Color.Black, surface = Color(0xFF050505), surfaceVariant = Color(0xFF151515))
                else -> darkColorScheme(primary = Color(0xFF9CB5FF), onPrimary = Color(0xFF071541), background = Color(0xFF090D16), surface = Color(0xFF151C2B), surfaceVariant = Color(0xFF202B3C))
            }
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkAppearance
                    isAppearanceLightNavigationBars = !darkAppearance
                }
            }
            MaterialTheme(colorScheme = appColorScheme) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        Column(Modifier.background(Color(0xFF101729)).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                        if (page == "Home" || page == "Gaming") {
                            Button(onClick = {
                                if (page == "Gaming") {
                                    val target = gameLaunchPackage
                                    if (target.isNotBlank() && target in routedAppPackages) {
                                        if (Connection.connected && Connection.recentHandshake) launchGame(target)
                                        else if (Connection.connected) {
                                            Connection.launchAfterHandshake = target
                                            Connection.showOpenAppsAfterHandshake = false
                                            message = getString(R.string.msg_waiting_for_a_recent_handsha_b556d1e1)
                                        } else {
                                            val value = profile
                                            val chosen = selected.toSet()
                                            if (value != null && (chosen.isNotEmpty() || routingMode != ApplicationRoutingMode.INCLUDE_SELECTED)) requestConnection(value, chosen, target)
                                        }
                                    }
                                } else if (Connection.connected) disconnect()
                                else {
                                    val value = profile
                                    val chosen = selected.toSet()
                                    if (value != null && (chosen.isNotEmpty() || routingMode != ApplicationRoutingMode.INCLUDE_SELECTED)) requestConnection(value, chosen, null)
                                }
                            }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2460EA), contentColor = Color.White), enabled = !busy && if (page == "Gaming") (gameLaunchPackage in routedAppPackages && if (Connection.connected) true else (!appsLoading && appsAvailable && !profileBusy && profile != null && (selected.isNotEmpty() || routingMode != ApplicationRoutingMode.INCLUDE_SELECTED))) else (Connection.connected || (!appsLoading && appsAvailable && !profileBusy && profile != null && (selected.isNotEmpty() || routingMode != ApplicationRoutingMode.INCLUDE_SELECTED)))) {
                                if (busy) { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                                Text(
                                    if (busy) stringResource(R.string.ui_working_13b7bfca)
                                    else if (page == "Gaming") if (Connection.connected && Connection.recentHandshake) stringResource(R.string.ui_launch_1_s_81341850, apps.firstOrNull { it.packageName == gameLaunchPackage }?.name ?: getString(R.string.common_game)) else if (Connection.connected) stringResource(R.string.ui_waiting_for_handshake_1d82d4f3) else stringResource(R.string.ui_connect_launch_game_414b3c7f)
                                    else if (Connection.connected) stringResource(R.string.ui_disconnect_ed28e068) else if (Connection.state == Connection.State.CONNECTION_FAILED) stringResource(R.string.ui_retry_vpn_55925de5) else stringResource(R.string.ui_connect_vpn_b1052dff),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (Connection.connected && Connection.state == Connection.State.DEGRADED) {
                        TextButton(onClick = { manualReconnect() }, enabled = !busy, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_reconnect_tunnel_3c68daef)) }
                        }
                        NavigationBar(containerColor = MaterialTheme.colorScheme.background, windowInsets = WindowInsets(0, 0, 0, 0)) {
                            listOf(
                                Triple("Home", R.string.nav_home, Icons.Default.Home),
                                Triple("Gaming", R.string.nav_gaming, Icons.Default.Settings),
                                Triple("Apps", R.string.nav_apps, Icons.AutoMirrored.Filled.List),
                                Triple("Profiles", R.string.nav_profiles, Icons.Default.AccountBox),
                                Triple("Settings", R.string.nav_settings, Icons.Default.Settings)
                            ).forEach { (route, labelRes, icon) ->
                                NavigationBarItem(selected = page == route, onClick = {
                                    page = route
                                    if (route == "Apps" && !AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()) {
                                        appInventoryDisclosureDeclinedThisSession = false
                                        refreshApps()
                                    }
                                }, icon = { if (route == "Gaming") Text("🎮") else Icon(icon, contentDescription = null) }, label = { Text(stringResource(labelRes)) }, modifier = Modifier.ourRouteDpadFocusRing(), colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary, selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.onSurface, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                        }
                        }
                    }
                ) { innerPadding ->
                Surface(modifier = Modifier.fillMaxSize().padding(innerPadding), color = MaterialTheme.colorScheme.background) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding(),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item { Column(verticalArrangement = Arrangement.spacedBy(if (page == "Gaming") 8.dp else 12.dp)) {
                        if (page == "Gaming") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.ui_gaming_mode_b1976f38), style = MaterialTheme.typography.labelLarge, color = Color(0xFF9DB4FF), fontWeight = FontWeight.Bold)
                                TextButton(onClick = { page = "Settings" }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_settings_c7f73bb5)) }
                            }
                        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF344FC4), modifier = Modifier.size(40.dp)) {
                                    Image(painter = painterResource(R.drawable.ourroute_icon), contentDescription = null, modifier = Modifier.fillMaxSize())
                                }
                                Column {
                                    Text(stringResource(R.string.ui_ourroute_c72373e7), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(stringResource(R.string.ui_your_route_your_rules_9f4339ee), style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E9BB1))
                                }
                            }
                            TextButton(onClick = { page = "Settings" }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_settings_c7f73bb5)) }
                        }
                        if (page != "Home") message?.let { notice ->
                            Surface(color = Color(0xFF38281F), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(notice, modifier = Modifier.padding(16.dp), color = Color(0xFFFFD8B4), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (page == "Home") {
                        if (landscape) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(24.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF1A2D69), Color(0xFF10172C)))).fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(shape = CircleShape, color = Color(0xFF22365F), modifier = Modifier.size(if (landscape) 48.dp else 68.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Canvas(Modifier.size(30.dp)) {
                                            val stroke = 3.dp.toPx()
                                            drawArc(Color(0xFFBBCDFF), -48f, 276f, false, topLeft = Offset(size.width * .12f, size.height * .15f), size = Size(size.width * .76f, size.height * .76f), style = Stroke(stroke, cap = StrokeCap.Round))
                                            drawLine(Color(0xFFBBCDFF), Offset(size.width / 2, size.height * .05f), Offset(size.width / 2, size.height * .52f), strokeWidth = stroke, cap = StrokeCap.Round)
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.size(9.dp).background(if (Connection.connected && Connection.recentHandshake) Color(0xFF62DDA9) else Color(0xFFFFB86C), CircleShape))
                                    Text(stringResource(connectionStatus), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    when (Connection.state) {
                                        Connection.State.DISCONNECTED -> stringResource(R.string.ui_choose_a_profile_and_the_apps__47e5fadb)
                                        Connection.State.CONNECTING -> stringResource(R.string.ui_starting_the_vpn_service_4114b8c5)
                                        Connection.State.AWAITING_HANDSHAKE -> stringResource(R.string.ui_tunnel_interface_is_active_wai_98e1e94b)
                                        Connection.State.CONNECTED -> stringResource(R.string.ui_routing_app_traffic_through_th_17e3facd)
                                        Connection.State.DEGRADED -> stringResource(R.string.ui_no_recent_wireguard_handshake__c737baa4)
                                        Connection.State.RECONNECTING -> stringResource(R.string.ui_rechecking_the_tunnel_after_a__f7f484bd)
                                        Connection.State.INTERRUPTED -> stringResource(R.string.ui_the_vpn_was_interrupted_select_2c51f85f)
                                        Connection.State.CONNECTION_FAILED -> stringResource(R.string.ui_the_vpn_could_not_be_establish_788ac9d6)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD0D9EF), textAlign = TextAlign.Center
                                )
                                message?.let { Text(it, color = Color(0xFFFFD8B4), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
                            }
                        }
                        if (page == "Home") {
                            ApplicationRoutingModeSelector(
                                mode = routingMode,
                                enabled = !busy && !Connection.connected,
                                onChange = { mode ->
                                    routingMode = mode
                                    getSharedPreferences("selection", MODE_PRIVATE).edit { putString("routing_mode", mode.name) }
                                }
                            )
                            HomePresetQuickConnect(presets = presets, enabled = !busy && !profileBusy, connected = Connection.connected, onConnect = { usePreset(it) })
                        }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(onClick = { page = "Profiles" }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                        Column(Modifier.padding(16.dp)) {
                                            Text(stringResource(R.string.ui_vpn_profile_a863ec39), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(if (profileBusy) stringResource(R.string.ui_loading_33ce4174) else profiles.active?.name ?: stringResource(R.string.ui_import_a_profile_c5e5915c), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(stringResource(routingMode.labelRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(if (routingMode == ApplicationRoutingMode.ALL_APPS) stringResource(R.string.ui_all_eligible_apps_use_the_vpn_951ff6f6) else stringResource(R.string.ui_1_s_0de1f6d8, stringResource(if (routingMode == ApplicationRoutingMode.INCLUDE_SELECTED) R.string.common_included else R.string.common_excluded)) + apps.filter { it.packageName in selected }.take(2).joinToString(", ") { it.name }.ifEmpty { stringResource(R.string.ui_no_apps_selected_e3b4e17d) }, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = { page = "Apps" }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_manage_apps_5b7111cd)) }
                                        }
                                    }
                                }
                            }
                        } else {
                        Surface(shape = RoundedCornerShape(24.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF1A2D69), Color(0xFF10172C)))).fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = CircleShape, color = Color(0xFF22365F), modifier = Modifier.size(68.dp)) {
                                    Box(contentAlignment = Alignment.Center) { Canvas(Modifier.size(30.dp)) { val stroke = 3.dp.toPx(); drawArc(Color(0xFFBBCDFF), -48f, 276f, false, topLeft = Offset(size.width * .12f, size.height * .15f), size = Size(size.width * .76f, size.height * .76f), style = Stroke(stroke, cap = StrokeCap.Round)); drawLine(Color(0xFFBBCDFF), Offset(size.width / 2, size.height * .05f), Offset(size.width / 2, size.height * .52f), strokeWidth = stroke, cap = StrokeCap.Round) } }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.size(9.dp).background(if (Connection.connected && Connection.recentHandshake) Color(0xFF62DDA9) else Color(0xFFFFB86C), CircleShape)); Text(stringResource(connectionStatus), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) }
                                Text(if (!Connection.connected) stringResource(R.string.ui_choose_a_profile_and_the_apps__47e5fadb) else if (!Connection.recentHandshake) stringResource(R.string.ui_no_recent_server_handshake_44481bb0) else stringResource(R.string.ui_routing_your_selected_apps_thr_6ec519a9), style = MaterialTheme.typography.bodySmall, color = Color(0xFFD0D9EF), textAlign = TextAlign.Center)
                                message?.let { Text(it, color = Color(0xFFFFD8B4), textAlign = TextAlign.Center) }
                            }
                        }
                        }
                        }
                        if (page == "Settings" && !notificationsEnabled) {
                            TextButton(onClick = { enableNotifications() }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_enable_connection_notification_932afa6d)) }
                        }
                        if (page == "Home") {
                            Surface(onClick = { page = "Profiles" }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(stringResource(R.string.ui_vpn_profile_a863ec39), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(if (profileBusy) stringResource(R.string.ui_loading_33ce4174) else profiles.active?.name ?: stringResource(R.string.ui_import_a_profile_c5e5915c), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(stringResource(R.string.ui_text_60ecbc7f), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (page == "Profiles") {
                        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ui_your_vpn_profile_92003e9a), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.ui_choose_a_wireguard_configurati_4af9d22d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ProfileControls(
                            catalog = profiles, loading = profileBusy,
                            favorite = profiles.active?.id in favoriteProfiles,
                            onToggleFavorite = { toggleFavoriteProfile() },
                            enabled = !busy && !profileBusy && !Connection.connected,
                            onSelect = { id -> updateProfiles { it.select(id) } },
                            onRename = { id, name -> updateProfiles { it.rename(id, name) } },
                            onDelete = { id ->
                                updateProfiles { it.remove(id) }
                                favoriteProfiles = favoriteProfiles - id
                                getSharedPreferences("favorites", MODE_PRIVATE).edit { putStringSet("profiles", favoriteProfiles) }
                                lifecycleScope.launch {
                                    try {
                                        Connection.responseBenchmarks = withContext(Dispatchers.IO) {
                                            HandshakeResponseBenchmarkStore(ProfileVault(applicationContext, "handshake-benchmarks.enc", "ourroute-handshake-benchmarks-v1")).remove(id)
                                        }
                                    } catch (_: Exception) { message = getString(R.string.msg_profile_removed_but_its_save_70ed4bad) }
                                }
                            }
                        )
                        } }
                        }
                        if (page == "Profiles") {
                            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    ProfileImportMethods(
                                        enabled = !busy && !profileBusy && !Connection.connected,
                                        onFile = { chooseProfile.launch(arrayOf("*/*")) },
                                        onScan = { requestCameraScan() },
                                        onQrImage = { chooseQrImage.launch(arrayOf("image/*")) },
                                        onPaste = { showPasteDialog = true }
                                    )
                                }
                            }
                        }
                        if (page == "Profiles") {
                            HandshakeBenchmarkPanel(profiles, Connection.responseBenchmarks)
                        }
                        if (page == "Profiles") {
                            RoutingPresetControls(
                                presets = presets,
                                profileName = { id -> profiles.profiles.firstOrNull { it.id == id }?.name ?: getString(R.string.preset_missing_profile) },
                                selectedApps = apps.filter { it.packageName in selected }.map { it.packageName to it.name },
                                allApps = apps.map { it.packageName to it.name },
                                profiles = profiles.profiles.map { it.id to it.name },
                                currentProfileId = profiles.activeId,
                                currentMode = routingMode,
                                enabled = !busy && !profileBusy && !Connection.connected,
                                connectEnabled = !busy && !profileBusy,
                                connected = Connection.connected,
                                onSave = { draft -> savePreset(draft) },
                                onUse = { preset -> usePreset(preset) },
                                onRemove = { preset -> removePreset(preset) },
                                onRename = { preset, name -> renamePreset(preset, name) },
                                onDuplicate = { preset -> duplicatePreset(preset) },
                                onEdit = { preset, draft -> editPreset(preset, draft) }
                            )
                        }
                        if (page == "Home") {
                        if (!busy && !Connection.connected) {
                            val guidance = when {
                                profileBusy || appsLoading -> R.string.home_loading_setup
                                !appsAvailable -> R.string.home_refresh_apps
                                profile == null -> R.string.home_import_profile
                                selected.isEmpty() -> R.string.home_select_apps
                                else -> null
                            }
                            guidance?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(stringResource(routingMode.labelRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(stringResource(R.string.ui_1_s_app_rules_a7d6bf86, selected.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(apps.filter { it.packageName in selected }.take(3).joinToString(", ") { it.name }.ifEmpty { stringResource(R.string.ui_choose_the_apps_you_want_to_ro_01372da1) }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(onClick = { page = "Apps" }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_manage_apps_5b7111cd)) }
                            }
                        }
                        Text(stringResource(R.string.ui_if_the_vpn_disconnects_selecte_d9af57a5), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (page == "Gaming") {
                            GamingDashboard(
                                landscape = landscape,
                                profileName = if (profileBusy) getString(R.string.ui_loading_33ce4174) else profiles.active?.name ?: getString(R.string.ui_choose_profile_98e5c453),
                                launchableApps = apps.filter { it.packageName in routedAppPackages }.map { it.packageName to it.name },
                                launchPackage = gameLaunchPackage,
                                onLaunchPackageChange = { gameLaunchPackage = it },
                                onManageApps = { page = "Apps" },
                                onManageProfiles = { page = "Profiles" }
                            )
                        }
                        if (page == "Settings") {
                            Text(stringResource(R.string.ui_settings_c7f73bb5), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.ui_manage_notifications_displays__f488c96f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = { page = "Diagnostics" }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_network_diagnostics_626fa0a0)) }
                            OutlinedButton(onClick = { exportDiagnosticReport() }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_export_sanitized_diagnostic_re_5abb21e2)) }
                            TextButton(onClick = { openProjectReleases() }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_check_for_updates_736b9062)) }
                            OutlinedButton(onClick = { enableNotifications() }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_notification_settings_f512a17e)) }
                            Text(stringResource(R.string.ui_connection_6512ee15), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth().ourRouteDpadFocusRing().toggleable(
                                    value = autoReconnect,
                                    role = Role.Checkbox,
                                    onValueChange = { enabled ->
                                    autoReconnect = enabled
                                    getSharedPreferences("connection", MODE_PRIVATE).edit { putBoolean("auto_reconnect", enabled) }
                                    }
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = autoReconnect, onCheckedChange = null)
                                Column {
                                    Text(stringResource(R.string.ui_connection_guard_automatic_rec_9c1bbac6))
                                    Text(stringResource(R.string.ui_best_effort_recovery_not_a_kil_9cf3b68c), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(stringResource(R.string.ui_handshake_timeout_1_ss_78ebd10e, connectTimeoutSeconds), style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.settings_handshake_timeout_explanation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(15, 30, 45, 60).forEach { seconds ->
                                    FilterChip(selected = connectTimeoutSeconds == seconds, onClick = {
                                        connectTimeoutSeconds = seconds
                                        getSharedPreferences("connection", MODE_PRIVATE).edit { putInt("connect_timeout_seconds", seconds) }
                                    }, modifier = Modifier.ourRouteDpadFocusRing(), label = { Text(stringResource(R.string.ui_1_ss_466ad671, seconds)) })
                                }
                            }
                            ApplicationRoutingModeSelector(
                                mode = routingMode,
                                enabled = !busy && !Connection.connected,
                                onChange = { mode ->
                                    routingMode = mode
                                    getSharedPreferences("selection", MODE_PRIVATE).edit { putString("routing_mode", mode.name) }
                                }
                            )
                            Text(stringResource(R.string.ui_appearance_41def7a0), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            AppearanceSelector(value = appearanceMode, onChange = { mode ->
                                appearanceMode = mode
                                getSharedPreferences("appearance", MODE_PRIVATE).edit { putString("mode", mode) }
                            })
                            Text(stringResource(R.string.ui_secondary_display_860cd154), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.ui_remember_dashboard_display_939f0cfb))
                                    Text(stringResource(R.string.ui_reopen_ourroute_on_the_screen__868ed1e0), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    modifier = Modifier.ourRouteDpadFocusRing(),
                                    checked = rememberPreferredDisplay,
                                    onCheckedChange = { updateRememberPreferredDisplay(it) }
                                )
                            }
                            otherDisplays.forEach { target ->
                                OutlinedButton(onClick = { moveToDisplay(target) }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                    Text(stringResource(R.string.ui_move_ourroute_to_1_s_2bc951f0, target.name))
                                }
                            }
                            Text(stringResource(R.string.ui_legal_902c91d9), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            OutlinedButton(onClick = { showTermsFromSettings = true }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                Text(stringResource(R.string.ui_terms_and_conditions_v_1_s_6e66c983, TermsAndConditions.CURRENT_VERSION))
                            }
                            OutlinedButton(onClick = { showAppInventoryAccessSettings = true }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                Text(stringResource(R.string.app_inventory_access_settings))
                            }
                            OutlinedButton(onClick = { legalDocument = "privacy" }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_privacy_policy_v_1_s_806c6126, LegalDocuments.PRIVACY_VERSION)) }
                            OutlinedButton(onClick = { legalDocument = "acceptable" }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_acceptable_use_policy_v_1_s_2d0f795c, LegalDocuments.ACCEPTABLE_USE_VERSION)) }
                            OutlinedButton(onClick = { legalDocument = "risk" }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_vpn_risk_disclosure_b2e07370)) }
                            OutlinedButton(onClick = { showLicenses = true }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_open_source_licenses_77abda89)) }
                            Text(stringResource(R.string.ui_about_ourroute_android_1_s_2_s_7845354f, appVersionName, appVersionCode), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(R.string.ui_data_and_security_d41d31c5), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.ui_biometric_app_lock_692164c4))
                                    Text(stringResource(R.string.ui_protect_app_screens_with_biome_06a31316), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = appLockEnabled || appLockEnablePending,
                                    enabled = !appLockAuthenticationInFlight,
                                    modifier = Modifier.ourRouteDpadFocusRing(),
                                    onCheckedChange = { updateAppLock(it) }
                                )
                            }
                            OutlinedButton(onClick = { showResetConfirmation = true }, enabled = !busy && !profileBusy && !Connection.connected, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_reset_app_data_f14f4f1a)) }
                        }
                        if (page == "Diagnostics") {
                            TextButton(onClick = { page = "Settings" }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_settings_6976638a)) }
                            NetworkDiagnostics(profile, apps.filter { it.packageName in selected }.map { it.name })
                        }
                        } }
                        if (page == "Apps") {
                        item {
                            Surface(color = MaterialTheme.colorScheme.background) {
                                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(stringResource(R.string.ui_your_apps_b9f7a812), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                            Text(if (appsLoading) stringResource(R.string.ui_loading_apps_140ddbed) else if (Connection.connected) stringResource(R.string.ui_disconnect_to_change_selection_a7346817) else when (routingMode) {
                                                ApplicationRoutingMode.INCLUDE_SELECTED -> stringResource(R.string.ui_1_s_included_in_vpn_45475e71, selected.size)
                                                ApplicationRoutingMode.EXCLUDE_SELECTED -> stringResource(R.string.ui_1_s_excluded_from_vpn_736fc1ee, selected.size)
                                                ApplicationRoutingMode.ALL_APPS -> stringResource(R.string.ui_all_eligible_apps_use_the_vpn_b02c7353)
                                            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = { appInventoryDisclosureDeclinedThisSession = false; refreshApps() }, enabled = !appsLoading, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_refresh_56e3badc)) }
                                    }
                                    OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp), label = { Text(stringResource(R.string.ui_search_apps_ca3ce8f3)) })
                                    if (!usageAccessEnabled) {
                                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(stringResource(R.string.app_usage_sort_title), style = MaterialTheme.typography.labelLarge)
                                                    Text(stringResource(R.string.app_usage_sort_explanation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                TextButton(onClick = { openUsageAccessSettings() }, modifier = Modifier.ourRouteDpadFocusRing()) {
                                                    Text(stringResource(R.string.app_usage_sort_enable))
                                                }
                                            }
                                        }
                                    }
                                    if (!appsLoading && !appsAvailable && !AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()) {
                                        Text(stringResource(R.string.app_inventory_consent_required), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                        TextButton(onClick = { appInventoryDisclosureDeclinedThisSession = false; refreshApps() }, modifier = Modifier.ourRouteDpadFocusRing()) {
                                            Text(stringResource(R.string.app_inventory_disclosure_continue))
                                        }
                                    } else if (!appsLoading && !appsAvailable) Text(stringResource(R.string.ui_could_not_load_apps_tap_refres_5719c35f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    else if (!appsLoading && visibleApps.isEmpty()) Text(stringResource(R.string.ui_no_matching_apps_found_1ab597c7), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        items(visibleApps, key = { it.packageName }) { app ->
                            Surface(shape = RoundedCornerShape(16.dp), color = if (app.packageName in selected) Color(0xFF1D2C52) else MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).ourRouteDpadFocusRing().toggleable(value = app.packageName in selected, enabled = !busy && !Connection.connected, role = Role.Checkbox, onValueChange = { setSelected(app.packageName, it) }).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF28344B), modifier = Modifier.size(42.dp)) {
                                    val icon = remember(app.packageName) { runCatching { packageManager.getApplicationIcon(app.packageName) }.getOrNull() }
                                    if (icon != null) AndroidView(factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER } }, update = { it.setImageDrawable(icon) }, modifier = Modifier.padding(5.dp))
                                    else Box(contentAlignment = Alignment.Center) { Text(app.name.take(1).uppercase(), color = Color(0xFFC2D0FF), fontWeight = FontWeight.Bold) }
                                }
                                Column(Modifier.weight(1f)) { Text(app.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Checkbox(checked = app.packageName in selected, enabled = !busy && !Connection.connected, onCheckedChange = null)
                            }
                            TextButton(onClick = { toggleFavoriteApp(app.packageName) }, enabled = !busy, modifier = Modifier.ourRouteDpadFocusRing()) {
                                Text(if (app.packageName in favoriteApps) stringResource(R.string.ui_text_43ca686a) else stringResource(R.string.ui_text_7bd0a5a8))
                            }
                            }
                        }
                        }
                    }
                    }
                    if (showLicenses) {
                        AlertDialog(
                            onDismissRequest = { showLicenses = false },
                            title = { Text(stringResource(R.string.ui_open_source_licenses_30dced67)) },
                            text = { Text(licenseText.ifEmpty { stringResource(R.string.ui_loading_33ce4174) }, modifier = Modifier.verticalScroll(rememberScrollState())) },
                            confirmButton = { TextButton(onClick = { showLicenses = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_close_bbfa773e)) } }
                        )
                    }
                    if (showTermsPrompt || showTermsFromSettings) {
                        TermsAndConditionsDialog(
                            mustAccept = !TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion(),
                            onAccept = {
                                if (TermsAcceptanceStore.from(applicationContext).accept()) {
                                    termsAccepted = true
                                    showTermsPrompt = false
                                    showTermsFromSettings = false
                                    termsDeclinedThisSession = false
                                    message = null
                                    refreshApps()
                                } else {
                                    message = getString(R.string.msg_ourroute_could_not_save_your_c0ca0172)
                                }
                            },
                            onDecline = {
                                termsDeclinedThisSession = true
                                showTermsPrompt = false
                                showTermsFromSettings = false
                                message = getString(R.string.msg_vpn_connections_are_disabled_fb775d37)
                                Connection.enforceTermsAcceptance(applicationContext)
                            },
                            onClose = { showTermsFromSettings = false }
                        )
                    }
                    if (showAppInventoryDisclosure && termsAccepted) {
                        AppInventoryDisclosureDialog(
                            onContinue = {
                                if (AppInventoryConsentStore.from(applicationContext).accept()) {
                                    showAppInventoryDisclosure = false
                                    appInventoryDisclosureDeclinedThisSession = false
                                    message = null
                                    refreshApps()
                                } else {
                                    message = getString(R.string.app_inventory_consent_save_failed)
                                }
                            },
                            onNotNow = {
                                showAppInventoryDisclosure = false
                                appInventoryDisclosureDeclinedThisSession = true
                                appsLoading = false
                                appsAvailable = false
                                message = getString(R.string.app_inventory_consent_required)
                            }
                        )
                    }
                    if (showAppInventoryAccessSettings) {
                        val consentAccepted = AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()
                        AlertDialog(
                            onDismissRequest = { showAppInventoryAccessSettings = false },
                            title = { Text(stringResource(R.string.app_inventory_access_settings)) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(stringResource(R.string.app_inventory_disclosure_body))
                                    Text(stringResource(if (consentAccepted) R.string.app_inventory_consent_status_allowed else R.string.app_inventory_consent_status_not_allowed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            confirmButton = {
                                if (consentAccepted) {
                                    TextButton(onClick = { showAppInventoryAccessSettings = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_close_bbfa773e)) }
                                } else {
                                    Button(onClick = {
                                        if (AppInventoryConsentStore.from(applicationContext).accept()) {
                                            showAppInventoryAccessSettings = false
                                            appInventoryDisclosureDeclinedThisSession = false
                                            message = null
                                            refreshApps()
                                        } else message = getString(R.string.app_inventory_consent_save_failed)
                                    }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.app_inventory_consent_allow)) }
                                }
                            },
                            dismissButton = {
                                if (consentAccepted) {
                                    TextButton(onClick = {
                                        showAppInventoryAccessSettings = false
                                        showAppInventoryWithdrawConfirmation = true
                                    }, enabled = !Connection.connected && !Connection.busy, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.app_inventory_withdraw_action)) }
                                } else {
                                    TextButton(onClick = { showAppInventoryAccessSettings = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.app_inventory_disclosure_not_now)) }
                                }
                            }
                        )
                    }
                    if (showAppInventoryWithdrawConfirmation) {
                        AlertDialog(
                            onDismissRequest = { showAppInventoryWithdrawConfirmation = false },
                            title = { Text(stringResource(R.string.app_inventory_withdraw_title)) },
                            text = { Text(stringResource(R.string.app_inventory_withdraw_body)) },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showAppInventoryWithdrawConfirmation = false
                                        if (Connection.connected || Connection.busy) {
                                            message = getString(R.string.app_inventory_withdraw_disconnect_first)
                                        } else withdrawAppInventoryAccess()
                                    },
                                    modifier = Modifier.ourRouteDpadFocusRing()
                                ) { Text(stringResource(R.string.app_inventory_withdraw_action)) }
                            },
                            dismissButton = { TextButton(onClick = { showAppInventoryWithdrawConfirmation = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } }
                        )
                    }
                    legalDocument?.let { key ->
                        val (title, content) = when (key) {
                            "privacy" -> stringResource(LegalDocuments.PRIVACY_TITLE_RES) to stringResource(LegalDocuments.PRIVACY_POLICY_RES)
                            "acceptable" -> stringResource(LegalDocuments.ACCEPTABLE_TITLE_RES) to stringResource(LegalDocuments.ACCEPTABLE_USE_RES)
                            else -> stringResource(LegalDocuments.VPN_RISK_TITLE_RES) to stringResource(LegalDocuments.VPN_RISK_RES)
                        }
                        LegalDocumentDialog(title, content) { legalDocument = null }
                    }
                    if (showResetConfirmation) {
                        AlertDialog(
                            onDismissRequest = { showResetConfirmation = false },
                            title = { Text(stringResource(R.string.ui_reset_ourroute_data_bd676777)) },
                            text = { Text(stringResource(R.string.ui_this_deletes_saved_vpn_profile_240a3550)) },
                            confirmButton = { TextButton(onClick = { showResetConfirmation = false; resetLocalData() }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_delete_local_data_b11c1690)) } },
                            dismissButton = { TextButton(onClick = { showResetConfirmation = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } }
                        )
                    }
                    pendingPresetSwitch?.let { preset ->
                        AlertDialog(
                            onDismissRequest = { pendingPresetSwitch = null },
                            title = { Text(stringResource(R.string.ui_switch_routing_preset_6da3907c)) },
                            text = { Text(stringResource(R.string.ui_ourroute_will_disconnect_the_c_067e3acd, preset.name)) },
                            confirmButton = { TextButton(onClick = { pendingPresetSwitch = null; disconnectAndUsePreset(preset) }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_disconnect_and_switch_1907ac1d)) } },
                            dismissButton = { TextButton(onClick = { pendingPresetSwitch = null }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } }
                        )
                    }
                    pendingRoutingWarning?.let { request ->
                        val routingMode = request.mode
                        AlertDialog(
                            onDismissRequest = { pendingRoutingWarning = null },
                            title = { Text(if (routingMode == ApplicationRoutingMode.ALL_APPS) stringResource(R.string.ui_route_all_eligible_apps_e2474cb1) else stringResource(R.string.ui_no_apps_excluded_2696a466)) },
                            text = { Text(stringResource(R.string.ui_1_s_android_may_return_app_tra_4ad6757a, stringResource(routingMode.descriptionRes))) },
                            confirmButton = {
                                TextButton(onClick = { pendingRoutingWarning = null; requestConnectionNow(request) }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_continue_with_this_routing_0e98e013)) }
                            },
                            dismissButton = { TextButton(onClick = { pendingRoutingWarning = null }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } }
                        )
                    }
                    if (Connection.showOpenApps && Connection.connected) {
                        val selectedApps = apps.filter { it.packageName in selected }
                        AlertDialog(
                            onDismissRequest = { Connection.showOpenApps = false },
                            title = { Text(stringResource(R.string.ui_open_an_app_25e55018)) },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(stringResource(R.string.ui_vpn_is_on_choose_an_app_to_ope_e0868a1b))
                                    selectedApps.forEach { app ->
                                        TextButton(onClick = {
                                            val intent = packageManager.getLaunchIntentForPackage(app.packageName)
                                            if (intent == null) message = getString(R.string.msg_could_not_open_1_s_refresh_t_38ea11f5, app.name)
                                            else try { startActivity(intent) } catch (_: Exception) { message = getString(R.string.msg_could_not_open_1_s_d9a386f1, app.name) }
                                            Connection.showOpenApps = false
                                        }, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_open_1_s_60f7862a, app.name), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    }
                                    if (selectedApps.isEmpty()) Text(stringResource(R.string.ui_your_selected_apps_are_loading_75221013))
                                }
                            },
                            confirmButton = { TextButton(onClick = { Connection.showOpenApps = false }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_done_e9b450d1)) } }
                        )
                    }
                    if (showPasteDialog) {
                        PasteConfigurationDialog(
                            onDismiss = { showPasteDialog = false },
                            onSubmit = { config -> showPasteDialog = false; reviewImportedProfile(getString(R.string.profile_name_pasted), config) }
                        )
                    }
                    pendingImport?.let { pending ->
                        ProfileImportReviewDialog(
                            suggestedName = pending.name,
                            missingDns = pending.missingDns,
                            busy = profileBusy,
                            onDismiss = { if (!profileBusy) pendingImport = null },
                            onConfirm = { name, dns -> saveReviewedImport(pending, name, dns) }
                        )
                    }
                    duplicateProfile?.let { duplicate ->
                        DuplicateProfileDialog(
                            name = duplicate.name,
                            onUseExisting = { duplicateProfile = null; updateProfiles { it.select(duplicate.id) } },
                            onDismiss = { duplicateProfile = null }
                        )
                    }
                    if (appLocked) {
                        AppLockDialog(
                            authenticating = appLockAuthenticationInFlight,
                            message = appLockMessage,
                            onUnlock = { authenticateAppLock(enableAfterSuccess = false) }
                        )
                    }
                }
                }
            }
        }
    }

    private fun applyProfiles(catalog: ProfileCatalog) {
        profiles = catalog
        profile = catalog.active?.config
        Connection.activeProfileId = catalog.activeId
    }

    private fun presetStore() = PresetStore(ProfileVault(applicationContext, "presets.enc", "ourroute-presets-v1"))

    private fun toggleFavoriteApp(packageName: String) {
        favoriteApps = if (packageName in favoriteApps) favoriteApps - packageName else favoriteApps + packageName
        getSharedPreferences("favorites", MODE_PRIVATE).edit { putStringSet("apps", favoriteApps) }
    }

    private fun hasAppUsageAccess(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun openUsageAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            message = getString(R.string.app_usage_sort_settings_unavailable)
        }
    }

    private fun toggleFavoriteProfile() {
        val id = profiles.activeId ?: return
        favoriteProfiles = if (id in favoriteProfiles) favoriteProfiles - id else favoriteProfiles + id
        getSharedPreferences("favorites", MODE_PRIVATE).edit { putStringSet("profiles", favoriteProfiles) }
    }

    private fun savePreset(draft: RoutingPresetDraft) {
        if (profiles.profiles.none { it.id == draft.profileId }) { message = getString(R.string.msg_choose_a_saved_vpn_profile_f_edb36255); return }
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().save(draft.name, draft.profileId, draft.packages, draft.launchPackage, draft.routingMode, draft.autoReconnect, draft.icon) }; message = null }
            catch (_: Exception) { message = getString(R.string.msg_could_not_save_this_preset_5bdd6e38) }
        }
    }

    private fun editPreset(preset: RoutingPreset, draft: RoutingPresetDraft) {
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().edit(preset.copy(name = draft.name, profileId = draft.profileId, packages = draft.packages, launchPackage = draft.launchPackage, routingMode = draft.routingMode, autoReconnect = draft.autoReconnect, icon = draft.icon)) }; message = null }
            catch (_: Exception) { message = getString(R.string.msg_could_not_update_this_routin_79c7fc30) }
        }
    }

    private fun renamePreset(preset: RoutingPreset, name: String) {
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().rename(preset.id, name) }; message = null }
            catch (_: Exception) { message = getString(R.string.msg_could_not_rename_this_routin_3c5a935a) }
        }
    }

    private fun duplicatePreset(preset: RoutingPreset) {
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().duplicate(preset.id) }; message = null }
            catch (_: Exception) { message = getString(R.string.msg_could_not_duplicate_this_rou_736a8a13) }
        }
    }

    private fun removePreset(preset: RoutingPreset) {
        lifecycleScope.launch {
            try { presets = withContext(Dispatchers.IO) { presetStore().remove(preset.id) }; message = null }
            catch (_: Exception) { message = getString(R.string.msg_could_not_remove_this_preset_19441265) }
        }
    }

    private fun usePreset(preset: RoutingPreset) {
        if (busy || profileBusy) return
        val stored = profiles.profiles.firstOrNull { it.id == preset.profileId }
        if (stored == null) { message = getString(R.string.msg_this_preset_s_profile_was_re_42b0d67b); return }
        val installed = apps.map { it.packageName }.toSet()
        if (!appsAvailable || !installed.containsAll(preset.packages) || preset.launchPackage?.let {
                it !in installed || !ApplicationRoutingPolicy.isRouted(it, preset.packages, preset.routingMode)
            } == true) {
            message = getString(R.string.msg_an_app_in_this_preset_is_una_55cab1d3)
            return
        }
        if (Connection.connected) { pendingPresetSwitch = preset; return }
        profileBusy = true
        lifecycleScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) { ProfileStore(ProfileVault(applicationContext)).select(preset.profileId) }
                applyProfiles(catalog)
                selected = preset.packages
                routingMode = preset.routingMode
                autoReconnect = preset.autoReconnect
                getSharedPreferences("connection", MODE_PRIVATE).edit { putBoolean("auto_reconnect", preset.autoReconnect) }
                getSharedPreferences("selection", MODE_PRIVATE).edit { putStringSet("packages", selected).putString("routing_mode", routingMode.name) }
                requestConnection(stored.config, preset.packages, preset.launchPackage, preset.routingMode)
            } catch (_: Exception) { message = getString(R.string.msg_could_not_apply_this_routing_0ef93268) }
            finally { profileBusy = false }
        }
    }

    private fun disconnectAndUsePreset(preset: RoutingPreset) {
        if (busy || !Connection.connected) { usePreset(preset); return }
        val context = applicationContext
        val backend = Connection.backend ?: GoBackend(context).also { Connection.backend = it }
        Connection.busy = true
        Connection.disconnectRequested = true
        Connection.message = getString(R.string.msg_switching_routing_preset_sel_25596b48)
        Connection.scope.launch {
            try {
                check(Connection.persistDesiredConnectionIntent(context, desired = false)) {
                    "Could not persist VPN disconnect intent"
                }
                val down = withContext(Dispatchers.IO) { backend.setState(Connection.tunnel, Tunnel.State.DOWN, null) }
                check(down == Tunnel.State.DOWN)
                kotlinx.coroutines.delay(350)
                context.stopService(Intent(context, ConnectionService::class.java))
            } catch (_: Exception) {
                val resolution = PresetSwitchFailurePolicy.resolve(Connection.connected, Connection.state)
                Connection.restoreDesiredIntentAfterDisconnectFailure(
                    context.getSharedPreferences("connection", MODE_PRIVATE), resolution.desiredConnected
                )
                Connection.state = resolution.state
                message = getString(R.string.msg_could_not_safely_disconnect__fd5eb167)
                return@launch
            } finally {
                Connection.disconnectRequested = false
                Connection.busy = false
            }
            usePreset(preset)
        }
    }

    private fun requestConnection(config: String, packages: Set<String>, launchPackage: String?, mode: ApplicationRoutingMode = routingMode) {
        if (!requireCurrentTerms()) return
        if (mode == ApplicationRoutingMode.INCLUDE_SELECTED && packages.isEmpty()) { message = getString(R.string.msg_select_at_least_one_app_befo_dccc423b); return }
        val request = PendingConnection(config, packages, launchPackage, mode)
        if (ApplicationRoutingPolicy.requiresBroadRoutingConfirmation(mode)) {
            pendingRoutingWarning = request
            return
        }
        requestConnectionNow(request)
    }

    private fun requestConnectionNow(request: PendingConnection) {
        if (!requireCurrentTerms()) return
        val permission = VpnService.prepare(this)
        if (permission == null) connect(request.config, request.packages, request.launchPackage, request.mode)
        else {
            Connection.pendingProfile = request.config
            Connection.pendingApps = request.packages
            Connection.pendingLaunchPackage = request.launchPackage
            Connection.pendingRoutingMode = request.mode
            authorizeVpn.launch(permission)
        }
    }

    private fun reviewImportedProfile(name: String, config: String) {
        if (profileBusy || busy || Connection.connected) return
        val operation = ++profileOperationId
        profileBusy = true
        lifecycleScope.launch {
            try { stageProfileImport(name, config) }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: TunnelConfig.UnsupportedProfile) {
                message = ProfileImportErrors.safeMessage(error, getString(R.string.msg_this_isn_t_a_valid_wireguard_8a21e383), applicationContext)
            }
            catch (_: Exception) { message = getString(R.string.msg_this_isn_t_a_valid_wireguard_8a21e383) }
            finally { if (profileOperationId == operation) profileBusy = false }
        }
    }

    private suspend fun stageProfileImport(name: String, config: String) {
        require(config.toByteArray(Charsets.UTF_8).size <= 131072) { "Profile is too large." }
        val missingDns = withContext(Dispatchers.IO) {
            try { TunnelConfig.validateProfile(config); false }
            catch (_: TunnelConfig.MissingDns) { true }
        }
        pendingImport = PendingImport(ProfileStore.safeName(name), config, missingDns)
        message = null
    }

    private fun saveReviewedImport(pending: PendingImport, name: String, resolver: String) {
        if (profileBusy || busy || Connection.connected) return
        val operation = ++profileOperationId
        profileBusy = true
        lifecycleScope.launch {
            try {
                val config = withContext(Dispatchers.IO) {
                    val completed = if (pending.missingDns) TunnelConfig.withDns(pending.config, resolver) else pending.config
                    TunnelConfig.validateProfile(completed)
                    completed
                }
                val catalog = withContext(Dispatchers.IO) { ProfileStore(ProfileVault(applicationContext)).add(name, config) }
                applyProfiles(catalog)
                pendingImport = null
                message = null
            } catch (error: DuplicateProfileException) {
                pendingImport = null
                duplicateProfile = error.existing
            } catch (error: TunnelConfig.UnsupportedProfile) {
                message = ProfileImportErrors.safeMessage(error, getString(R.string.msg_this_configuration_needs_att_825b275b), applicationContext)
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) {
                message = getString(R.string.msg_could_not_validate_or_save_t_d6398c33)
            } finally { if (profileOperationId == operation) profileBusy = false }
        }
    }

    private fun decodeQrImage(uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException(getString(R.string.profile_error_image_open))
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth <= 32768 && bounds.outHeight <= 32768) {
            getString(R.string.profile_error_image_decode)
        }
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IllegalArgumentException(getString(R.string.profile_error_image_open))
        return try { QrProfileDecoder.decode(bitmap) } finally { bitmap.recycle() }
    }

    private fun displayName(uri: Uri): String {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: getString(R.string.profile_name_wireguard)
        return ProfileStore.safeName(name.removeSuffix(".conf"))
    }

    private fun updateProfiles(action: (ProfileStore) -> ProfileCatalog) {
        if (profileBusy || busy || Connection.connected) return
        val operation = ++profileOperationId
        profileBusy = true
        lifecycleScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) { action(ProfileStore(ProfileVault(applicationContext))) }
                if (profileOperationId == operation) { applyProfiles(catalog); message = null }
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message = getString(R.string.msg_could_not_update_profiles_pl_fdd96a05) }
            finally { if (profileOperationId == operation) profileBusy = false }
        }
    }

    private fun setSelected(packageName: String, enabled: Boolean) {
        selected = if (enabled) selected + packageName else selected - packageName
        getSharedPreferences("selection", MODE_PRIVATE).edit { putStringSet("packages", selected) }
    }

    private fun refreshApps() {
        if (!TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion()) {
            appsLoading = false
            appsAvailable = false
            return
        }
        if (!AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()) {
            appsLoading = false
            appsAvailable = false
            if (!appInventoryDisclosureDeclinedThisSession) showAppInventoryDisclosure = true
            return
        }
        val generation = ++appLoadGeneration
        appsLoading = true
        val hasUsageAccess = hasAppUsageAccess()
        usageAccessEnabled = hasUsageAccess
        lifecycleScope.launch {
            try {
                val inventory = withContext(Dispatchers.IO) {
                    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val found = packageManager.queryIntentActivities(launcher, 0).map {
                        AppChoice(it.loadLabel(packageManager).toString(), it.activityInfo.packageName)
                    }.filter { it.packageName != packageName }.distinctBy { it.packageName }
                    val lastUsed = if (hasUsageAccess) {
                        val now = System.currentTimeMillis()
                        runCatching {
                            getSystemService(UsageStatsManager::class.java)
                                .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 30L * 24 * 60 * 60 * 1000, now)
                                .orEmpty()
                                .asSequence()
                                .filter { it.lastTimeUsed > 0L }
                                .groupBy { it.packageName }
                                .mapValues { (_, stats) -> stats.maxOf { it.lastTimeUsed } }
                        }.getOrDefault(emptyMap())
                    } else emptyMap()
                    AppInventorySnapshot(found, lastUsed)
                }
                if (generation != appLoadGeneration) return@launch
                apps = inventory.apps
                appLastUsed = inventory.lastUsed
                val remaining = selected.intersect(inventory.apps.map { it.packageName }.toSet())
                if (remaining != selected) {
                    selected = remaining
                    getSharedPreferences("selection", MODE_PRIVATE).edit { putStringSet("packages", remaining) }
                }
                appsAvailable = true
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { if (generation == appLoadGeneration) appsAvailable = false }
            finally { if (generation == appLoadGeneration) appsLoading = false }
        }
    }

    private fun connect(value: String, chosen: Set<String>, launchPackage: String? = null, mode: ApplicationRoutingMode = routingMode) {
        if (!requireCurrentTerms()) return
        if (Connection.busy || Connection.connected) return
        if (mode == ApplicationRoutingMode.INCLUDE_SELECTED && chosen.isEmpty()) { message = getString(R.string.msg_select_at_least_one_app_580da89e); return }
        val context = applicationContext
        Connection.resetMissingHandshakeRecovery()
        Connection.activeProfileId = profiles.activeId
        Connection.wasInterruptedUnexpectedly = false
        Connection.busy = true; Connection.message = null
        Connection.recentHandshake = false
        Connection.latestHandshakeAtMs = 0L
        Connection.firstHandshakeResponseMs = null
        Connection.tunnelStartedAtMs = 0L
        Connection.downloadBytesPerSecond = 0L
        Connection.uploadBytesPerSecond = 0L
        Connection.handshakeStartedAtMs = System.currentTimeMillis()
        Connection.launchAfterHandshake = launchPackage
        Connection.showOpenAppsAfterHandshake = launchPackage == null
        Connection.showOpenApps = false
        ConnectionService.clearDisconnectAlert(context)
        // Keep the operation alive across activity recreation; never retain an Activity.
        Connection.scope.launch {
            try {
                val config = withContext(Dispatchers.IO) { TunnelConfig.forRoutingMode(value, chosen, mode) }
                Connection.activeConfig = config
                Connection.state = Connection.State.CONNECTING
                check(Connection.persistDesiredConnectionIntent(context, desired = true)) {
                    "Could not persist VPN connection intent"
                }
                context.startForegroundService(Intent(context, ConnectionService::class.java))
                val state = withContext(Dispatchers.IO) { Connection.backend!!.setState(Connection.tunnel, Tunnel.State.UP, config) }
                check(state == Tunnel.State.UP)
                Connection.state = Connection.State.AWAITING_HANDSHAKE
            } catch (error: TunnelConfig.UnsupportedProfile) {
                Connection.persistDesiredConnectionIntent(context, desired = false)
                context.stopService(Intent(context, ConnectionService::class.java))
                Connection.state = Connection.State.CONNECTION_FAILED
                Connection.message = getString(error.messageResId)
            } catch (_: Exception) {
                Connection.persistDesiredConnectionIntent(context, desired = false)
                context.stopService(Intent(context, ConnectionService::class.java))
                Connection.state = Connection.State.CONNECTION_FAILED
                Connection.message = getString(R.string.msg_could_not_connect_check_the__c487251e)
            } finally { Connection.busy = false }
        }
    }

    private fun exportDiagnosticReport() {
        val now = System.currentTimeMillis()
        val config = profile?.let { raw -> runCatching { com.wireguard.config.Config.parse(raw.byteInputStream()) }.getOrNull() }
        val routes = config?.peers.orEmpty().flatMap { it.allowedIps }
        val networkType = NetworkTypeLabel.from(this)
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: getString(R.string.common_unknown) }.getOrDefault(getString(R.string.common_unknown))
        val snapshot = SanitizedDiagnosticSnapshot(
            appVersion = version,
            androidApi = Build.VERSION.SDK_INT,
            state = getString(connectionStateResource(Connection.state)),
            networkType = networkType,
            appNetworkPath = getString(DiagnosticAppNetworkPathPolicy.messageResource(DiagnosticAppNetworkPathPolicy.current(this))),
            routingMode = routingMode,
            selectedAppCount = selected.size,
            tunnelDurationSeconds = if (Connection.tunnelStartedAtMs > 0L) (now - Connection.tunnelStartedAtMs) / 1000L else 0,
            handshakeAgeSeconds = Connection.latestHandshakeAtMs.takeIf { it > 0L }?.let { (now - it).coerceAtLeast(0L) / 1000L },
            receivedBytes = Connection.receivedBytes,
            sentBytes = Connection.sentBytes,
            receiveRateBytesPerSecond = Connection.downloadBytesPerSecond,
            sendRateBytesPerSecond = Connection.uploadBytesPerSecond,
            ipv4DefaultRouteConfigured = routes.any { it.address is java.net.Inet4Address && it.mask == 0 },
            ipv6DefaultRouteConfigured = routes.any { it.address is java.net.Inet6Address && it.mask == 0 }
        )
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, getString(R.string.report_title)).putExtra(Intent.EXTRA_TEXT, DiagnosticReport.render(this, snapshot))
        try { startActivity(Intent.createChooser(send, getString(R.string.report_share_chooser))) }
        catch (_: Exception) { message = getString(R.string.msg_no_app_is_available_to_share_ad14b75d) }
    }

    private fun connectionStateResource(state: Connection.State): Int = when (state) {
        Connection.State.DISCONNECTED -> R.string.state_vpn_disconnected
        Connection.State.CONNECTING -> R.string.state_connecting
        Connection.State.AWAITING_HANDSHAKE -> R.string.state_tunnel_awaiting_handshake
        Connection.State.CONNECTED -> R.string.state_vpn_connected
        Connection.State.DEGRADED -> R.string.state_vpn_degraded
        Connection.State.RECONNECTING -> R.string.state_reconnecting
        Connection.State.INTERRUPTED -> R.string.state_vpn_interrupted
        Connection.State.CONNECTION_FAILED -> R.string.state_connection_failed
    }

    private fun openProjectReleases() {
        try { startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/z4q/OurRoute/releases/latest".toUri())) }
        catch (_: Exception) { message = getString(R.string.msg_could_not_open_the_project_r_de0c376b) }
    }

    @SuppressLint("ApplySharedPref", "UseKtx") // Reset and recovery must observe the durable connection intent before proceeding.
    private fun resetLocalData() {
        if (busy || profileBusy || Connection.connected) return
        val preferences = getSharedPreferences("connection", MODE_PRIVATE)
        val desiredBeforeReset = preferences.getBoolean("desired_connected", false)
        // This must be committed before touching the backend so a service restart
        // cannot race the reset and restore the saved tunnel.
        if (!preferences.edit().putBoolean("desired_connected", false).commit()) {
            message = getString(R.string.data_reset_could_not_save_disconnect)
            return
        }
        Connection.disconnectRequested = true
        Connection.localDataResetInProgress = true
        busy = true
        message = getString(R.string.data_reset_disconnect_progress)
        Connection.scope.launch {
            val resetCompleted = try {
                LocalDataResetCoordinator.run(
                    disconnectTunnel = {
                        val backend = Connection.backend ?: GoBackend(applicationContext).also {
                            Connection.backend = it
                        }
                        withContext(Dispatchers.IO) {
                            backend.setState(Connection.tunnel, Tunnel.State.DOWN, null) == Tunnel.State.DOWN
                        }
                    },
                    eraseLocalData = {
                        withContext(Dispatchers.IO) {
                            stopService(Intent(applicationContext, ConnectionService::class.java))
                            listOf(
                                "appearance", "connection", "display_preferences", "favorites",
                                "notification_permission", "security", "selection",
                                "ourroute_legal", "ourroute_app_inventory_consent"
                            ).forEach { name ->
                                check(getSharedPreferences(name, MODE_PRIVATE).edit().clear().commit())
                            }
                            val localFiles = filesDir.listFiles()
                            check(localFiles != null || !filesDir.exists())
                            localFiles?.forEach { file -> check(file.deleteRecursively()) }
                            val preferencesDirectory = File(filesDir.parentFile, "shared_prefs")
                            val preferenceFiles = preferencesDirectory.listFiles()
                            check(preferenceFiles != null || !preferencesDirectory.exists())
                            preferenceFiles?.forEach { file ->
                                check(file.delete() || !file.exists())
                            }
                            java.security.KeyStore.getInstance("AndroidKeyStore").apply {
                                load(null)
                                listOf("ourroute-profile-v1", "ourroute-presets-v1", "ourroute-handshake-benchmarks-v1").forEach { alias ->
                                    if (containsAlias(alias)) deleteEntry(alias)
                                    check(!containsAlias(alias))
                                }
                            }
                        }
                    }
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                LocalDataResetCoordinator.Result.DISCONNECT_NOT_CONFIRMED
            }
            if (resetCompleted == LocalDataResetCoordinator.Result.DISCONNECT_NOT_CONFIRMED) {
                // Keep the local vault intact when the backend cannot confirm a
                // shutdown. Preserve the prior reconnect intent for a still-live
                // tunnel, and let the user disconnect through Android settings.
                preferences.edit(commit = true) { putBoolean("desired_connected", desiredBeforeReset) }
                Connection.disconnectRequested = false
                Connection.localDataResetInProgress = false
                busy = false
                Connection.state = if (Connection.connected) Connection.State.DEGRADED else Connection.State.CONNECTION_FAILED
                message = getString(R.string.data_reset_disconnect_failed)
                return@launch
            }
            if (resetCompleted == LocalDataResetCoordinator.Result.ERASURE_FAILED) {
                Connection.clearMemoryAfterLocalDataReset()
                profile = null
                profiles = ProfileCatalog(null, emptyList())
                presets = emptyList()
                selected = emptySet()
                favoriteApps = emptySet()
                favoriteProfiles = emptySet()
                message = getString(R.string.data_reset_cleanup_failed)
                return@launch
            }
            Connection.clearMemoryAfterLocalDataReset()
            finish()
            startActivity(Intent(this@MainActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
    }

    private fun launchGame(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            message = getString(R.string.msg_vpn_is_verified_but_the_sele_86e30896)
            Connection.showOpenApps = true
            return
        }
        try {
            startActivity(launchIntent)
            Connection.showOpenApps = false
        } catch (_: Exception) {
            message = getString(R.string.msg_vpn_is_verified_but_android__b6edd11a)
            Connection.showOpenApps = true
        }
    }

    private fun disconnect() {
        if (Connection.busy || !Connection.connected) return
        val context = applicationContext
        Connection.busy = true
        Connection.disconnectRequested = true
        Connection.showOpenApps = false
        Connection.scope.launch {
            try {
                check(Connection.persistDesiredConnectionIntent(context, desired = false)) {
                    "Could not persist VPN disconnect intent"
                }
                withContext(Dispatchers.IO) { Connection.backend!!.setState(Connection.tunnel, Tunnel.State.DOWN, null) }
                context.stopService(Intent(context, ConnectionService::class.java))
                Connection.message = null
            } catch (_: Exception) {
                Connection.disconnectRequested = false
                Connection.restoreDesiredIntentAfterDisconnectFailure(
                    context.getSharedPreferences("connection", MODE_PRIVATE), Connection.connected
                )
                Connection.message = getString(R.string.msg_could_not_disconnect_check_a_5d9347c4)
            }
            finally { Connection.busy = false }
        }
    }

    private fun manualReconnect() {
        if (!requireCurrentTerms() || busy) return
        val current = Connection.activeConfig
        if (current == null || !Connection.connected) {
            val active = profiles.active ?: run { message = getString(R.string.msg_choose_a_vpn_profile_before__389fb7f1); return }
            requestConnection(active.config, selected, null, routingMode)
            return
        }
        val context = applicationContext
        Connection.resetMissingHandshakeRecovery()
        val backend = Connection.backend ?: GoBackend(context).also { Connection.backend = it }
        val config = current
        Connection.busy = true
        Connection.state = Connection.State.RECONNECTING
        Connection.message = getString(R.string.msg_reconnecting_the_vpn_selecte_06800127)
        Connection.disconnectRequested = true
        Connection.scope.launch {
            try {
                check(Connection.persistDesiredConnectionIntent(context, desired = true)) {
                    "Could not persist VPN connection intent"
                }
                withContext(Dispatchers.IO) { backend.setState(Connection.tunnel, Tunnel.State.DOWN, null) }
                kotlinx.coroutines.delay(350)
                Connection.activeConfig = config
                context.startForegroundService(Intent(context, ConnectionService::class.java))
                val result = withContext(Dispatchers.IO) { backend.setState(Connection.tunnel, Tunnel.State.UP, config) }
                check(result == Tunnel.State.UP)
                Connection.handshakeStartedAtMs = System.currentTimeMillis()
                Connection.latestHandshakeAtMs = 0L
                Connection.recentHandshake = false
                Connection.firstHandshakeResponseMs = null
                Connection.state = Connection.State.AWAITING_HANDSHAKE
            } catch (_: Exception) {
                Connection.state = if (Connection.connected) Connection.State.DEGRADED else Connection.State.CONNECTION_FAILED
                Connection.message = getString(R.string.msg_manual_reconnect_failed_chec_23e30617)
                Connection.restoreDesiredIntentAfterDisconnectFailure(
                    context.getSharedPreferences("connection", MODE_PRIVATE), Connection.connected
                )
            } finally {
                Connection.disconnectRequested = false
                Connection.busy = false
                OurRouteTileService.refresh(context)
            }
        }
    }

    private fun requireCurrentTerms(): Boolean {
        val requirement = ConnectionConsentPolicy.requirement(
            termsAccepted = TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion(),
            appInventoryConsentAccepted = AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()
        )
        termsAccepted = requirement != ConnectionConsentRequirement.TERMS
        when (requirement) {
            ConnectionConsentRequirement.TERMS -> {
                showTermsPrompt = true
                message = getString(R.string.msg_accept_the_current_terms_and_688316b8)
                return false
            }
            ConnectionConsentRequirement.APP_INVENTORY -> {
                showAppInventoryDisclosure = true
                message = getString(R.string.app_inventory_consent_required)
                return false
            }
            ConnectionConsentRequirement.NONE -> Unit
        }
        return true
    }

    private fun withdrawAppInventoryAccess() {
        val context = applicationContext
        val connectionPreferences = context.getSharedPreferences("connection", MODE_PRIVATE)
        Connection.busy = true
        Connection.disconnectRequested = true
        Connection.scope.launch {
            var tunnelStopped = false
            try {
                check(Connection.persistDesiredConnectionIntent(context, desired = false)) {
                    "Could not persist VPN disconnect intent"
                }
                val backend = Connection.backend ?: GoBackend(context).also { Connection.backend = it }
                val result = withContext(Dispatchers.IO) { backend.setState(Connection.tunnel, Tunnel.State.DOWN, null) }
                check(result == Tunnel.State.DOWN)
                tunnelStopped = true
                Connection.connected = false
                Connection.state = Connection.State.DISCONNECTED
                Connection.activeConfig = null
                Connection.activeProfileId = null
                Connection.recentHandshake = false
                Connection.latestHandshakeAtMs = 0L
                Connection.handshakeStartedAtMs = 0L
                Connection.tunnelStartedAtMs = 0L
                Connection.receivedBytes = 0L
                Connection.sentBytes = 0L
                Connection.downloadBytesPerSecond = 0L
                Connection.uploadBytesPerSecond = 0L
                Connection.launchAfterHandshake = null
                context.stopService(Intent(context, ConnectionService::class.java))
                check(AppInventoryConsentStore.from(context).revoke())
                appInventoryDisclosureDeclinedThisSession = true
                apps = emptyList()
                appsLoading = false
                appsAvailable = false
                showAppInventoryDisclosure = false
                message = getString(R.string.app_inventory_withdrawn)
            } catch (_: Exception) {
                Connection.restoreDesiredIntentAfterDisconnectFailure(connectionPreferences, Connection.connected)
                message = getString(
                    if (tunnelStopped) R.string.app_inventory_consent_save_failed
                    else R.string.app_inventory_withdraw_disconnect_failed
                )
            } finally {
                Connection.disconnectRequested = false
                Connection.busy = false
                OurRouteTileService.refresh(context)
            }
        }
    }
}
