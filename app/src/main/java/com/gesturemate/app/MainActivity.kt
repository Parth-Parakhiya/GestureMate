package com.gesturemate.app

import android.Manifest
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.play.core.review.ReviewManagerFactory

private const val REVIEW_AFTER_SUCCESSES = 20
private const val ISSUES_URL = "https://github.com/Parth-Parakhiya/GestureMate/issues/new"
private const val SUPPORT_EMAIL = "parthparakhiya.dev@gmail.com"
private const val KEY_STACK = "stack"
private const val KEY_ONBOARDING = "onboarding"
private const val EXTRA_FEATURE = "com.gesturemate.app.FEATURE"
private const val EXTRA_STATUS = "com.gesturemate.app.STATUS"

/** Everything the screen needs to know about the outside world, refreshed on resume. */
data class AppStatus(
    val serviceOn: Boolean = false,
    val serviceStopped: Boolean = false,
    val conflict: Boolean = false,
    val homeChecked: Boolean = false,
    val lockScreenChecked: Boolean = false,
    val drawerChecked: Boolean = false,
    val checksDismissed: Boolean = false,
    /** TalkBack (touch exploration) intercepts touches, so tap detection can't work. */
    val touchExploration: Boolean = false,
    /** Special access some gestures and actions need. */
    val dndAccess: Boolean = false,
    val writeSettings: Boolean = false,
    /** The island's notification access and the Nearby devices permission (both optional). */
    val islandListener: Boolean = false,
    val bluetooth: Boolean = false,
    /** Android's Advanced Protection is on: it keeps non-tool accessibility services off. */
    val advancedProtection: Boolean = false,
    /** Android may show GestureMate's notifications (the "GestureMate is off" warning needs them). */
    val notifications: Boolean = true,
    /** Android restricts GestureMate in the background (the app's Battery setting). */
    val backgroundRestricted: Boolean = false,
    /** Gestures are paused from the tile or the Status page. */
    val paused: Boolean = false,
)

class MainActivity : ComponentActivity() {

    private var status by mutableStateOf(AppStatus())
    private var onboarding by mutableStateOf(false)
    /** The pages the user went through; a new copy on every change so Compose sees it. */
    private var stack by mutableStateOf(BackStack())

    /** The row search opened the top page for; cleared by any other move. */
    private var highlight by mutableStateOf<Highlight?>(null)

    private fun open(page: Page) {
        highlight = null
        stack = stack.copy().also { it.push(page) }
    }

    private fun back() {
        highlight = null
        if (stack.depth > 1) stack = stack.copy().also { it.pop() }
    }

    private fun openFromSearch(path: List<Page>, row: String) {
        stack = BackStack(path)
        highlight = Highlight(row)
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Watchdog.schedule(this)

        val serviceOn = AccessibilityStatus.isGestureMateEnabled(this)
        if (serviceOn && !Prefs.onboarded(this)) markOnboarded() // existing users skip the intro
        // Keep the current page, and the way back, across rotation, theme changes and process death.
        onboarding = savedInstanceState?.getBoolean(KEY_ONBOARDING) ?: !Prefs.onboarded(this)
        stack = BackStack.decode(savedInstanceState?.getString(KEY_STACK))
        if (savedInstanceState == null) openFeatureFrom(intent)

        setContent {
            GestureMateTheme {
                val openAccessibility: () -> Unit = { openAccessibility(this@MainActivity) }
                // Held here, outside the page switch, so going back to the list
                // lands where you left it.
                val homeScroll = rememberScrollState()
                @OptIn(ExperimentalMaterial3Api::class)
                val homeBar = rememberTopAppBarState()
                val pageContent: @Composable (Page) -> Unit = { page ->
                    CompositionLocalProvider(LocalHighlight provides highlight.takeIf { page == stack.top }) {
                        when (page) {
                            Page.Home -> HomeScreen(
                                scroll = homeScroll,
                                appBar = homeBar,
                                status = status,
                                onOpenAccessibility = openAccessibility,
                                onShowDisclosure = { open(Page.Disclosure) },
                                onAddTile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    { addTile() }
                                } else {
                                    null
                                },
                                onLockNow = { GestureMateService.lockOrPrompt(this@MainActivity) },
                                onRemindChanged = { on ->
                                    if (on) askForNotifications() else Watchdog.check(this@MainActivity) // clears it
                                },
                                onDismissChecks = {
                                    QuickChecks.dismiss(this@MainActivity)
                                    refreshStatus()
                                },
                                onOpenExclusions = { open(Page.Exclusions) },
                                onOpenFeature = { open(Page.Gesture(it)) },
                                onReportByEmail = { reportByEmail() },
                                onReportOnGitHub = { reportOnGitHub() },
                                onSearch = { path, row -> openFromSearch(path, row) },
                                onOpenStatus = { open(Page.Status) },
                                onOpenRecording = { open(Page.Record) },
                                onResume = { Prefs.setPaused(this@MainActivity, false) },
                            )
                            Page.Exclusions -> ExclusionsScreen(onBack = { back() })
                            is Page.Gesture -> GestureScreen(
                                feature = page.feature,
                                status = status,
                                onOpenExclusions = { open(Page.Exclusions) },
                                onOpenAlerts = { open(Page.IslandAlerts(it)) },
                                onBack = { back() },
                            )
                            is Page.IslandAlerts -> AlertGroupPage(page.group, status, onBack = { back() })
                            Page.Status -> StatusPage(
                                status = status,
                                onBack = { back() },
                                onTurnOn = {
                                    if (Prefs.disclosureAgreed(this@MainActivity)) openAccessibility() else open(Page.Disclosure)
                                },
                                onOpenSettings = openAccessibility,
                                onOpenSecurity = { openSecuritySettings(this@MainActivity) },
                                onRecheck = { refreshStatus() },
                                paused = status.paused,
                                onPause = { Prefs.setPaused(this@MainActivity, it) },
                            )
                            Page.Record -> RecordingPage(status = status, onBack = { back() })
                            Page.Disclosure -> DisclosurePage(
                                onAgree = { Prefs.agreeToDisclosure(this@MainActivity); back(); openAccessibility() },
                                onDecline = { back() },
                            )
                        }
                    }
                }
                if (onboarding) {
                    OnboardingScreen(
                        serviceOn = status.serviceOn,
                        onOpenAccessibility = openAccessibility,
                        onFinish = { completed ->
                            markOnboarded()
                            onboarding = false
                            // Only someone who finished setup gets asked about reminders.
                            if (completed && Prefs.remind(this@MainActivity)) askForNotifications()
                        },
                    )
                } else {
                    PagesHost(stack = stack, onBack = { back() }, content = pageContent)
                }
            }
        }
        if (savedInstanceState == null && Prefs.onboarded(this) && Prefs.everEnabled(this) && Prefs.remind(this)) {
            askForNotifications()
        }
    }

    override fun onResume() {
        super.onResume()
        // The panel's Edit button, even if Android brought us back without its intent.
        PageRequest.take()?.let { openFeature(it, "request") }
        refreshStatusSoon()
        Watchdog.check(this)
        maybeAskForReview()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Refresh now, and again shortly after: Android binds the service a moment
     * after the setting flips, and until then it would look "stopped".
     */
    private fun refreshStatusSoon() {
        refreshStatus()
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ refreshStatus() }, 1_200)
    }

    /** Refresh as soon as the accessibility setting changes, even while GestureMate is open. */
    private val accessibilityObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) = refreshStatusSoon()
    }

    /** A pause from the tile while GestureMate is open: Home's card and the Status switch follow. */
    private val pauseListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_PAUSED) refreshStatus()
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            false,
            accessibilityObserver,
        )
        Prefs.device(this).registerOnSharedPreferenceChangeListener(pauseListener)
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(accessibilityObserver)
        Prefs.device(this).unregisterOnSharedPreferenceChangeListener(pauseListener)
        mainHandler.removeCallbacksAndMessages(null)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_STACK, stack.encode())
        outState.putBoolean(KEY_ONBOARDING, onboarding)
    }

    @Deprecated("AppWidgetHost only reports a widget's setup screen through onActivityResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!IslandWidgetSetup.onResult(this, requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFeatureFrom(intent)
    }

    /** Opened from the shortcuts panel's Edit button (or similar): go straight to that page. */
    private fun openFeatureFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_STATUS, false) == true && Prefs.onboarded(this)) {
            highlight = null
            stack = BackStack(listOf(Page.Home, Page.Status))
            return
        }
        val name = intent?.getStringExtra(EXTRA_FEATURE) ?: return
        Feature.entries.firstOrNull { it.name == name }?.let { openFeature(it, "intent") }
    }

    private fun openFeature(f: Feature, from: String) {
        if (!Prefs.onboarded(this)) return
        if (BuildConfig.DEBUG) Log.d("GestureMate", "launch: open ${f.name} ($from)")
        highlight = null
        stack = BackStack(listOf(Page.Home, Page.Gesture(f)))
    }

    /** Phone and app details that make a problem report reproducible. Nothing personal. */
    private fun diagnostics(): String {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val home = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        return """
            Phone: ${Build.MANUFACTURER} ${Build.MODEL}
            Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            GestureMate: $version
            Launcher: $home
            Status bar in apps: ${Prefs.statusBar(this)}, tap speed: ${Prefs.timeout(this)} ms
        """.trimIndent()
    }

    /**
     * Opens the user's email app with a pre-filled report. GestureMate itself has no
     * internet access; nothing is sent unless the user sends the email.
     */
    private fun reportByEmail() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.feedback_email_subject))
            .putExtra(Intent.EXTRA_TEXT, getString(R.string.feedback_email_body) + "\n\n---\n" + diagnostics())
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(
                    this, getString(R.string.feedback_no_email, SUPPORT_EMAIL), Toast.LENGTH_LONG,
                ).show()
            }
    }

    /** Opens a pre-filled public GitHub issue in the browser. */
    private fun reportOnGitHub() {
        val body = "**What happened?**\n\n\n**What did you expect?**\n\n\n---\n" + diagnostics()
        val url = Uri.parse(ISSUES_URL).buildUpon()
            .appendQueryParameter("labels", "bug")
            .appendQueryParameter("body", body)
            .build()
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
            .onFailure { Toast.makeText(this, ISSUES_URL, Toast.LENGTH_LONG).show() }
    }

    private fun markOnboarded() {
        Prefs.state(this).edit().putBoolean(Prefs.KEY_ONBOARDED, true).apply()
    }

    /**
     * Ask for a Play rating once, after GestureMate has proven itself (20 successful
     * taps). Google decides whether the dialog actually appears; this is a
     * no-op for builds not installed from Google Play.
     */
    private fun maybeAskForReview() {
        val prefs = Prefs.state(this)
        if (onboarding || stack.top != Page.Home || prefs.getBoolean(Prefs.KEY_REVIEW_ASKED, false)) return
        if (prefs.getInt(Prefs.KEY_SUCCESS_COUNT, 0) < REVIEW_AFTER_SUCCESSES) return
        prefs.edit().putBoolean(Prefs.KEY_REVIEW_ASKED, true).apply()
        val manager = ReviewManagerFactory.create(this)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful && !isFinishing) manager.launchReviewFlow(this, task.result)
        }
    }

    private fun refreshStatus() {
        val on = AccessibilityStatus.isGestureMateEnabled(this)
        status = AppStatus(
            serviceOn = on,
            serviceStopped = on && Watchdog.state(this) == Watchdog.State.STOPPED,
            conflict = AccessibilityStatus.hasConflict(this),
            homeChecked = QuickChecks.isDone(this, QuickChecks.Item.HOME),
            lockScreenChecked = QuickChecks.isDone(this, QuickChecks.Item.LOCK_SCREEN),
            drawerChecked = QuickChecks.isDone(this, QuickChecks.Item.DRAWER),
            checksDismissed = QuickChecks.isDismissed(this),
            touchExploration = getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled,
            dndAccess = ActionRunner.hasAccess(this, TapAction.Needs.DND_ACCESS),
            writeSettings = ActionRunner.hasAccess(this, TapAction.Needs.WRITE_SETTINGS),
            islandListener = com.gesturemate.app.island.IslandListener.granted(this),
            bluetooth = com.gesturemate.app.island.SystemEvents.bluetoothGranted(this),
            advancedProtection = AccessibilityStatus.advancedProtectionOn(this),
            notifications = getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            backgroundRestricted = StatusChecks.backgroundRestricted(this),
            paused = Prefs.paused(this),
        )
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        /** Opens GestureMate on a gesture's settings page. */
        fun intentFor(context: android.content.Context, feature: Feature): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_FEATURE, feature.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Opens GestureMate on the Status page ("Needs access" tapped). */
        fun intentForStatus(context: android.content.Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_STATUS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    private fun addTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, GestureMateTile::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_tile_lock),
            mainExecutor,
        ) { }
    }
}
