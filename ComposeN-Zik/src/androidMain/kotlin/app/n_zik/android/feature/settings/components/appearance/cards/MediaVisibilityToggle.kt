package app.n_zik.android.feature.settings.components.appearance.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry

/** Shared by first launch and the artwork settings so the choice applies before entering the library. */
@Composable
internal fun MediaVisibilityToggle(modifier: Modifier = Modifier) {
    var hidden by rememberPreference(hideMediaKey, false)
    OtherSwitchSettingEntry(
        modifier = modifier,
        icon = R.drawable.image,
        title = stringResource(R.string.settings_hide_media_label),
        text = stringResource(R.string.settings_hide_media_description),
        isChecked = hidden,
        onCheckedChange = { hidden = it },
    )
}
