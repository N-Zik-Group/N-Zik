package app.n_zik.android.ui.components.themed

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.core.profiles.ProfileDataItem
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.core.profiles.setProfileShares
import app.n_zik.android.enums.CacheType
import app.n_zik.android.enums.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.utils.DEFAULT_PROFILE_ID
import app.n_zik.android.utils.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.utils.setActiveProfile
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadCacheIndicatorTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `download indicator tracks the effective owner and changes to its quota`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val profile = "download-indicator-test"
        fun setQuota(owner: String, limit: ExoPlayerDiskDownloadCacheMaxSize) {
            profileDataPrefs(context, owner).edit().putString(exoPlayerDiskDownloadCacheMaxSizeKey, limit.name).commit()
        }
        setActiveProfile(profile, context)
        setQuota(profile, ExoPlayerDiskDownloadCacheMaxSize.Disabled)
        setQuota(DEFAULT_PROFILE_ID, ExoPlayerDiskDownloadCacheMaxSize.Unlimited)

        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) {
                CacheSpaceIndicator(cacheType = CacheType.DownloadedSongs)
            }
        }
        val disabled = context.getString(R.string.common_action_turn_off)
        compose.onNodeWithText(" / $disabled", substring = true).assertExists()
        compose.runOnIdle { context.setProfileShares(ProfileDataItem.DOWNLOADS, profile, true) }
        compose.onNodeWithText(" / ", substring = true).assertDoesNotExist()
        compose.runOnIdle { setQuota(DEFAULT_PROFILE_ID, ExoPlayerDiskDownloadCacheMaxSize.`32MB`) }
        compose.onNodeWithText(" / 32MB", substring = true).assertExists()
        compose.runOnIdle { context.setProfileShares(ProfileDataItem.DOWNLOADS, profile, false) }
        compose.onNodeWithText(" / $disabled", substring = true).assertExists()
    }
}
