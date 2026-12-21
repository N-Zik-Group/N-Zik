package app.n_zik.android.feature.lyrics.menu

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.glass.actions.NativeIconActionSize
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.ActionSettingEntry
import app.n_zik.android.design.menu.entries.SettingIcon
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.icons.iconBadgeGlyphColor
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.lyrics.options.LyricsBackground
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun <T : Enum<T>> LyricsSettingsMenu.EnumSettingEntry(
    title: String,
    icon: Int,
    selectedValue: T,
    values: List<T>,
    valueText: @Composable (T) -> String,
    onValueSelected: (T) -> Unit,
    trailingContent: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.chevron_forward),
            tint = colorPalette().textSecondary,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
    }
) {
    var isShowingDialog by remember { mutableStateOf(false) }

    DialogPresence(visible = isShowingDialog) {
        ValueSelectorDialog(
            onDismiss = { isShowingDialog = false },
            title = title,
            selectedValue = selectedValue,
            values = values,
            onValueSelected = {
                onValueSelected(it)
                if (it != selectedValue) Toaster.done()
                isShowingDialog = false
            },
            valueText = valueText
        )
    }

    if (menuStyle == MenuStyle.List) {
        ListMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            subtitle = valueText(selectedValue),
            onClick = { isShowingDialog = true },
            trailingContent = trailingContent
        )
    } else {
        GridMenu.Entry(
            text = title,
            icon = { SettingIcon(icon) },
            iconHasOwnBackground = true,
            subtitle = valueText(selectedValue),
            onClick = { isShowingDialog = true },
            trailingContent = trailingContent
        )
    }
}

@Composable
private fun LyricsType.label(): String = when (this) {
    LyricsType.Karaoke -> stringResource(R.string.lyrics_mode_karaoke_label)
    LyricsType.Synced -> stringResource(R.string.lyrics_mode_synchronized_label)
    LyricsType.Unsynced -> stringResource(R.string.lyrics_mode_unsynchronized_label)
    LyricsType.Auto -> stringResource(R.string.lyrics_mode_automatic_label)
}

@Composable
internal fun LyricsSettingsMenu.LyricsTypeEntry(
    selected: LyricsType,
    onValueSelected: (LyricsType) -> Unit,
) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_mode_label),
        icon = R.drawable.time,
        selectedValue = selected,
        values = LyricsType.entries.toList(),
        valueText = { it.label() },
        onValueSelected = onValueSelected
    )
}

@Composable
internal fun LyricsSettingsMenu.LyricsCurrentTypeEntry(actualType: LyricsType?, label: String) {
    val actualStateString = actualType?.label()
    val entry: @Composable (String?) -> Unit = { stateString ->
        if (stateString != null) {
            ActionSettingEntry(
                title = stringResource(R.string.lyrics_current_state_format, stateString),
                icon = R.drawable.information,
                onClick = null,
            )
        }
    }
    if (isGlassMotionAllowed()) {
        AnimatedContent(targetState = actualStateString, label = label) { entry(it) }
    } else {
        entry(actualStateString)
    }
}

@Composable
internal fun LyricsSettingsMenu.LyricsFontSizeEntry(
    selected: LyricsFontSize,
    onValueSelected: (LyricsFontSize) -> Unit,
    onShowLyricsSizeDialog: () -> Unit,
) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_size),
        icon = R.drawable.text,
        selectedValue = selected,
        values = LyricsFontSize.entries.toList(),
        valueText = { value ->
            when (value) {
                LyricsFontSize.Light -> stringResource(R.string.lyrics_font_size_small_label)
                LyricsFontSize.Medium -> stringResource(R.string.common_size_medium)
                LyricsFontSize.Heavy -> stringResource(R.string.lyrics_font_size_large_label)
                LyricsFontSize.Large -> stringResource(R.string.lyrics_font_size_extra_large_label)
                LyricsFontSize.Custom -> stringResource(R.string.common_option_custom)
            }
        },
        onValueSelected = onValueSelected,
        trailingContent = {
            if (selected == LyricsFontSize.Custom) {
                Box(
                    modifier = Modifier
                        .size(NativeIconActionSize)
                        .clip(uiRoundnessShape())
                        .iconBadgeBackground(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape())
                        .clickable(
                            role = Role.Button,
                            onClick = onShowLyricsSizeDialog,
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.text),
                        tint = iconBadgeGlyphColor(colorPalette().accent),
                        contentDescription = stringResource(R.string.lyrics_size),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    )
}

@Composable
internal fun LyricsSettingsMenu.LyricsColorSourceEntry(value: LyricsColor, onValueSelected: (LyricsColor) -> Unit) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_color),
        icon = R.drawable.droplet,
        selectedValue = value,
        values = LyricsColor.entries.toList(),
        valueText = { value ->
            when (value) {
                LyricsColor.White -> stringResource(R.string.lyrics_color_white)
                LyricsColor.Thememode -> stringResource(R.string.common_color_source_theme)
                LyricsColor.Cover -> stringResource(R.string.common_color_source_artwork)
                LyricsColor.Custom -> stringResource(R.string.common_color_custom)
            }
        },
        onValueSelected = onValueSelected
    )
}

@Composable
internal fun LyricsSettingsMenu.LyricsHighlightEntry(value: LyricsHighlight, onValueSelected: (LyricsHighlight) -> Unit) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_text_highlight_label),
        icon = R.drawable.horizontal_bold_line_rounded,
        selectedValue = value,
        values = LyricsHighlight.entries.toList(),
        valueText = { value ->
            when (value) {
                LyricsHighlight.None -> stringResource(R.string.common_option_none)
                LyricsHighlight.White -> stringResource(R.string.lyrics_color_white)
                LyricsHighlight.Black -> stringResource(R.string.common_color_black)
            }
        },
        onValueSelected = onValueSelected
    )
}

@Composable
internal fun LyricsSettingsMenu.LyricsBackgroundEntry(value: LyricsBackground, onValueSelected: (LyricsBackground) -> Unit) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_background_label),
        icon = R.drawable.droplet,
        selectedValue = value,
        values = LyricsBackground.entries.toList(),
        valueText = { value ->
            when (value) {
                LyricsBackground.None -> stringResource(R.string.common_option_none)
                LyricsBackground.Black -> stringResource(R.string.common_color_black)
                LyricsBackground.White -> stringResource(R.string.lyrics_color_white)
            }
        },
        onValueSelected = onValueSelected
    )
}
