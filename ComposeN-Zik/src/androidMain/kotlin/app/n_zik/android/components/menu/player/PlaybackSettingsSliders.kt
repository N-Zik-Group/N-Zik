package app.n_zik.android.components.menu.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.ui.LeadingIconBadge
import app.n_zik.android.components.ui.sliders.SliderControl
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.getDeviceVolume
import app.n_zik.android.utils.semiBold

@Composable
internal fun rememberDeviceVolume(context: Context): MutableFloatState {
    val volume = remember(context) { mutableFloatStateOf(getDeviceVolume(context)) }
    DisposableEffect(context) {
        val action = "android.media.VOLUME_CHANGED_ACTION"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent?.action == action) volume.floatValue = getDeviceVolume(receiverContext ?: context)
            }
        }
        context.registerReceiver(receiver, IntentFilter(action))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return volume
}

@Composable
private fun SettingIcon(icon: Int) = LeadingIconBadge(icon, contentDescription = null)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ListSliderMenuItem(
    icon: Int,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onSlideComplete: () -> Unit = {},
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: @Composable (Float) -> String,
    onReset: (() -> Unit)? = null,
    isEnabled: Boolean = true,
    stepSize: Float = 0.1f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = false
) {
    val reset = onReset?.let { apply -> {
        apply()
        Toaster.done()
    } }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .let { if (!isEnabled) it.then(Modifier.alpha(0.5f)) else it }
    ) {
        LeadingIconBadge(
            iconRes = icon,
            contentDescription = title.takeIf { onReset != null },
            modifier = Modifier
                .clip(uiRoundnessShape())
                .then(
                    if (reset == null) Modifier else Modifier.combinedClickable(
                        enabled = isEnabled,
                        onClickLabel = stringResource(R.string.common_action_reset),
                        onLongClickLabel = stringResource(R.string.common_action_reset),
                        onClick = reset,
                        onLongClick = reset,
                    )
                ),
        )

        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BasicText(
                    text = title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = typography().s.semiBold.copy(color = colorPalette().text),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = displayValue(value),
                    maxLines = 1,
                    style = typography().xxs.semiBold.copy(color = colorPalette().accent),
                )
            }

            SliderControl(
                state = value,
                onSlide = onValueChange,
                onSlideComplete = {
                    if (isEnabled) {
                        onSlideComplete()
                        Toaster.done()
                    }
                },
                isEnabled = isEnabled,
                toDisplay = displayValue,
                range = valueRange,
                stepSize = stepSize,
                defaultValue = defaultValue,
                drawValuePoints = drawValuePoints,
                showValue = false,
                usePadding = false,
                modifier = Modifier.fillMaxWidth(),
                label = title,
            )
        }
    }
}

@Composable
internal fun SliderGridEntry(
    title: String,
    icon: Int,
    value: Float,
    toDisplay: @Composable (Float) -> String,
    onValueChange: (Float) -> Unit,
    onSlideComplete: () -> Unit = {},
    valueRange: ClosedFloatingPointRange<Float>,
    onReset: (() -> Unit)? = null,
    isEnabled: Boolean = true,
    stepSize: Float = 0.1f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = false,
    syncExternalValue: Boolean = false,
    applyWhileDragging: Boolean = false,
    onPreviewValue: ((Float) -> Unit)? = null,
) {
    var isShowingDialog by remember(isEnabled) { mutableStateOf(false) }

    DialogPresence(visible = isShowingDialog && isEnabled) {
        SliderDialog(
            title = title,
            icon = icon,
            value = value,
            valueRange = valueRange,
            stepSize = stepSize,
            defaultValue = defaultValue,
            drawValuePoints = drawValuePoints,
            syncExternalValue = syncExternalValue,
            applyWhileDragging = applyWhileDragging,
            onValueChange = { if (isEnabled) onValueChange(it) },
            onPreviewValue = onPreviewValue?.let { preview -> { if (isEnabled) preview(it) } },
            onSlideComplete = {
                if (isEnabled) {
                    onSlideComplete()
                    Toaster.done()
                }
            },
            onReset = onReset?.let { reset -> {
                if (isEnabled) {
                    reset()
                    Toaster.done()
                }
            } },
            toDisplay = toDisplay,
            onDismiss = { isShowingDialog = false }
        )
    }

    GridMenu.Entry(
        text = title,
        icon = { SettingIcon(icon) },
        iconHasOwnBackground = true,
        subtitle = toDisplay(value),
        enabled = isEnabled,
        titleMaxLines = 2,
        onClick = { isShowingDialog = true },
        trailingContent = {
            Icon(
                painter = painterResource(R.drawable.chevron_forward),
                tint = colorPalette().textSecondary,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        }
    )
}

@Composable
private fun SliderDialog(
    title: String,
    icon: Int,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float = 0.1f,
    defaultValue: Float? = null,
    drawValuePoints: Boolean = false,
    syncExternalValue: Boolean,
    applyWhileDragging: Boolean,
    onValueChange: (Float) -> Unit,
    onPreviewValue: ((Float) -> Unit)?,
    onSlideComplete: () -> Unit = {},
    onReset: (() -> Unit)? = null,
    toDisplay: @Composable (Float) -> String = { it.toInt().toString() },
    onDismiss: () -> Unit
) {
    var currentValue by remember(if (syncExternalValue) value else null) { mutableFloatStateOf(value) }

    DialogFrame(
        onDismiss = onDismiss,
        title = title,
        horizontalAlignment = Alignment.Start,
        footer = {
            ButtonRow(
                buttons = listOfNotNull(
                    onReset?.let { reset ->
                        DialogButton(
                            text = stringResource(R.string.common_action_reset),
                            icon = R.drawable.refresh,
                            textColor = colorPalette().textSecondary,
                            onClick = {
                                reset()
                                onDismiss()
                            }
                        )
                    },
                    DialogButton(
                        text = stringResource(R.string.common_action_close),
                        icon = R.drawable.checkmark,
                        onClick = onDismiss, danger = true
                    )
                )
            )
        }
    ) {
        SettingIcon(icon)

            BasicText(
            text = toDisplay(currentValue),
            style = typography().l.semiBold.copy(
                color = colorPalette().accent
            ),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(modifier = Modifier.height(16.dp))

            SliderControl(
            state = currentValue,
            label = title,
            onSlide = {
                currentValue = it
                if (applyWhileDragging) onValueChange(it) else onPreviewValue?.invoke(it)
            },
            onSlideComplete = {
                if (!applyWhileDragging) onValueChange(currentValue)
                onSlideComplete()
            },
            toDisplay = toDisplay,
            range = valueRange,
            stepSize = stepSize,
            defaultValue = defaultValue,
            drawValuePoints = drawValuePoints,
            showValue = false
        )
    }
}
