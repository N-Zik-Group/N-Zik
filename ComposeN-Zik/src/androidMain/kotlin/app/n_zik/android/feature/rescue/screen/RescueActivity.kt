package app.n_zik.android.feature.rescue.screen

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Process
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kieronquinn.monetcompat.core.MonetCompat
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.MainApplication
import app.n_zik.android.design.layout.InterfaceLayoutDirection
import app.n_zik.android.data.backup.startup.LibraryStartupState
import app.n_zik.android.core.rescue.process.RescueProcess
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.colorPaletteOf
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.design.helpers.ui.setDefaultPalette

/**
 * Lightweight Activity that runs in the `:rescue` process.
 *
 * [MainApplication.onCreate] returns early when `!isMainProcess()`, so no heavy app
 * initialization runs here (no Room, no `Dependencies`, no `appContext()`, no player):
 * only [android.content.Context] and raw files.
 *
 * Timber is not planted in the `:rescue` process (the tree lives in MainApplication): debug
 * builds plant a DebugTree here, release stays silent on purpose — this process handles
 * credentials.
 *
 * An [AppCompatActivity] (not a bare [androidx.activity.ComponentActivity]): the window is set
 * up exactly like MainActivity's (same theme, same AppCompat sub-decor) so the edge-to-edge
 * content stretches behind the navigation buttons like in the main app, instead of a band of
 * window background above them.
 */
class RescueActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.DEBUG && Timber.forest().isEmpty()) {
            Timber.plant(Timber.DebugTree())
        }
        Timber.tag(TAG).i("Rescue Center started in process %d", Process.myPid())

        // The Rescue Center exists precisely so its write actions can run without the main
        // process: ask it to end itself the moment the screen opens (broadcast + safety-net
//
        // flag), whatever the entry point (launcher shortcut or in-app menu).
        //
        // But only when the main process is (likely) alive: when it is already dead (marker
        // stale/absent, or the trustworthy probe says so below 31) no kill request is recorded
//
        // at all — a stale flag would make the next healthy launch end itself at startup. The
        // status line shows "stopped" immediately in that case and the kill button stays disabled.
        if (RescueProcess.isMainProcessLikelyAlive(this)) {
            RescueProcess.requestKillMain(this)
        } else {
            Timber.tag(TAG).i(
                "Main process not alive (marker stale/absent): no kill request recorded on open"
            )
        }

        // Same system-bar setup as MainActivity: transparent bars, and the content
        // stretches behind the navigation buttons (the screen owns its insets).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(scrim = AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(
                scrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT
            )
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val startup = (application as? MainApplication)?.libraryStartup
        setContent {
            InterfaceLayoutDirection {
                if (startup != null) {
                    val state by startup.state.collectAsStateWithLifecycle()
                    if (state != LibraryStartupState.Ready) {
                        LibraryStartupScreen(state, startup::start)
                        return@InterfaceLayoutDirection
                    }
                }
                val systemDark = isSystemInDarkTheme()
                // Resolved once per system theme, never on recomposition: it reads preferences and may
                // set up MonetCompat.
                val (appearance, colorScheme) = remember(systemDark) { resolveRescueTheme(systemDark) }

                MaterialTheme(colorScheme = colorScheme) {
                    CompositionLocalProvider(LocalAppearance provides appearance) {
                        RescueScreen()
                    }
                }
            }
        }
    }

    /**
     * The Rescue Center theme: the app palette when it can be resolved, [ColorPalette.fallback]
     * otherwise. Any failure (corrupt preferences, MonetCompat not ready, ...) must not take the
     * recovery screen down with it: it exists precisely for when the app is in a bad state.
     *
     * [LocalAppearance] is provided from here: the main app's provider lives in the main process
     * only, and the shared dialog frame (issue #896) reads the appearance from it.
     */
    private fun resolveRescueTheme(systemDark: Boolean): Pair<Appearance, ColorScheme> {
        val (palette, lightTheme) = runCatching { appPaletteAndTheme(systemDark) }
            .onFailure { Timber.tag(TAG).e("App palette unavailable, using fallback: %s", it.javaClass.simpleName) }
            .getOrElse { ColorPalette.fallback to !systemDark }
        val appearance = Appearance(
            colorPalette = palette,
            typography = Typography.fallback,
            thumbnailShape = RoundedCornerShape(BoundedCornerSize(12.dp, 0.25f)),
            uiRoundnessShape = RoundedCornerShape(BoundedCornerSize(20.dp, 0.4f)),
            artistThumbnailShape = CircleShape
        )
        return appearance to colorSchemeFor(lightTheme, palette)
    }

    private fun colorSchemeFor(lightTheme: Boolean, palette: ColorPalette): ColorScheme =
        if (lightTheme) {
            lightColorScheme(
                background = palette.background0,
                surface = palette.background1,
                surfaceVariant = palette.background2,
                onSurface = palette.text,
                onSurfaceVariant = palette.textSecondary,
                primaryContainer = palette.background2,
                onPrimaryContainer = Color.Black,
                primary = palette.accent
            )
        } else {
            darkColorScheme(
                background = palette.background0,
                surface = palette.background1,
                surfaceVariant = palette.background2,
                onSurface = palette.text,
                onSurfaceVariant = palette.textSecondary,
                primaryContainer = palette.background2,
                onPrimaryContainer = Color.White,
                primary = palette.accent
            )
        }

    /** Best-effort app palette + whether the light theme applies (reads preferences). */
    private fun appPaletteAndTheme(systemDark: Boolean): Pair<ColorPalette, Boolean> {
        val prefs = preferences
        val paletteName = prefs.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
        val paletteMode = prefs.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark)
        val customColor = prefs.getInt(customColorKey, Color.Green.hashCode())

        val lightTheme = paletteMode == ColorPaletteMode.Light ||
            (paletteMode == ColorPaletteMode.System && !systemDark)

        var palette = colorPaletteOf(paletteName, paletteMode, !lightTheme)

        when (paletteName) {
            // Best effort in the :rescue process
            ColorPaletteName.MaterialYou -> runCatching {
                MonetCompat.enablePaletteCompat()
                MonetCompat.setup(this)
                val monet = MonetCompat.getInstance()
                monet.setDefaultPalette()
                dynamicColorPaletteOf(Color(monet.getAccentColor(this)), !lightTheme)
            }.onSuccess {
                palette = it
            }.onFailure {
                Timber.tag(TAG).e("MonetCompat not ready: %s", it.javaClass.simpleName)
            }

            ColorPaletteName.CustomColor -> palette = dynamicColorPaletteOf(Color(customColor), !lightTheme)

            else -> Unit
        }

        return palette to lightTheme
    }

    private companion object {
        const val TAG = "RescueActivity"
    }
}
