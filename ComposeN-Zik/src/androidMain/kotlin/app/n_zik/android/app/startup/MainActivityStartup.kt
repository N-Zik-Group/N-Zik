package app.n_zik.android.app.startup

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.kieronquinn.monetcompat.core.MonetCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.startup.showStaleDownloadStartupWarning
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import timber.log.Timber

import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.data.settings.ensureDefaultColorPaletteMode
import app.n_zik.android.data.settings.ensurePlayerBehaviorDefaults
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.configuration.applyDeferredImportedAppLanguage
import app.n_zik.android.data.settings.closeWithBackButtonKey
import app.n_zik.android.data.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.data.settings.preferences

internal fun Context.initializeLaunchPreferences() {
    // A cold profile shortcut can change the active store after application startup.
    ensureDefaultColorPaletteMode(preferences)
    ensurePlayerBehaviorDefaults(preferences)
    applyDeferredImportedAppLanguage()
}

internal fun ComponentActivity.registerStartupCookieWarning() {
    val message = when (MainApplication.cookieStatus) {
        MainApplication.CookieStatus.INVALID -> R.string.account_youtube_cookie_invalid
        MainApplication.CookieStatus.EXPIRED -> R.string.account_youtube_session_expired
        MainApplication.CookieStatus.NOT_LOGGED_IN, MainApplication.CookieStatus.VALID -> return
    }
    lifecycleScope.launch {
        delay(3_000)
        Toaster.e(message)
    }
}

internal fun ComponentActivity.observeWindowPreferences() {
    val preferences = preferences
    // Register before navigation so Back can still dismiss dialogs and pop screens.
    val backFallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = Unit
        }.also { onBackPressedDispatcher.addCallback(it) }
    } else null

    fun applyWindowPreferences(key: String?) {
        if (key == null || key == isKeepScreenOnEnabledKey) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (preferences.getBoolean(isKeepScreenOnEnabledKey, false)) window.addFlags(flag)
            else window.clearFlags(flag)
        }
        if (key == null || key == closeWithBackButtonKey) {
            backFallback?.isEnabled = !preferences.getBoolean(closeWithBackButtonKey, true)
        }
    }

    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> applyWindowPreferences(key) }
    preferences.registerOnSharedPreferenceChangeListener(listener)
    applyWindowPreferences(null)
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
            backFallback?.remove()
            owner.lifecycle.removeObserver(this)
        }
    })
}

internal fun ComponentActivity.initializeLibraryWindow(): MonetCompat {
    MonetCompat.enablePaletteCompat()

    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.dark(
            scrim = Color.Transparent.toArgb(),
        ),
        navigationBarStyle = SystemBarStyle.light(
            scrim = Color.Transparent.toArgb(),
            darkScrim = Color.Transparent.toArgb()
        )
    )

    WindowCompat.setDecorFitsSystemWindows(window, false)

    MonetCompat.setup(this)
    return MonetCompat.getInstance()
}

internal class MainActivityStaleDownloadWarning(private val activity: ComponentActivity) {
    private var hasWindowFocus = false

    fun observe() {
        activity.lifecycleScope.launch {
            MyDownloadHelper.pendingStaleStartupCount.collect { count ->
                if (count > 0) consume()
            }
        }
    }

    fun onWindowFocusChanged(hasFocus: Boolean, libraryUiStarted: Boolean) {
        hasWindowFocus = hasFocus
        Timber.tag(PLAYBACK_DIAG_TAG).i(
            "UI_WINDOW_FOCUS hasFocus=%b lifecycle=%s", hasFocus, activity.lifecycle.currentState
        )
        if (hasFocus && libraryUiStarted) consume()
    }

    fun consume() {
        val count = MyDownloadHelper.pendingStaleStartupCount.value
        if (count > 0 && hasWindowFocus) {
            MyDownloadHelper.pendingStaleStartupCount.value = 0
            showStaleDownloadStartupWarning(activity.resources, count)
        }
    }
}
