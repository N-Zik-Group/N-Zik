package app.n_zik.android.design.dialog.common.selection

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.feedback.clipPressDrawing
import app.n_zik.android.design.glass.controls.PageButtonFeedback
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

/** Keeps the native tab selection and label layout with one press indication. */
@Composable
internal fun DialogTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelPadding: Dp? = null,
    text: @Composable () -> Unit,
) {
    val palette = colorPalette()
    val shape = uiRoundnessShape()
    PageButtonFeedback(false, true, shape, null) { feedback, source ->
        val target = if (source == null) modifier.clipPressDrawing(shape) else modifier.then(feedback)
        if (labelPadding == null) {
            Tab(
                selected = selected,
                onClick = onClick,
                modifier = target,
                interactionSource = source,
                selectedContentColor = palette.accent,
                unselectedContentColor = palette.textSecondary,
                text = text,
            )
        } else {
            Tab(
                selected = selected,
                onClick = onClick,
                modifier = target,
                interactionSource = source,
                selectedContentColor = palette.accent,
                unselectedContentColor = palette.textSecondary,
            ) {
                Box(
                    Modifier.heightIn(min = 48.dp).padding(horizontal = labelPadding),
                    contentAlignment = Alignment.Center,
                ) { text() }
            }
        }
    }
}
