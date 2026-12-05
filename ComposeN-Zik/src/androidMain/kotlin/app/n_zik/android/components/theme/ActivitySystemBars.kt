package app.n_zik.android.components.theme

import android.graphics.Color.TRANSPARENT
import android.os.Build
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

import app.n_zik.android.utils.isAtLeastAndroid6
import app.n_zik.android.utils.isAtLeastAndroid8

internal class ActivitySystemBars(
    private val currentWindow: () -> Window,
    private val readHideStatusBar: () -> Boolean,
) {
    private val window get() = currentWindow()
    private val systemBarAppearanceOwner = SystemBarAppearanceOwner()
    private data class PlayerSystemBarWindowState(
        val statusColor: Int,
        val navigationColor: Int,
        val statusContrast: Boolean,
        val navigationContrast: Boolean,
    )
    private var playerSystemBarWindowState: PlayerSystemBarWindowState? = null

    fun setPageAppearance(isDark: Boolean) {
        systemBarAppearanceOwner.updatePage(isDark)?.let { applySystemBarAppearance(it, updateVisibility = true) }
    }

    @Suppress("DEPRECATION") // Pre-edge-to-edge Android versions still honor these window colors.
    fun setPlayerAppearance(appearance: SystemBarAppearance?) {
        if (appearance != null && playerSystemBarWindowState == null) {
            playerSystemBarWindowState = PlayerSystemBarWindowState(
                window.statusBarColor,
                window.navigationBarColor,
                Build.VERSION.SDK_INT >= 29 && window.isStatusBarContrastEnforced,
                Build.VERSION.SDK_INT >= 29 && window.isNavigationBarContrastEnforced,
            )
            window.statusBarColor = TRANSPARENT
            window.navigationBarColor = TRANSPARENT
            if (Build.VERSION.SDK_INT >= 29) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
        } else if (appearance == null) {
            playerSystemBarWindowState?.let { previous ->
                window.statusBarColor = previous.statusColor
                window.navigationBarColor = previous.navigationColor
                if (Build.VERSION.SDK_INT >= 29) {
                    window.isStatusBarContrastEnforced = previous.statusContrast
                    window.isNavigationBarContrastEnforced = previous.navigationContrast
                }
            }
            playerSystemBarWindowState = null
        }
        systemBarAppearanceOwner.updatePlayer(appearance)?.let { applySystemBarAppearance(it, updateVisibility = false) }
    }

    private fun applySystemBarAppearance(
        appearance: SystemBarAppearance,
        updateVisibility: Boolean,
    ) {
        val hideStatusBar = readHideStatusBar()
        with(WindowCompat.getInsetsController(window, window.decorView)) {
            isAppearanceLightStatusBars = !appearance.statusIsDark
            isAppearanceLightNavigationBars = !appearance.navigationIsDark
            if (updateVisibility && hideStatusBar) {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.statusBars())
            } else if (updateVisibility) {
                show(WindowInsetsCompat.Type.statusBars())
            }
        }

        if (!isAtLeastAndroid6) {
            @Suppress("DEPRECATION")
            window.statusBarColor =
                (if (appearance.statusIsDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }

        if (!isAtLeastAndroid8) {
            @Suppress("DEPRECATION")
            window.navigationBarColor =
                (if (appearance.navigationIsDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
    }
}
