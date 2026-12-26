package app.n_zik.android.feature.lyrics.menu

import app.n_zik.android.design.menu.entries.EnumSettingEntry
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.feature.lyrics.options.LyricsType

@Composable
internal fun LyricsSettingsMenu.LyricsAlignmentEntry(
    lyricsAlignment: LyricsAlignment,
    onValueSelected: (LyricsAlignment) -> Unit,
) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_alignment_label),
        icon = R.drawable.text,
        selectedValue = lyricsAlignment,
        values = LyricsAlignment.entries,
        valueText = { value ->
            when (value) {
                LyricsAlignment.Left -> stringResource(R.string.lyrics_alignment_left_label)
                LyricsAlignment.Center -> stringResource(R.string.lyrics_alignment_center_label)
                LyricsAlignment.Right -> stringResource(R.string.lyrics_alignment_right_label)
            }
        },
        onValueSelected = onValueSelected,
    )
}

@Composable
internal fun LyricsSettingsMenu.LyricsOutlineEntry(
    lyricsOutline: LyricsOutline,
    renderedType: LyricsType,
    onValueSelected: (LyricsOutline) -> Unit,
) {
    EnumSettingEntry(
        title = stringResource(R.string.lyrics_text_outline_label),
        icon = R.drawable.horizontal_bold_line,
        selectedValue = lyricsOutline,
        values = LyricsOutline.entries.filter {
            it != LyricsOutline.Glow || renderedType != LyricsType.Unsynced
        },
        valueText = { value ->
            when (value) {
                LyricsOutline.None -> stringResource(R.string.common_option_none)
                LyricsOutline.Thememode -> stringResource(R.string.common_color_source_theme)
                LyricsOutline.White -> stringResource(R.string.lyrics_color_white)
                LyricsOutline.Black -> stringResource(R.string.common_color_black)
                LyricsOutline.Rainbow -> stringResource(R.string.lyrics_style_fluid_rainbow_label)
                LyricsOutline.Glow -> stringResource(R.string.lyrics_text_glow_label)
            }
        },
        onValueSelected = onValueSelected,
    )
}
