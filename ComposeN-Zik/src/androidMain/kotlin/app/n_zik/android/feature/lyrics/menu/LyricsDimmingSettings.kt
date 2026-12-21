package app.n_zik.android.feature.lyrics.menu

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.menu.entries.ToggleSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.CoverDimmingSlider
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.defaultLyricsCoverDimmingOpacity

@Composable
internal fun LyricsSettingsMenu.LyricsDimmingToggle(coverDimmingEnabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ToggleSettingEntry(
        title = stringResource(R.string.lyrics_cover_dimming_title),
        icon = R.drawable.images_sharp,
        isChecked = coverDimmingEnabled,
        onCheckedChange = onCheckedChange
    )
}

@Composable
internal fun LyricsDimmingSlider(coverDimmingOpacity: Float, onOpacityChange: (Float) -> Unit) {
    CoverDimmingSlider(
        title = stringResource(R.string.lyrics_cover_dimming_opacity),
        opacity = coverDimmingOpacity,
        defaultOpacity = defaultLyricsCoverDimmingOpacity,
        onOpacityChange = onOpacityChange,
        onSlideComplete = Toaster::done,
        modifier = Modifier.fillMaxWidth(),
    )
}
