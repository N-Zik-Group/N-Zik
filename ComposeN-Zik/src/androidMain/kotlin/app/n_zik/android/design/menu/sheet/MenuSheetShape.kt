package app.n_zik.android.design.menu.sheet

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import app.n_zik.android.design.styling.uiRoundnessShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.Shape

/** Keeps the configured upper corners while making the menu meet its bottom edge. */
internal fun straightBottomMenuShape(shape: Shape): Shape =
    if (shape is CornerBasedShape) shape.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))
    else shape

/** These sheets retain the full outline of non-rounded shapes. */
@Composable
internal fun roundedMenuSheetShape(): Shape {
    val shape = uiRoundnessShape()
    return if (shape is RoundedCornerShape) straightBottomMenuShape(shape) else shape
}
