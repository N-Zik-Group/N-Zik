package app.n_zik.android.feature.settings.components.ai

import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.app.navigation.tabs.controls.Search

/** Controls whether the Quick Picks page appears in the home navigation. */
@UnstableApi
@Composable
internal fun AiGeneralCard(search: Search) {
    var enableQuickPicksPage by rememberPreference(enableQuickPicksPageKey, true)
    val title = stringResource(R.string.settings_section_home_visibility_title)
    val label = stringResource(R.string.settings_home_tab_enabled_label)
    val description = stringResource(R.string.home_feed_enabled_description)
    val groupTitle = stringResource(R.string.settings_group_home_availability)
    val query = normalizedSettingsText(search.inputValue)
    SettingsSectionCard(
        title = title,
        icon = R.drawable.settings,
        groupTitleRes = R.string.settings_group_home_availability,
        visible = sequenceOf(title, groupTitle, label, description).any { normalizedSettingsText(it).contains(query) },
        content = {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("ai.tab_general.enable_quick_picks_page"),
                title = label,
                text = description,
                isChecked = enableQuickPicksPage,
                onCheckedChange = { enableQuickPicksPage = it },
                icon = R.drawable.floating_dock_home,
            )
        },
    )
}
