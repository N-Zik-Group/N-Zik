package app.n_zik.android.feature.settings.components.about

import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageTitle
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageDescription

/** About page with autonomous information, support and contributor cards. */
@Suppress("UNUSED_PARAMETER") // Retained navigation signature for existing callers.
@Composable
fun About(navController: NavController) {

    Column(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .settingsTopContentPadding()
    ) {
        SettingsPageTitle(stringResource(R.string.about_title), R.drawable.information)
        SettingsPageDescription(stringResource(R.string.settings_about_page_description))

        AboutSettingsContent()
    }
}

/** Content-only host shared by the legacy About page and thematic category shell. */
@Composable
internal fun AboutSettingsContent(
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
) {
    if (selectedCards == null || R.string.about_title in selectedCards) {
        SettingsCardSlot(R.string.about_title, modifier = { cardModifier(R.string.about_title) }) { AboutAppCard() }
    }
    if (selectedCards == null || R.string.settings_section_troubleshooting_title in selectedCards) {
        SettingsCardSlot(R.string.settings_section_troubleshooting_title, modifier = { cardModifier(R.string.settings_section_troubleshooting_title) }) { AboutSupportCard() }
    }
    if (selectedCards == null || R.string.settings_section_contributors_title in selectedCards) {
        SettingsCardSlot(R.string.settings_section_contributors_title, modifier = { cardModifier(R.string.settings_section_contributors_title) }) { AboutContributorsCard() }
    }
}
