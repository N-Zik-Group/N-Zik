package app.n_zik.android.feature.settings.components.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.home.screen.feed.state.resetQuickPicks
import app.n_zik.android.design.state.persist.LocalPersistMap
import app.n_zik.android.design.helpers.toast.Toaster

/** Resets recommendations independently of listening history. */
@UnstableApi
@Composable
internal fun AiDataCard(search: Search) {
    val quickPicksCache = LocalPersistMap.current
    var confirmReset by remember { mutableStateOf(false) }
    val title = stringResource(R.string.settings_section_quick_picks_refresh_title)
    val groupTitle = stringResource(R.string.settings_group_recommendation_data)
    val resetTitle = stringResource(R.string.home_feed_action_reset)
    val resetDescription = stringResource(R.string.recommendations_reset_content_description)
    val query = normalizedSettingsText(search.inputValue)
    val showCard = query.isEmpty() || listOf(title, groupTitle, resetTitle, resetDescription)
        .any { normalizedSettingsText(it).contains(query) }
    DialogPresence(visible = confirmReset) {
        ConfirmationDialog(
            title = resetTitle,
            confirmText = stringResource(R.string.common_action_reset),
            text = resetDescription,
            onDismiss = { confirmReset = false },
            onConfirm = {
                quickPicksCache?.let(::resetQuickPicks)
                Toaster.s(R.string.home_feed_reset_complete)
            }
        )
    }

    SettingsSectionCard(
        title = title,
        icon = R.drawable.server,
        visible = showCard,
        content = {
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("ai.tab_data.reset_quick_picks"),
                title = resetTitle,
                text = resetDescription,
                icon = R.drawable.trash,
                onClick = { confirmReset = true }
            )
        }
    )
}
