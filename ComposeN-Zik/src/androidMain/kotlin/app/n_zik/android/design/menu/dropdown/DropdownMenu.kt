package app.n_zik.android.design.menu.dropdown

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.feedback.clipPressDrawing
import app.n_zik.android.design.glass.controls.PageButtonFeedback
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.LocalGlassMenuTrigger
import app.n_zik.android.design.icons.LeadingIconBadge
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toolbar.toolbarInformation

class DropdownMenu(
    val expanded: Boolean,
    val containerColor: Color = Color.Transparent,
    val modifier: Modifier = Modifier,
    val trigger: GlassMenuTriggerState? = null,
    val onDismissRequest: () -> Unit
) {

    private val components = mutableListOf<@Composable () -> Unit>()

    @Composable
    fun add( item: Item) = components.add { item.Draw() }

    @Composable
    fun add( component: @Composable () -> Unit) = components.add( component )

    @Composable
    fun Draw() {
        val shape = uiRoundnessShape()
        val items = components.toList()
        GlassDropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            containerColor = containerColor,
            modifier = modifier,
            shape = shape,
            trigger = trigger ?: LocalGlassMenuTrigger.current,
            content = { items.forEach { it() } }
        )
    }

    class Item(
        val iconId: Int,
        val textId: Int = 0,
        val size: Dp = 24.dp,
        val padding: Dp = Dp.Hairline,
        val colors: MenuItemColors? = null,
        val modifier: Modifier = Modifier,
        val customText: String? = null,
        val enabled: Boolean = true,
        val onClick: () -> Unit
    ) {

        companion object {

            @Composable
            fun colors(): MenuItemColors {
                return MenuItemColors(
                    leadingIconColor =  colorPalette().favoritesIcon,
                    trailingIconColor =  colorPalette().favoritesIcon,
                    textColor = colorPalette().textSecondary,
                    disabledTextColor = colorPalette().text,
                    disabledLeadingIconColor = colorPalette().text,
                    disabledTrailingIconColor = colorPalette().text,
                )
            }
        }

        @Composable
        fun Draw() {
            val label = customText ?: if (textId != 0) stringResource(textId) else ""
            val explain = toolbarInformation(label)
            val icon: @Composable () -> Unit = {
                LeadingIconBadge(
                    iconRes = iconId,
                    contentDescription = null,
                    modifier = modifier.size(24.dp),
                    enabled = enabled,
                )
            }

            DropdownMenuItemFeedback(enabled) { feedback, source ->
                DropdownMenuItem(
                    enabled = enabled,
                    colors = colors ?: colors(),
                    text = { Text(label) },
                    leadingIcon = icon,
                    onClick = onClick,
                    modifier = if (!enabled || explain == null) feedback else feedback
                        .semantics { onLongClick(label) { explain(); true } }
                        .pointerInput(label) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                explain()
                                // Material owns short clicks. Consume the end of a recognized hold before it gets there.
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    interactionSource = source,
                )
            }
        }
    }
}

/** Keep Material's native ripple when the shared Glass effect is off. */
@Composable
internal fun DropdownMenuItemFeedback(
    enabled: Boolean = true,
    content: @Composable (Modifier, MutableInteractionSource?) -> Unit,
) {
    val shape = uiRoundnessShape()
    PageButtonFeedback(false, enabled, shape, null) { feedback, source ->
        content(if (source == null) Modifier.clipPressDrawing(shape) else feedback, source)
    }
}

/** Keeps the header menu's native click and long-click on the row that owns the halo. */
@Composable
internal fun DropdownMenuRowFeedback(
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClickLabel: String,
    onLongClick: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    DropdownMenuItemFeedback { feedback, source ->
        content(
            modifier.then(feedback).combinedClickable(
                interactionSource = source,
                indication = if (source == null) LocalIndication.current else null,
                onClick = onClick,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
            )
        )
    }
}
