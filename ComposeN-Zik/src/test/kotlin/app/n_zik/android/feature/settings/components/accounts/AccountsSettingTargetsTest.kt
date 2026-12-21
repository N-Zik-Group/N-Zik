package app.n_zik.android.feature.settings.components.accounts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.integration.discord.settings.discordAdvancedSettingKeys
import app.n_zik.android.feature.settings.components.accounts.discord.DiscordButtonField

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccountsSettingTargetsTest {
    @Test
    fun `account routes exclude retired profile storage and retain deep links`() {
        val cards = SettingsCards.filter { it.tab == 5 }
        assertEquals(
            listOf(
                R.string.profile_face, R.string.settings_youtube_music_title, R.string.sync_data_with_ytm_account,
                R.string.sync_imported_playlists_automatic_title, R.string.sync_import_from_youtube,
                R.string.sync_push_to_youtube, R.string.settings_lastfm_title, R.string.settings_discord_title,
                R.string.listen_together_title, R.string.settings_reset, R.string.common_brand_github,
            ),
            cards.map { it.titleRes },
        )
        assertEquals(R.string.profile_face, cards.single { it.focusId == "profiles" }.titleRes)
        assertEquals(R.string.listen_together_title, cards.single { it.focusId == "listentogether" }.titleRes)
    }

    @Test
    fun `search and advanced presence controls resolve to their own account cards`() {
        val entries = AllSettingsEntryTargets.filter { it.tab == 5 }
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        val search = entries.single { it.id == "embedded.youtube.use_account_for_searches" }
        assertEquals(R.string.settings_youtube_music_title, search.cardTitleRes)
        assertEquals(R.string.settings_youtube_authenticated_search_label, search.labelRes)
        val controls = entries.filter {
            it.cardTitleRes == R.string.settings_discord_title &&
                (it.id.startsWith("accounts.social_discord.discord_advanced_") ||
                    it.id == "accounts.social_discord.discord_activity_type" ||
                    it.id == "accounts.social_discord.discord_pause_presence")
        }
        assertEquals(discordAdvancedSettingKeys.size, controls.size)
        assertTrue(controls.map { it.id }.containsAll(DiscordButtonField.entries.map { it.targetId }))
    }
}
