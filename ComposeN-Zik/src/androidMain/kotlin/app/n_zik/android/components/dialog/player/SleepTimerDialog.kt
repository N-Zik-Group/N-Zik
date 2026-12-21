package app.n_zik.android.components.dialog.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.components.ui.sliders.CircularSlider
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.formatting.formatAsDuration
import app.n_zik.android.utils.ui.semiBold

private const val MINUTES_TO_MILLIS = 60 * 1000L
private const val STEP_MINUTES = 5
private const val DEFAULT_AMOUNT = 1
private const val MAX_SLIDER_VALUE = 120f

/** Offers to stop a running timer before showing the duration picker. */
@OptIn(ExperimentalTextApi::class)
@Composable
fun SleepTimerDialog(
    sleepTimerMillisLeft: Long?,
    timeRemaining: Long,
    onDismiss: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onStartSleepTimer: (Long) -> Unit,
    onStartAtTrackEnd: () -> Unit,
) {
    val timerRunning = sleepTimerMillisLeft != null
    var displayedTimerRunning by remember { mutableStateOf(timerRunning) }
    if (dialogInputEnabled) displayedTimerRunning = timerRunning

    if (displayedTimerRunning) {
        ConfirmationDialog(
            title = stringResource(R.string.player_sleep_timer_title),
            text = stringResource(R.string.player_sleep_timer_stop_confirmation),
            cancelText = stringResource(R.string.common_answer_no),
            confirmText = stringResource(R.string.common_action_stop),
            onDismiss = onDismiss,
            onConfirm = onCancelSleepTimer,
        )
    } else {
        val palette = colorPalette()
        var showCircularSlider by remember { mutableStateOf(false) }
        var amount by remember { mutableStateOf(DEFAULT_AMOUNT) }
        DialogFrame(
            onDismiss = onDismiss,
            title = stringResource(R.string.player_sleep_timer_action_set),
            bodyPadding = PaddingValues(0.dp),
        footer = {
                ButtonRow(
                    buttons = listOf(
                        DialogButton(
                            text = stringResource(R.string.common_action_cancel),
                            onClick = onDismiss,
                            danger = true
                        ),
                        DialogButton(
                            text = stringResource(R.string.player_sleep_timer_action_set),
                            enabled = amount > 0,
                            onClick = {
                                onStartSleepTimer(amount * STEP_MINUTES * MINUTES_TO_MILLIS)
                                onDismiss()
                            },
                            primary = true
                        )
                    )
                )
            }
        ) {
            // Scroll the controls independently so footer actions stay reachable on short screens.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        space = 16.dp,
                        alignment = Alignment.CenterHorizontally
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val sleepTimeMillis = amount * STEP_MINUTES * MINUTES_TO_MILLIS

                    if (!showCircularSlider) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .alpha(if (amount <= 1) 0.5f else 1f)
                                .clip(uiRoundnessShape())
                                .clickable(enabled = amount > 1) { amount-- }
                                .size(48.dp)
                                .background(palette.background0)
                        ) {
                            BasicText(
                                text = "-",
                                style = typography().xs.semiBold.copy(color = palette.text)
                            )
                        }

                        Box(contentAlignment = Alignment.Center) {
                            BasicText(
                                text = stringResource(
                                    R.string.player_sleep_timer_remaining,
                                    formatAsDuration(sleepTimeMillis)
                                ),
                                style = typography().s.semiBold.copy(color = palette.text),
                                modifier = Modifier.clip(uiRoundnessShape()).clickable {
                                    showCircularSlider = !showCircularSlider
                                }
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .alpha(if (amount >= MAX_SLIDER_VALUE.toInt()) 0.5f else 1f)
                                .clip(uiRoundnessShape())
                                .clickable(enabled = amount < MAX_SLIDER_VALUE.toInt()) { amount++ }
                                .size(48.dp)
                                .background(palette.background0)
                        ) {
                            BasicText(
                                text = "+",
                                style = typography().xs.semiBold.copy(color = palette.text)
                            )
                        }

                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            CircularSlider(
                                stroke = 40f,
                                thumbColor = palette.accent,
                                initialProgress = amount / MAX_SLIDER_VALUE,
                                defaultProgress = DEFAULT_AMOUNT / MAX_SLIDER_VALUE,
                                modifier = Modifier
                                    .testTag("sleepTimerSlider")
                                    .fillMaxWidth()
                                    .sizeIn(maxWidth = 300.dp, maxHeight = 300.dp)
                                    .aspectRatio(1f),
                                onChange = { percentage ->
                                    amount = (percentage * MAX_SLIDER_VALUE).toInt()
                                }
                            )
                            BasicText(
                                text = formatAsDuration(sleepTimeMillis),
                                style = typography().s.semiBold.copy(color = palette.text),
                                modifier = Modifier.clip(uiRoundnessShape())
                                    .clickable(onClickLabel = stringResource(R.string.player_sleep_timer_use_buttons)) {
                                        showCircularSlider = false
                                    }
                                    .padding(12.dp)
                            )
                        }
                    }
                }

                if (timeRemaining > 0) {
                    Spacer(modifier = Modifier.height(16.dp))
                    ButtonRow(
                        buttons = listOf(
                            DialogButton(
                                text = stringResource(R.string.player_sleep_timer_set_to) + " "
                                        + formatAsDuration(timeRemaining)
                                        + " " + stringResource(R.string.player_sleep_timer_end_of_song),
                                onClick = {
                                    onStartAtTrackEnd()
                                    onDismiss()
                                }
                            )
                        )
                    )
                }
            }
        }
    }
}
