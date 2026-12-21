@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.components.menu.player

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.progressSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.entries.MenuSectionTitle
import app.n_zik.android.components.theme.paletteDarkness
import app.n_zik.android.components.ui.buttons.UiRetryButton
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.loading.LazyShimmer
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.components.ui.loading.rememberShimmerRows
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.media.AudioQualityFormat
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.components.ui.loading.ItemTextPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.audioQualityFormatKey
import app.n_zik.android.playback.utils.getBottomSheetDeviceIcon
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.utils.ui.semiBold
import app.n_zik.android.utils.ui.shimmerEffect

internal fun formatAudioDeviceBattery(context: Context, level: Int): String {
    val pattern = context.getString(R.string.audio_device_battery_format)
    val format = if (pattern.endsWith('%') && !pattern.endsWith("%%")) "$pattern%" else pattern
    return String.format(context.resources.configuration.locales[0], format, level)
}

internal fun Modifier.audioOptionSelection(isSelected: Boolean): Modifier = semantics {
    selected = isSelected
    role = Role.RadioButton
}

@Composable
internal fun AudioDeviceMenuOptions(
    menuStyle: MenuStyle,
    isLoading: Boolean,
    error: String?,
    shownDevices: List<AudioDevice>,
    isCarProjectionActive: Boolean,
    currentVolume: Float,
    maxVolume: Float,
    selectDevice: (AudioDevice) -> Unit,
    onRetry: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeComplete: () -> Unit,
) {
    val context = LocalContext.current
    val volumeEnabled = !isLoading && !isCarProjectionActive
    val bridgePcSubtitle = stringResource(R.string.bridge_audio_output_pc_subtitle)
    var audioQualityFormat by rememberPreference(audioQualityFormatKey, AudioQualityFormat.Auto)
    val selectedRowBackground = Modifier.background(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape())
    val qualityOptions = listOf(
        AudioQualityFormat.Auto to stringResource(R.string.audio_quality_automatic),
        AudioQualityFormat.High to stringResource(R.string.audio_quality_format_high),
        AudioQualityFormat.Low to stringResource(R.string.audio_quality_format_low)
    )
    val qualityTitle = stringResource(R.string.audio_quality_format)
    fun selectQuality(format: AudioQualityFormat, label: String) {
        if (audioQualityFormat == format) return
        audioQualityFormat = format
        Toaster.s(context.getString(R.string.common_setting_value_applied, qualityTitle, label))
    }
    if (menuStyle == MenuStyle.List) {
        ListMenu.Menu(title = stringResource(R.string.audio_devices), showDragHandle = true) {
            AudioOutputTitle(isLoading)
            ShimmerSlot(isLoading, placeholder = {
                Column { AudioDeviceListLoadingRows() }
            }) {
                Column {
                    if (error != null) {
                        AudioDeviceRetry(error, onRetry)
                    } else {
                        shownDevices.forEach { dev ->
                            ListMenu.Entry(
                                text = dev.name,
                                enabled = !isCarProjectionActive || dev.isActive || dev.isCar,
                                icon = {
                                    val iconColor = if (dev.isActive) colorPalette().accent else colorPalette().text
                                    val isActuallyCar = dev.isCar || (dev.type != AudioDeviceType.PC && dev.isActive && isCarProjectionActive)
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .iconBadgeBackground(
                                                color = if (dev.isActive) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                                shape = uiRoundnessShape()
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val iconRes = getBottomSheetDeviceIcon(dev.type, dev.name, isActuallyCar)
                                        if (iconRes is ImageVector) {
                                            Icon(
                                                imageVector = iconRes,
                                                contentDescription = null,
                                                tint = iconColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else if (iconRes is Int) {
                                            Icon(
                                                painter = painterResource(id = iconRes),
                                                contentDescription = null,
                                                tint = iconColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.audioOptionSelection(dev.isActive)
                                    .then(if (dev.isActive) selectedRowBackground else Modifier),
                                subtitle = if (dev.type == AudioDeviceType.PC) bridgePcSubtitle else dev.batteryLevel?.let { formatAudioDeviceBattery(context, it) },
                                trailingContent = {
                                    AnimatedVisibility(
                                        visible = dev.isActive,
                                        enter = fadeIn() + scaleIn(),
                                        exit = fadeOut() + scaleOut()
                                    ) {
                                        RadioButton(
                                            selected = true,
                                            onClick = null,
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = colorPalette().accent,
                                                unselectedColor = colorPalette().textSecondary
                                            )
                                        )
                                    }
                                },
                                onClick = { selectDevice(dev) }
                            )
                        }
                    }
                }
            }
            MenuSectionTitle(stringResource(R.string.player_statistics_volume_label))
            VolumeRow(
                currentVolume = currentVolume,
                maxVolume = maxVolume,
                enabled = volumeEnabled,
                onVolumeChange = onVolumeChange,
                onVolumeChangeComplete = onVolumeChangeComplete,
            )
            MenuSectionTitle(stringResource(R.string.audio_quality_format))
            qualityOptions.forEach { (format, label) ->
                val isSelected = audioQualityFormat == format
                ListMenu.Entry(
                    text = label,
                    icon = {
                        val iconColor = if (isSelected) colorPalette().accent else colorPalette().text
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .iconBadgeBackground(
                                    color = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                    shape = uiRoundnessShape()
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.audio_quality),
                                contentDescription = null,
                                tint = iconColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = Modifier.audioOptionSelection(isSelected)
                        .then(if (isSelected) selectedRowBackground else Modifier),
                    trailingContent = {
                        if (isSelected) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().accent,
                                    unselectedColor = colorPalette().textSecondary
                                )
                            )
                        }
                    },
                    onClick = { selectQuality(format, label) }
                )
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
    } else {
        val rowFade = rememberShimmerRows(isLoading, 0)
        GridMenu.Menu(title = stringResource(R.string.audio_devices), showDragHandle = true) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                AudioOutputTitle(isLoading)
            }
            if (isLoading) {
                items(
                    count = AudioDeviceLoadingCount,
                    key = { "audio-device-loading-$it" },
                    contentType = { "audio-device-loading" },
                ) {
                    LazyShimmer(rowFade) { AudioDeviceGridLoadingTile() }
                }
            } else if (error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(rowFade.modifier(0)) { AudioDeviceRetry(error, onRetry) }
                }
            } else items(
                count = shownDevices.size,
                key = { index -> "${shownDevices[index].deviceId}_${shownDevices[index].isCar}_${index}" }
            ) { index ->
                val dev = shownDevices[index]
                val isActuallyCar = dev.isCar || (dev.type != AudioDeviceType.PC && dev.isActive && isCarProjectionActive)
                GridMenu.Entry(
                    text = dev.name,
                    enabled = !isCarProjectionActive || dev.isActive || dev.isCar,
                    modifier = rowFade.modifier(index).audioOptionSelection(dev.isActive),
                    iconHasOwnBackground = true,
                    selected = dev.isActive,
                    icon = {
                        val iconColor = if (dev.isActive) colorPalette().accent else colorPalette().text
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .iconBadgeBackground(
                                    color = if (dev.isActive) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                    shape = uiRoundnessShape()
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val iconRes = getBottomSheetDeviceIcon(dev.type, dev.name, isActuallyCar)
                            if (iconRes is ImageVector) {
                                Icon(
                                    imageVector = iconRes,
                                    contentDescription = null,
                                    tint = iconColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else if (iconRes is Int) {
                                Icon(
                                    painter = painterResource(id = iconRes),
                                    contentDescription = null,
                                    tint = iconColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    subtitle = if (dev.type == AudioDeviceType.PC) bridgePcSubtitle else dev.batteryLevel?.let { formatAudioDeviceBattery(context, it) },
                    trailingContent = {
                        AnimatedVisibility(
                            visible = dev.isActive,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            RadioButton(
                                selected = true,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().accent,
                                    unselectedColor = colorPalette().textSecondary
                                )
                            )
                        }
                    },
                    onClick = { selectDevice(dev) }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.player_statistics_volume_label))
            }
            item {
                VolumeGridEntry(
                    currentVolume = currentVolume,
                    maxVolume = maxVolume,
                    enabled = volumeEnabled,
                    onVolumeChange = onVolumeChange,
                    onVolumeChangeComplete = onVolumeChangeComplete,
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.audio_quality_format))
            }
            items(
                count = qualityOptions.size,
                key = { index -> qualityOptions[index].first.name }
            ) { index ->
                val (format, label) = qualityOptions[index]
                val isSelected = audioQualityFormat == format
                GridMenu.Entry(
                    text = label,
                    modifier = Modifier.audioOptionSelection(isSelected),
                    iconHasOwnBackground = true,
                    selected = isSelected,
                    icon = {
                        val iconColor = if (isSelected) colorPalette().accent else colorPalette().text
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .iconBadgeBackground(
                                    color = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                    shape = uiRoundnessShape()
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.audio_quality),
                                contentDescription = null,
                                tint = iconColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    trailingContent = {
                        AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            RadioButton(
                                selected = true,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().accent,
                                    unselectedColor = colorPalette().textSecondary
                                )
                            )
                        }
                    },
                    onClick = { selectQuality(format, label) }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun AudioDeviceRetry(error: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Error,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = Color.hsl(0f, .8f, .35f + .30f * paletteDarkness()),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = colorPalette().text,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        UiRetryButton(onClick = onRetry)
    }
}

private const val AudioDeviceLoadingCount = 3

@Composable
private fun AudioOutputTitle(isLoading: Boolean) {
    Box(if (isLoading) Modifier.progressSemantics() else Modifier) {
        MenuSectionTitle(stringResource(R.string.audio_output_title))
    }
}

@Composable
private fun AudioDeviceListLoadingRows() {
    repeat(AudioDeviceLoadingCount) {
        ListMenu.Entry(
            text = "",
            icon = { AudioDeviceIconPlaceholder() },
            loading = true,
        )
    }
}

@Composable
private fun AudioDeviceGridLoadingTile() {
    Box(contentAlignment = Alignment.BottomCenter) {
        GridMenu.Entry(
            text = "",
            icon = { AudioDeviceIconPlaceholder() },
            enabled = false,
        )
        ItemTextPlaceholder(
            text = null,
            style = typography().xs.semiBold,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun AudioDeviceIconPlaceholder() {
    Spacer(Modifier.size(32.dp).clip(uiRoundnessShape()).shimmerEffect())
}
