package app.n_zik.android.components.glass.menu

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import app.n_zik.android.components.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.ui.styling.topUiRoundnessShape

/**
 * Shared-window host for menus and short forms whose List/Grid content owns its material.
 * [maxHeightFraction] caps the measured surface, including when dragged to its expanded stop.
 * [partiallyExpanded] must match whether [sheetState] allows a partially expanded stop.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SampledMenuSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    partiallyExpanded: Boolean = false,
    maxHeightFraction: Float? = null,
    shape: Shape = topUiRoundnessShape(),
    containerColor: Color = Color.Transparent,
    dragHandle: @Composable (() -> Unit)? = null,
    contentWindowInsets: @Composable () -> WindowInsets = { WindowInsets.ime },
    content: @Composable ColumnScope.() -> Unit,
) {
    val settings = rememberGlassSettings()
    val host = LocalGlassMenuHost.current
    val sameWindow = host?.dialogs?.windowRoot === LocalView.current.rootView
    if (containerColor == Color.Transparent && canHostGlassMenuSheet(
            settings, glassRenderer(settings), sameWindow && host?.backdrop != null,
        )) {
        SharedGlassMenuSheet(
            showSheet = showSheet,
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            partiallyExpanded = partiallyExpanded,
            maxHeightFraction = maxHeightFraction,
            modifier = modifier,
            shape = shape,
            dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets,
            useContentHandleActions = dragHandle == null,
            content = content,
        )
    } else {
        CustomModalBottomSheet(
            showSheet = showSheet,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            shape = shape,
            containerColor = containerColor,
            dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets,
            maxHeightFraction = maxHeightFraction,
            content = content,
        )
    }
}
