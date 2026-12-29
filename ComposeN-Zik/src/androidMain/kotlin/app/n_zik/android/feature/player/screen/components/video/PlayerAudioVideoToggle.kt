package app.n_zik.android.feature.player.screen.components.video

import androidx.compose.foundation.Image
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.app.navigation.nav.GlassNavigationTabs
import app.n_zik.android.app.navigation.nav.LocalGlassTabReplica
import app.n_zik.android.app.navigation.nav.LocalGlassTabScale
import app.n_zik.android.design.glass.actions.GlassActionCellHeight
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.feedback.LocalGlassRippleActive
import app.n_zik.android.design.glass.feedback.glassGroupPressMotion
import app.n_zik.android.design.glass.feedback.retainGlassButtonGesture
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.player.components.actions.LocalPlayerActionAvailable
import app.n_zik.android.feature.player.components.actions.LocalPlayerActionToolbarBackdrop
import app.n_zik.android.feature.player.components.actions.LocalPlayerToolbarScrolling
import app.n_zik.android.feature.player.components.background.LocalPlayerBackdropSampling

internal fun GlassSettings.audioVideoTabs(bottomToolbar: Boolean, scrollingToolbar: Boolean): GlassSettings {
    val tabs = copy(
        areaModes = areaModes + (GlassArea.Nav to mode(GlassArea.ActionButtons)),
        jellyEnabled = jellyEnabled && !(bottomToolbar && scrollingToolbar),
    )
    return if (bottomToolbar) tabs else tabs.forArea(GlassArea.Nav)
}

// UI reference: Metrolist KMP (GPL-3.0), classic player mode selector and MusicVideoSurface.
@Composable
internal fun PlayerAudioVideoToggle(
    session: PlayerMusicVideo,
    modifier: Modifier = Modifier,
    onSearchManually: () -> Unit,
    interactive: Boolean = true,
    height: Dp = GlassActionCellHeight,
    bottomToolbar: Boolean = false,
) {
    val inputEnabled = interactive && LocalPlayerActionAvailable.current
    val scrollingToolbar = LocalPlayerToolbarScrolling.current
    val palette = colorPalette()
    val glass = rememberGlassSettings(GlassScope.PlayerActions)
    val navbarGlass = glass.audioVideoTabs(bottomToolbar, scrollingToolbar)
    val useGlass = navbarGlass.usesGlassMaterial(GlassArea.Nav)
    val sampling = LocalPlayerBackdropSampling.current
    var toggleBounds by remember { mutableStateOf<Rect?>(null) }
    // Sample the header separately to keep the shared title and transport background unchanged.
    val header = toggleBounds?.let { sampling?.colorAt(it) }
    val plate = if (useGlass) glassFilmColor(navbarGlass, role = null, menu = false)
        else if (bottomToolbar) Color.Transparent else palette.background2
    val toggleSurface = header?.let { effectiveSurfaceColor(it, plate) }
        ?: plate.takeIf { it.alpha == 1f }
    val shape = uiRoundnessShape()
    val manualSearchLabel = stringResource(R.string.player_video_search_manually)
    val modeButton: @Composable (Boolean, Modifier) -> Unit = { video, slot ->
        AudioVideoModeButton(
            session, video, slot, bottomToolbar, scrollingToolbar, navbarGlass, inputEnabled,
            palette, shape, toggleSurface, plate, manualSearchLabel, onSearchManually,
        )
    }
    SurfaceForegroundContent(toggleSurface) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            val toggleModifier = Modifier.height(height).width(96.dp).selectableGroup()
                .onGloballyPositioned { toggleBounds = it.boundsInWindow() }
            if (useGlass) {
                GlassRippleProvider(navbarGlass) {
                    // Start the indicator at the resolved opening mode. Only in-player changes animate.
                    key(session.openingSelection) {
                        val backdrop = LocalPlayerActionToolbarBackdrop.current ?: LocalGlassBackdrop.current
                        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                            GlassNavigationTabs(
                                selectedIndex = if (session.selected) 1 else 0,
                                indices = listOf(0, 1),
                                onTabChanged = { if (inputEnabled) session.chooseMode(it == 1) },
                                settings = navbarGlass,
                                vertical = false,
                                modifier = toggleModifier,
                                drawContainer = !bottomToolbar,
                                externalSurfaceBackdrop = if (bottomToolbar) backdrop else null,
                                containerShape = shape,
                                dragSelectedTab = false,
                                containerFilm = Color.Transparent,
                                contentInset = if (bottomToolbar) 0.dp else 4.dp,
                                allowIndicatorOverflow = bottomToolbar,
                            ) {
                                modeButton(false, Modifier.fillMaxSize())
                                modeButton(true, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            } else {
                Row(
                    toggleModifier.then(if (bottomToolbar) Modifier
                        else Modifier.glassAreaContour(glass, GlassArea.ActionButtons, shape)
                            .clip(shape).background(palette.background2).padding(2.dp)),
                ) {
                    modeButton(false, Modifier.weight(1f).fillMaxSize())
                    modeButton(true, Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun AudioVideoModeButton(
    session: PlayerMusicVideo,
    video: Boolean,
    slot: Modifier,
    bottomToolbar: Boolean,
    scrollingToolbar: Boolean,
    navbarGlass: GlassSettings,
    inputEnabled: Boolean,
    palette: ColorPalette,
    shape: Shape,
    toggleSurface: Color?,
    plate: Color,
    manualSearchLabel: String,
    onSearchManually: () -> Unit,
) {
    val useGlass = navbarGlass.usesGlassMaterial(GlassArea.Nav)
    val selected = session.selected == video
    val label = stringResource(if (video) R.string.player_video_mode else R.string.player_audio_mode)
    val replica = LocalGlassTabReplica.current
    val scale = LocalGlassTabScale.current
    val indication = if (!useGlass || LocalGlassRippleActive.current) LocalIndication.current else null
    val interaction = remember { MutableInteractionSource() }
    val keepGlassGesture = bottomToolbar && useGlass && !scrollingToolbar && navbarGlass.jellyEnabled
    val tint = modeGlyphTint(useGlass, selected, replica, palette, toggleSurface, plate)
    val button = slot.then(if (useGlass) {
        Modifier.graphicsLayer { scaleX = scale(); scaleY = scale() }.clip(shape)
    } else {
        Modifier.clip(shape).background(if (selected) palette.accent else Color.Transparent)
    })
    Box(
        button.then(
            if (replica || !inputEnabled) Modifier else modeButtonInput(
                keepGlassGesture, interaction, bottomToolbar, indication, video,
                manualSearchLabel, label, onSearchManually, session, selected,
            )
        ),
        contentAlignment = Alignment.Center,
    ) {
        ModeGlyph(video, selected, session, tint)
    }
}

@Composable
private fun modeGlyphTint(
    useGlass: Boolean,
    selected: Boolean,
    replica: Boolean,
    palette: ColorPalette,
    toggleSurface: Color?,
    plate: Color,
): Color {
    val originalTint = when {
        useGlass && (selected || replica) -> palette.text
        useGlass -> palette.textSecondary
        selected -> palette.onAccent
        else -> palette.text
    }
    val glyphPlate = if (!useGlass && selected) palette.accent else toggleSurface ?: plate
    return surfaceGlyphColor(originalTint, glyphPlate)
}

@Composable
private fun modeButtonInput(
    keepGlassGesture: Boolean,
    interaction: MutableInteractionSource,
    bottomToolbar: Boolean,
    indication: Indication?,
    video: Boolean,
    manualSearchLabel: String,
    label: String,
    onSearchManually: () -> Unit,
    session: PlayerMusicVideo,
    selected: Boolean,
): Modifier {
    val showLabel: () -> Unit = { Toaster.i(label) }
    return Modifier
        .retainGlassButtonGesture(keepGlassGesture)
        .glassGroupPressMotion(interaction, enabled = keepGlassGesture)
        .combinedClickable(
            interactionSource = if (bottomToolbar) interaction else null,
            indication = indication,
            role = Role.RadioButton,
            onLongClickLabel = if (video) manualSearchLabel else label,
            onLongClick = if (video) onSearchManually else showLabel,
            onClick = { session.chooseMode(video) },
        )
        .semantics {
            contentDescription = label
            this.selected = selected
        }
}

@Composable
private fun ModeGlyph(video: Boolean, selected: Boolean, session: PlayerMusicVideo, tint: Color) {
    if (video && selected && !session.ready) {
        InlineCircularLoader(Modifier.size(16.dp), color = tint)
    } else {
        Image(
            painterResource(if (video) R.drawable.video else R.drawable.headphones),
            null,
            Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}
