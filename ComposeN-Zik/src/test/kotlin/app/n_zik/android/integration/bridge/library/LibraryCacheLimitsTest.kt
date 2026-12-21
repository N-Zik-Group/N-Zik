package app.n_zik.android.integration.bridge.library

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.preferences.setProfileShares
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LibraryCacheLimitsTest {
    @Test
    fun `streaming cache uses the custom size only for the custom selection`() {
        assertEquals(64_000_000L, ExoPlayerDiskCacheMaxSize.Custom.configuredMaxBytes(64))
        assertEquals(2_048_000_000L, ExoPlayerDiskCacheMaxSize.`2GB`.configuredMaxBytes(64))
        assertEquals(1_000_000L, ExoPlayerDiskCacheMaxSize.Disabled.configuredMaxBytes(64))
        assertNull(ExoPlayerDiskCacheMaxSize.Unlimited.configuredMaxBytes(64))
    }

    @Test
    fun `bridge reports the persistent download limit of the effective storage owner`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val profile = "cache-limit-test"
        setActiveProfile(profile, context)
        val provider = DatabaseLibraryProvider(context)
        val preferences = profileDataPrefs(context, profile)
        assertEquals(2_048_000_000L, provider.downloadCacheMaxBytes())
        preferences.edit().putString(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.Disabled.name).commit()
        assertEquals(0L, provider.downloadCacheMaxBytes())
        profileDataPrefs(context, DEFAULT_PROFILE_ID).edit()
            .putString(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.Unlimited.name).commit()
        context.setProfileShares(ProfileDataItem.DOWNLOADS, profile, true)
        assertNull(provider.downloadCacheMaxBytes())
    }
}
