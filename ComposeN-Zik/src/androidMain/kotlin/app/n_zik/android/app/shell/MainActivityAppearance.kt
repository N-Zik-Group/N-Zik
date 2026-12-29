package app.n_zik.android.app.shell

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.nextvisualizer.options.VisualizerWhiteColorOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.MainActivity
import app.n_zik.android.design.glass.artwork.PlayerArtworkObservation
import app.n_zik.android.design.glass.artwork.rememberPlayerArtworkObservation
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.feature.player.components.artwork.ArtworkDisplayColors
import app.n_zik.android.feature.player.components.artwork.SharedArtworkColors
import app.n_zik.android.feature.player.components.artwork.rememberArtworkDisplayResult
import app.n_zik.android.feature.player.components.artwork.rememberScopedArtworkColorRevision
import app.n_zik.android.design.theme.DynamicAppearanceOwner
import app.n_zik.android.design.theme.NativeSurfaceMix
import app.n_zik.android.design.theme.forPaletteMode
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.lyricsColorKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.data.settings.visualizerWhiteColorOptionKey
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.nativeSurfaceMix
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.widgets.NZikWidgetManager

@Stable
internal class MainActivityAppearance(
    val playerArtwork: PlayerArtworkObservation,
    val playerUpdateTrigger: Int,
    val fadeFrom: MutableState<Appearance?>,
    val surfaceMix: State<NativeSurfaceMix>,
    val dynamicColors: State<ArtworkDisplayColors?>,
    val refreshPalette: (Player, () -> Boolean) -> Unit,
)

@Composable
@OptIn(UnstableApi::class)
internal fun MainActivity.rememberMainActivityAppearance(
    systemDark: State<Boolean>,
    appearanceState: MutableState<Appearance>,
    initializedAppearance: MutableState<Boolean>,
    coroutineScope: CoroutineScope,
): MainActivityAppearance {
    val isSystemInDarkTheme by systemDark
    var appearance by appearanceState
    fun computeAppearance(): Appearance = configuredAppearance(isSystemInDarkTheme)

    val fadeFrom = remember { mutableStateOf<Appearance?>(null) }
    var fadeFromAppearance by fadeFrom
    val dynamicColors = remember(preferences) { mutableStateOf<ArtworkDisplayColors?>(null) }
    var dynamicArtworkColors by dynamicColors

    fun appearanceSurfaceMix(palette: ColorPalette) = nativeSurfaceMix(
        preferences.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark),
        preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic),
        palette,
    )

    val surface = remember { mutableStateOf(appearanceSurfaceMix(appearance.colorPalette)) }
    var surfaceMix by surface

    fun updateAppearance(newAppearance: Appearance, animateGlobal: Boolean = false) {
        val target = newAppearance.forPaletteMode(preferences.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark))
        val targetSurfaceMix = appearanceSurfaceMix(target.colorPalette)
        if (target == appearance && targetSurfaceMix == surfaceMix) return
        fadeFromAppearance = if (animateGlobal) appearance else null
        appearance = target
        surfaceMix = targetSurfaceMix
    }

    val dynamicAppearanceOwner = remember(preferences, coroutineScope) {
        DynamicAppearanceOwner(
            preferences = preferences,
            scope = coroutineScope,
            systemIsDark = { isSystemInDarkTheme },
            loadPalette = { _, _ -> null },
            loadArtwork = { url ->
                SharedArtworkColors.load(this@rememberMainActivityAppearance, url)
            },
            publishArtwork = { colors, animate ->
                if (dynamicArtworkColors != colors) {
                    if (animate && fadeFromAppearance == null) fadeFromAppearance = appearance
                    dynamicArtworkColors = colors
                }
            },
            appearance = { appearance },
            publish = { next, animate -> updateAppearance(next, animate) },
            // Compose updates the bars from the displayed page color below.
            systemBars = {},
            saveWidget = { palette ->
                savePaletteForWidget(palette)
                val service = binder
                if (service != null) service.refreshArtworkWidgets()
                else coroutineScope.launch(NzikDispatchers.DATA) {
                    NZikWidgetManager.updateIdleWidgets(this@rememberMainActivityAppearance)
                }
            },
        )
    }
    DisposableEffect(dynamicAppearanceOwner) {
        dynamicAppearanceOwner.start()
        onDispose { dynamicAppearanceOwner.close() }
    }

    val playerUpdateTrigger by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0) ?: remember { mutableStateOf(0) }
    val playerArtwork = rememberPlayerArtworkObservation(binder?.player, playerUpdateTrigger)
    val latestPlayerArtwork by rememberUpdatedState(playerArtwork)
    fun setDynamicPalette(
        player: Player?,
        animateTheme: Boolean = false,
        shouldAnimate: () -> Boolean = { animateTheme },
    ) {
        val observation = latestPlayerArtwork
        if (observation.player !== player) return
        val artwork = observation.state.value
        val artworkUri = artwork?.uri
        dynamicAppearanceOwner.refresh(artworkUri, animateTheme,
            awaitArtworkMetadata = artwork?.mediaId != null, shouldAnimate = shouldAnimate)
    }

    ObserveArtworkChanges(playerArtwork) { setDynamicPalette(it, animateTheme = true) }

    ObserveThemeMode(
        isSystemInDarkTheme, initializedAppearance, appearanceState, ::computeAppearance, ::updateAppearance,
    ) { setDynamicPalette(it, animateTheme = true) }

    DisposableEffect(binder) {
        val listener = mainActivityPreferenceChanges(
            coroutineScope = coroutineScope,
            systemIsDark = { isSystemInDarkTheme },
            appearance = { appearance },
            setAppearance = { appearance = it },
            updateAppearance = ::updateAppearance,
            refreshDynamicPalette = { setDynamicPalette(binder?.player, animateTheme = true) },
            cancelDynamicAppearance = dynamicAppearanceOwner::cancel,
        )

        with(preferences) {
            registerOnSharedPreferenceChangeListener(listener)

            val colorPaletteName =
                getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
            if (colorPaletteName == ColorPaletteName.Dynamic) {
                // A disconnected service has unknown artwork, not an empty queue.
                binder?.player?.let { player ->
                    setDynamicPalette(player)
                }
            }

            onDispose {
                unregisterOnSharedPreferenceChangeListener(listener)
            }
        }
    }

    return MainActivityAppearance(
        playerArtwork = playerArtwork,
        playerUpdateTrigger = playerUpdateTrigger,
        fadeFrom = fadeFrom,
        surfaceMix = surface,
        dynamicColors = dynamicColors,
        refreshPalette = { player, shouldAnimate -> setDynamicPalette(player, shouldAnimate = shouldAnimate) },
    )
}

@Composable
@OptIn(UnstableApi::class)
private fun ObserveArtworkChanges(playerArtwork: PlayerArtworkObservation, refresh: (Player) -> Unit) {
    val artworkColorGeneration by SharedArtworkColors.generation.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val observedArtwork = playerArtwork.state.value
    val artworkProfile = ImageCacheFactory.rememberArtworkProfile()
    val sourceRevision = ImageCacheFactory.rememberArtworkRevision(observedArtwork?.uri, artworkProfile)
    val colorRevision = rememberScopedArtworkColorRevision(observedArtwork?.uri, artworkProfile)
    val artworkRevisions = Triple(artworkColorGeneration, sourceRevision, colorRevision)
    var requestedArtworkRevisions by remember(playerArtwork, observedArtwork, artworkProfile) {
        mutableStateOf(artworkRevisions)
    }
    LaunchedEffect(playerArtwork, observedArtwork, artworkRevisions) {
        val player = playerArtwork.player ?: return@LaunchedEffect
        if (requestedArtworkRevisions == artworkRevisions) return@LaunchedEffect
        requestedArtworkRevisions = artworkRevisions
        refresh(player)
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun MainActivity.ObserveThemeMode(
    isSystemInDarkTheme: Boolean,
    initializedAppearance: MutableState<Boolean>,
    appearanceState: MutableState<Appearance>,
    computeAppearance: () -> Appearance,
    updateAppearance: (Appearance, Boolean) -> Unit,
    refresh: (Player) -> Unit,
) {
    var hasInitializedAppearance by initializedAppearance
    val appearance by appearanceState
    LaunchedEffect(isSystemInDarkTheme) {
        if (!hasInitializedAppearance) {
            hasInitializedAppearance = true
            // The binder may already have extracted/restored the dynamic accent.
            // Do not replace it with the startup fallback just because this effect runs later.
            val paletteName = preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
            updateAppearance(if (paletteName == ColorPaletteName.Dynamic) appearance else computeAppearance(), false)
            return@LaunchedEffect
        }
        val colorPaletteName = preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
        if (colorPaletteName == ColorPaletteName.Dynamic) {
            binder?.player?.let { player ->
                refresh(player)
            }
        } else {
            val computed = computeAppearance()
            if (appearance.colorPalette != computed.colorPalette) {
                updateAppearance(computed, true)
            }
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
internal fun MainActivity.rememberMainActivityArtworkColors(
    selectedPaletteName: ColorPaletteName,
    glassMenuHost: GlassMenuHostState,
    isPlayerSheetExpanded: State<Boolean>,
    appearanceState: State<Appearance>,
    activityAppearance: MainActivityAppearance,
): ArtworkDisplayColors? {
    val appearance by appearanceState
    val playerArtwork = activityAppearance.playerArtwork
    val ambientCoverControls by rememberPreference(playerControlsColorsKey, PlayerControlsColors.Monochrome)
    val ambientLyricsColor by rememberPreference(lyricsColorKey, LyricsColor.White)
    val ambientVisualizerEnabled by rememberPreference(visualizerEnabledKey, false)
    val ambientVisualizerColor by rememberPreference(visualizerWhiteColorOptionKey, VisualizerWhiteColorOption.White)
    val usesDynamicArtwork = selectedPaletteName == ColorPaletteName.Dynamic
    val needsFixedArtwork = !usesDynamicArtwork && (rememberGlassSettings().enabled ||
        glassMenuHost.standaloneSettings || ambientCoverControls == PlayerControlsColors.Cover ||
        ambientLyricsColor == LyricsColor.Cover ||
        ambientVisualizerEnabled && ambientVisualizerColor == VisualizerWhiteColorOption.Cover)
    var fixedArtworkColors by remember(preferences) { mutableStateOf<ArtworkDisplayColors?>(null) }
    if (needsFixedArtwork) {
        val artwork = playerArtwork.state.value
        val result = rememberArtworkDisplayResult(artwork?.uri, appearance.colorPalette.isDark,
            awaitArtworkMetadata = artwork?.mediaId != null)
        if (result.resolved) SideEffect {
            if (fixedArtworkColors != result.colors) {
                if (!isPlayerSheetExpanded.value && activityAppearance.fadeFrom.value == null) {
                    activityAppearance.fadeFrom.value = appearance
                }
                fixedArtworkColors = result.colors
            }
        }
    }
    return if (usesDynamicArtwork) activityAppearance.dynamicColors.value else fixedArtworkColors.takeIf { needsFixedArtwork }
}
