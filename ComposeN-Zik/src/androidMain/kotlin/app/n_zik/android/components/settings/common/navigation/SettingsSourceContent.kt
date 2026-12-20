package app.n_zik.android.components.settings.common.navigation

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController

import app.n_zik.android.R
import app.n_zik.android.components.settings.about.AboutSettingsContent
import app.n_zik.android.components.settings.accounts.AccountsSettingsContent
import app.n_zik.android.components.settings.ai.AIRecommendationSettingsContent
import app.n_zik.android.components.settings.appearance.AppearanceSettingsContent
import app.n_zik.android.components.settings.common.controls.SettingsCardSlot
import app.n_zik.android.components.settings.data.DataSettingsContent
import app.n_zik.android.components.settings.general.GeneralSettingsContent
import app.n_zik.android.components.settings.network.NetworkSettingsContent
import app.n_zik.android.components.settings.other.OtherSettingsContent
import app.n_zik.android.components.settings.privacy.PermissionUsageSettingsCard
import app.n_zik.android.components.settings.privacy.PrivacyScreenCaptureCard
import app.n_zik.android.components.settings.ui.UiSettingsContent
import app.n_zik.android.components.tab.controls.Search

@OptIn(ExperimentalAnimationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun SettingsSourceContent(
    tab: Int,
    search: Search,
    navController: NavController,
    selection: Set<Int>,
    decorate: @Composable (Int) -> Modifier,
    searchTarget: String,
) {
    when (tab) {
        0 -> GeneralSettingsContent(search, selectedCards = selection, cardModifier = decorate)
        1 -> UiSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        2 -> AppearanceSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        3 -> AIRecommendationSettingsContent(
            search, navController, selectedCards = selection, cardModifier = decorate,
        )
        4 -> DataSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        5 -> AccountsSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        6 -> NetworkSettingsContent(
            search, navController, selectedCards = selection, cardModifier = decorate, searchTarget = searchTarget,
        )
        7 -> OtherSettingsContent(search, selectedCards = selection, cardModifier = decorate)
        8 -> AboutSettingsContent(selectedCards = selection, cardModifier = decorate)
        9 -> {
            if (R.string.privacy_screen_protection in selection) SettingsCardSlot(R.string.privacy_screen_protection, modifier = { decorate(R.string.privacy_screen_protection) }) { PrivacyScreenCaptureCard() }
            if (R.string.permissions_usage_journal in selection) SettingsCardSlot(R.string.permissions_usage_journal, modifier = { decorate(R.string.permissions_usage_journal) }) { PermissionUsageSettingsCard() }
        }
    }
}
