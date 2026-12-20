package app.n_zik.android.components.search

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.glass.actions.GlassSectionAction
import app.n_zik.android.components.glass.actions.GlassSectionActions
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.navigation.header.HeaderActionCanvasSize
import app.n_zik.android.components.ui.icons.nativeControlIndication
import app.n_zik.android.components.ui.icons.reservedIconActionCanvas
import app.n_zik.android.ui.styling.uiRoundnessShape

/** A query suggestion keeps its native pencil or presents one independent Glass bubble. */
@Composable
fun SearchSuggestionEditAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    nativeContent: @Composable () -> Unit,
) {
    val settings = rememberGlassSettings()
    if (settings.usesGlassMaterial(GlassArea.ActionButtons)) {
        GlassSectionActions(
            actions = listOf(GlassSectionAction(
                icon = R.drawable.pencil,
                contentDescription = stringResource(R.string.search_title),
                enabled = enabled,
                onClick = onClick,
            )),
            settings = settings,
        )
    } else {
        val shape = uiRoundnessShape()
        Box(Modifier.size(HeaderActionCanvasSize)
            .glassAreaContour(settings, GlassArea.ActionButtons, shape)
            .reservedIconActionCanvas(shape, remember { MutableInteractionSource() },
                glassGlobalIndication(nativeControlIndication()), enabled, onClick),
            contentAlignment = Alignment.Center,
        ) { nativeContent() }
    }
}
