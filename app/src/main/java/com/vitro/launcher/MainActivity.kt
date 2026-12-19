package com.vitro.launcher

import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import com.vitro.launcher.ui.FormFactor
import com.vitro.launcher.ui.LauncherRoot
import com.vitro.launcher.ui.LocalPrefs
import com.vitro.launcher.ui.LocalState
import com.vitro.launcher.ui.formFactorOf
import kotlin.math.roundToInt

private const val REQ_BIND = 41
private const val REQ_CONFIGURE = 42

class MainActivity : ComponentActivity() {
    private val app get() = application as LauncherApp
    private var wentToApp = false
    private var pending: PendingWidget? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        // Phones keep the home screen upright like iOS; tablets rotate freely.

        app.state.launcher = { info, bounds ->
            val view = window.decorView
            val opts = if (!Motion.enabled) {
                ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()
            } else if (bounds != null) {
                ActivityOptions.makeScaleUpAnimation(
                    view, bounds.left.roundToInt(), bounds.top.roundToInt(),
                    bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1),
                ).toBundle()
            } else null
            val r = bounds?.let { android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt()) }
            if (app.apps.launch(info, r, opts)) wentToApp = true
        }

        app.state.requestAppWidget = { info, sx, sy -> beginAddWidget(info, sx, sy) }

        Motion.refresh(this, app.prefs.animations)
        if (!Motion.enabled) noWindowTransitions()

        // Own Recomposer so Compose animations follow the launcher's animation setting (system or forced).
        val composeContext = AndroidUiDispatcher.Main + Motion.durationScale
        recomposer = Recomposer(composeContext)
        composeScope = CoroutineScope(composeContext).also { s -> s.launch { recomposer.runRecomposeAndApplyChanges() } }
        val root = ComposeView(this).apply { setParentCompositionContext(recomposer) }
        setContentView(root)
        root.setContent {
            LaunchedEffect(app.prefs.layoutMode) {
                requestedOrientation = if (formFactorOf(this@MainActivity, app.prefs.layoutMode) == FormFactor.PHONE) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
            val wall by app.wallpapers.wall.collectAsState()
            LaunchedEffect(wall?.lightTop) {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = wall?.lightTop == true
            }
            LaunchedEffect(app.prefs.animations) { Motion.refresh(this@MainActivity, app.prefs.animations) }
            CompositionLocalProvider(LocalState provides app.state, LocalPrefs provides app.prefs) {
                LauncherRoot(onOpenSettings = { startActivity(Intent(this, SettingsActivity::class.java)) })
            }
        }
    }

    // ---- game controller: D-pad/stick/buttons drive the launcher; any touch hides the focus ring.

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.vitro.launcher.ui.Pad.onKey(event) { onBackPressedDispatcher.onBackPressed() }) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        if (com.vitro.launcher.ui.Pad.onMotion(ev)) return true
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) com.vitro.launcher.ui.Pad.onTouch()
        return super.dispatchTouchEvent(ev)
    }

    private lateinit var recomposer: Recomposer
    private lateinit var composeScope: CoroutineScope

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        composeScope.cancel()
    }

    /** No open/close window animation for the home screen (animations off). */
    private fun noWindowTransitions() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /** Drops any focused text field and the keyboard, so coming home never pops the keyboard. */
    private fun dropKeyboard() {
        currentFocus?.clearFocus()
        window.decorView.clearFocus()
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }

    // ---- real Android widgets: allocate → bind (may ask the user) → configure (if the widget has one) → place

    private fun beginAddWidget(info: AppWidgetProviderInfo, sx: Int, sy: Int) {
        val w = app.widgets
        val id = w.host.allocateAppWidgetId()
        pending = PendingWidget(id, info, sx, sy)
        if (w.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            configureOrPlace()
        } else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            @Suppress("DEPRECATION")
            runCatching { startActivityForResult(i, REQ_BIND) }.onFailure { cancelPending() }
        }
    }

    private fun configureOrPlace() {
        val p = pending ?: return
        val optional = Build.VERSION.SDK_INT >= 28 &&
            (p.info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (p.info.configure != null && !optional) {
            runCatching { app.widgets.host.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQ_CONFIGURE, null) }
                .onFailure { place() }
        } else place()
    }

    private fun place() {
        val p = pending ?: return
        pending = null
        app.state.addAppWidget(p.id, p.info.provider.flattenToString(), p.sx, p.sy)
    }

    private fun cancelPending() {
        pending?.let { app.widgets.delete(it.id) }
        pending = null
    }

    @Deprecated("Activity result API is overkill for two system screens")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_BIND -> if (resultCode == RESULT_OK) configureOrPlace() else cancelPending()
            REQ_CONFIGURE -> if (resultCode == RESULT_OK) place() else cancelPending()
        }
    }

    override fun onStart() {
        super.onStart()
        app.widgets.startListening()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            val alreadyOnHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0
            app.state.onHomePressed(alreadyOnHome)
            if (!Motion.enabled) noWindowTransitions()
        }
    }

    override fun onResume() {
        super.onResume()
        Motion.refresh(this, app.prefs.animations)
        if (!Motion.enabled) noWindowTransitions()
        if (!app.state.spotlight) dropKeyboard()
        app.apps.retryShortcuts(app.state.layout.allAppKeys())
        if (app.state.hasWidget(WidgetType.WEATHER)) com.vitro.launcher.weather.WeatherHub.refreshIfStale(this)
        if (wentToApp) {
            wentToApp = false
            app.state.resumeSignal++
        }
    }

    override fun onStop() {
        super.onStop()
        app.widgets.stopListening()
        // Leaving home (app launched, recents): drop transient UI like iOS does.
        app.state.contextMenu = null
        app.state.spotlight = false
        app.state.armed = null
        app.state.searchReset++
        dropKeyboard()
        if (app.state.drag != null) app.state.endDrag()
    }
}
