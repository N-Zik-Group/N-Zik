package app.n_zik.android.feature.settings.components.data

import android.app.Application
import android.text.format.Formatter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.preferences.setProfileShares
import app.n_zik.android.data.downloads.utils.cache.DownloadCacheSpace
import app.n_zik.android.data.downloads.utils.cache.DownloadQuotaCache
import app.n_zik.android.data.settings.options.CacheType
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadCacheIndicatorOffMainTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()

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

    @Test
    fun `cached indicator follows the owners custom cap and unlimited setting`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val profile = "streaming-indicator-test"
        val ownerPreferences = profileDataPrefs(context, DEFAULT_PROFILE_ID)
        setActiveProfile(profile, context)
        context.setProfileShares(ProfileDataItem.MEDIA_CACHE, profile, false)
        profileDataPrefs(context, profile).edit()
            .putString(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`32MB`.name)
            .commit()
        ownerPreferences.edit()
            .putString(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.Custom.name)
            .putInt(exoPlayerCustomCacheKey, 123)
            .commit()

        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) {
                val limit = rememberStreamingCacheLimit()
                if (limit.bytes != null) {
                    CacheSpaceIndicator(cacheType = CacheType.CachedSongs, streamingCacheLimit = limit)
                }
            }
        }

        compose.onNodeWithText(" / 32MB", substring = true).assertExists()
        compose.runOnIdle { context.setProfileShares(ProfileDataItem.MEDIA_CACHE, profile, true) }
        val customSize = Formatter.formatShortFileSize(context, 123_000_000L)
        compose.onNodeWithText(" / $customSize", substring = true).assertExists()
        compose.runOnIdle { ownerPreferences.edit().putInt(exoPlayerCustomCacheKey, 456).commit() }
        val updatedSize = Formatter.formatShortFileSize(context, 456_000_000L)
        compose.onNodeWithText(" / $updatedSize", substring = true).assertExists()
        compose.runOnIdle {
            ownerPreferences.edit().putString(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.Unlimited.name).commit()
        }
        compose.onNodeWithText(" / ", substring = true).assertDoesNotExist()
        compose.runOnIdle { context.setProfileShares(ProfileDataItem.MEDIA_CACHE, profile, false) }
        compose.onNodeWithText(" / 32MB", substring = true).assertExists()
    }

    @Test
    fun `open download indicator follows physical commits and removals`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val changes = DownloadCacheSpace()
        val root = temporary.newFolder().canonicalFile

        StandaloneDatabaseProvider(context).use { database ->
            val simpleCache = SimpleCache(root, changes.evictor(NoOpCacheEvictor()), database)
            val cache = DownloadQuotaCache(simpleCache, 8_192L, root)
            val measuredCache = object : Cache by cache {
                override fun getCacheSpace(): Long {
                    assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker-"))
                    return cache.cacheSpace
                }
            }
            val binder = mockk<PlayerServiceModern.Binder> {
                every { downloadCacheBytes } returns changes.bytes(measuredCache)
            }

            try {
                commitSpan(cache, position = 0L)
                compose.setContent {
                    CompositionLocalProvider(
                        LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
                        LocalPlayerServiceBinder provides binder,
                    ) {
                        CacheSpaceIndicator(
                            cacheType = CacheType.DownloadedSongs,
                            downloadCacheLimit = ExoPlayerDiskDownloadCacheMaxSize.`32MB`,
                        )
                    }
                }

                fun awaitMeasuredSize(expected: Long) {
                    val label = "${Formatter.formatShortFileSize(context, expected)} / 32MB"
                    compose.waitUntil(5_000) {
                        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
                    }
                }

                awaitMeasuredSize(4_096L)
                commitSpan(cache, position = 4_096L)
                awaitMeasuredSize(8_192L)
                cache.removeResource("download")
                awaitMeasuredSize(0L)
                commitSpan(cache, position = 0L)
                awaitMeasuredSize(4_096L)
            } finally {
                cache.release()
            }
        }
    }

    private fun commitSpan(cache: Cache, position: Long) {
        val length = 4_096L
        val hole = cache.startReadWrite("download", position, length)
        try {
            val file = cache.startFile("download", position, length)
            file.writeBytes(ByteArray(length.toInt()))
            cache.commitFile(file, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
