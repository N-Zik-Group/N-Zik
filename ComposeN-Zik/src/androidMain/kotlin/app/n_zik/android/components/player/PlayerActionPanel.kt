package app.n_zik.android.components.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.forArea
import app.n_zik.android.components.glass.glassAreaContour
import app.n_zik.android.components.glass.glassMaterial
import app.n_zik.android.components.glass.inScope
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.uiRoundnessShape

/** Keeps the landscape toolbar at its default baseline as upcoming songs expand above it. */
@Composable
fun PlayerActionPanel(
    layout: PlayerActionToolbarLayout,
    landscape: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val breathingRoom = if (landscape)
        ((layout.hostHeight(50.dp) - layout.toolbarHeight()) / 2).coerceAtLeast(0.dp)
    else 0.dp
    Column(
        modifier = Modifier.fillMaxSize().padding(bottom = breathingRoom),
        verticalArrangement = if (landscape) Arrangement.spacedBy(breathingRoom, Alignment.Bottom)
            else Arrangement.SpaceAround,
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Positions both existing rows first and sizes one passive plate to their combined bounds. */
@Composable
internal fun JoinedPlayerActionPanel(
    layout: PlayerActionToolbarLayout,
    landscape: Boolean,
    settings: GlassSettings,
    background: Color,
    preview: @Composable () -> Unit,
    toolbar: @Composable () -> Unit,
) {
    val scoped = settings.inScope(GlassScope.PlayerActions)
    val material = scoped.usesGlassMaterial(GlassArea.ActionButtons)
    val backdrop = if (material) rememberLayerBackdrop() else null
    val source = playerInformationControlBackdrop()
    val shape = uiRoundnessShape()
    val breathingRoom = if (landscape)
        ((layout.hostHeight(50.dp) - layout.toolbarHeight()) / 2).coerceAtLeast(0.dp)
    else 0.dp
    val arrangement = if (landscape) Arrangement.spacedBy(breathingRoom, Alignment.Bottom)
    else Arrangement.SpaceAround
    val horizontalInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

    CompositionLocalProvider(LocalPlayerActionToolbarBackdrop provides backdrop) {
        Layout(
            modifier = Modifier.fillMaxSize().padding(bottom = breathingRoom),
            content = {
                Box(Modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets), contentAlignment = Alignment.Center) {
                    val surface = if (material) Modifier.glassMaterial(
                        scoped.forArea(GlassArea.ActionButtons), shape, ownBackdrop = source,
                        filmColor = background, exportedBackdrop = backdrop,
                    ) else Modifier.background(background, shape).glassAreaContour(scoped, GlassArea.ActionButtons, shape)
                    Box(Modifier.playerActionToolbarWidth(landscape).fillMaxHeight()
                        .testTag("player.actionPanel.joined").then(surface))
                }
                Box(Modifier.fillMaxWidth()) { preview() }
                Box(Modifier.fillMaxWidth()) { toolbar() }
            },
        ) { (plate, previewRow, toolbarRow), constraints ->
            val rowConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val upper = previewRow.measure(rowConstraints)
            val lower = toolbarRow.measure(rowConstraints.copy(
                maxHeight = (constraints.maxHeight - upper.height - arrangement.spacing.roundToPx()).coerceAtLeast(0),
            ))
            val positions = IntArray(2)
            with(arrangement) { arrange(constraints.maxHeight, intArrayOf(upper.height, lower.height), positions) }
            val height = (positions[1] + lower.height - positions[0]).coerceAtLeast(0)
            val joined = plate.measure(Constraints.fixed(constraints.maxWidth, height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                joined.placeRelative(0, positions[0])
                upper.placeRelative(0, positions[0])
                lower.placeRelative(0, positions[1])
            }
        }
    }
}
