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
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.rememberPreference

/** Preserves the original Recommendations settings and actions. */
@UnstableApi
@Composable
internal fun AiRecommendationsCard(search: Search) {
    var recommendationsNumber by rememberPreference(recommendationsNumberKey, RecommendationsNumber.Adaptive)
    val searchCtx_4 = search.inputValue.isBlank() || stringResource(R.string.settings_section_smart_recommendations_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_number).contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.settings_section_smart_recommendations_title),
        icon = R.drawable.smart_shuffle,
        visible = searchCtx_4,
        content = {
            var showRecommendationsDialog by remember { mutableStateOf(false) }
            if (search.inputValue.isBlank() || stringResource(R.string.recommendations_number).contains(search.inputValue, true)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.smart_recommendations.smart_recommendations_number"),
                    title = stringResource(R.string.recommendations_number),
                    text = stringResource(R.string.recommendations_smart_song_count_description),
                    selectedValueText = if (recommendationsNumber == RecommendationsNumber.Adaptive)
                        stringResource(R.string.recommendations_adaptive_description) else recommendationsNumber.text,
                    icon = R.drawable.shuffle,
                    onClick = { showRecommendationsDialog = true }
                )
            }

            DialogPresence(visible = showRecommendationsDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.recommendations_number),
                    selectedValue = recommendationsNumber,
                    values = RecommendationsNumber.values().toList(),
                    onValueSelected = { recommendationsNumber = it },
                    valueText = {
                        when (it) {
                            RecommendationsNumber.Adaptive -> stringResource(R.string.recommendations_adaptive)
                            else -> it.text
                        }
                    },
                    onDismiss = { showRecommendationsDialog = false }
                )
            }
        }
    )
}
