package app.n_zik.android.components.menu.entries

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.dialog.blockGlassCoveredInput
import app.n_zik.android.components.glass.policy.isGlassMotionAllowed
import app.n_zik.android.components.ui.feedback.PressFeedbackHorizontalInset
import app.n_zik.android.components.ui.feedback.insetPressIndication
import app.n_zik.android.components.ui.toolbar.toolbarInformation
import app.n_zik.android.utils.toast.Toaster

internal val LocalListMenuRowOutset = staticCompositionLocalOf { 0.dp }

/** Confirms an immediately applied menu preference with its new value. */
@Composable
internal fun menuToggleClick(title: String, checked: Boolean, update: (Boolean) -> Unit): () -> Unit {
    val next = !checked
    val value = stringResource(if (next) R.string.common_state_on else R.string.common_state_off)
    val message = stringResource(R.string.common_setting_value_applied, title, value)
    return {
        update(next)
        Toaster.s(message)
    }
}

/** Keeps outgoing pages visible during animation without exposing their actions. */
internal fun Modifier.menuPageInteraction(active: Boolean): Modifier =
    blockGlassCoveredInput(!active)
        .onPreviewKeyEvent { !active }
        .then(if (active) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() })
        .focusProperties { onEnter = { if (!active) cancelFocusChange() } }
        .focusGroup()

@Composable
internal fun AnimatedMenuContent(visible: Boolean, content: @Composable () -> Unit) {
    if (!isGlassMotionAllowed()) {
        if (visible) Column { content() }
        return
    }
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column(Modifier.menuPageInteraction(visible)) { content() }
    }
}

internal fun LazyGridScope.animatedMenuItem(
    key: Int,
    fullWidth: Boolean = false,
    content: @Composable () -> Unit,
) {
    item(key = key, span = if (fullWidth) ({ GridItemSpan(maxLineSpan) }) else null) {
        AnimatedMenuGridContent(content)
    }
}

@Composable
internal fun LazyGridItemScope.AnimatedMenuGridContent(content: @Composable () -> Unit) {
    val modifier = if (isGlassMotionAllowed()) Modifier.animateItem() else Modifier
    Box(modifier, propagateMinConstraints = true) { content() }
}

@Composable
internal fun Modifier.menuSectionHeading(): Modifier {
    val outset = LocalListMenuRowOutset.current
    val headingModifier = semantics { heading() }
    return if (outset > 0.dp) headingModifier else headingModifier.padding(horizontal = PressFeedbackHorizontalInset)
}

@Composable
internal fun Modifier.menuEntryClick(
    shape: Shape,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    information: String,
    insetFeedback: Boolean = true,
    onLongClickLabel: String? = null,
): Modifier {
    if (onClick == null && onLongClick == null) return this
    return combinedClickable(
        interactionSource = null,
        indication = if (insetFeedback) insetPressIndication(shape) else LocalIndication.current,
        enabled = enabled,
        onClick = onClick ?: {},
        onLongClick = onLongClick ?: toolbarInformation(information),
        onLongClickLabel = onLongClickLabel ?: information,
    )
}

internal fun Modifier.menuToggleSemantics(checked: Boolean?): Modifier {
    if (checked == null) return this
    return semantics {
        role = Role.Switch
        toggleableState = ToggleableState(checked)
    }
}
