package app.n_zik.android.data.backup

import app.n_zik.android.data.backup.archive.SettingsArchiveCredentials
import app.n_zik.android.data.backup.archive.SettingsPreferencesBridge
import app.n_zik.android.data.backup.automatic.exportSettings

import java.io.File

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.feature.backup.importing.components.ImportSettings
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.core.rescue.settings.RescueSettingsCsv
import app.n_zik.android.integration.discord.settings.discordAdvancedRefreshIntervalMsKey
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmMinTrackDurationSecondsKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.proxyPasswordEncryptedKey
import app.n_zik.android.data.settings.proxyPasswordKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsArchiveRegressionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val plain = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
    private val secure = context.getSharedPreferences("test_secure", Context.MODE_PRIVATE)
    private val file = File(context.cacheDir, "settings.csv")
    private val uri = Uri.fromFile(file)

    @Before
    fun reset() {
        plain.edit().clear().commit()
        secure.edit().clear().commit()
        RescueFiles.initialize(context)
        RescueFiles.setRescueProfile("default")
    }

    @Test
    fun `inactive profile exports only selected vault entries`() {
        val inactive = context.getSharedPreferences("preferences_work", Context.MODE_PRIVATE)
        val reserved = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS + proxyPasswordKey
        inactive.edit().clear().apply {
            reserved.forEach { putString(it, "legacy") }
            putString("ordinary", "keep")
        }.commit()
        secure.edit().putString(ytCookieKey, "selected")
            .putString(SettingsArchiveCredentials.DISCORD_KEYS.first(), "excluded").commit()
        fun exported() = file.inputStream().use { RescueFiles.readSettingsCsv(it) }
        RescueFiles.exportSettings(context, uri, Result.success(secure), profile = "work").getOrThrow()
        assertTrue(exported().any { it.second == "ordinary" && it.third == "keep" })
        assertFalse(exported().any { it.second in reserved })
        val skipped = RescueFiles.exportSettings(
            context, uri, Result.failure(IllegalStateException()), includeYtb = true, includeProxy = true, profile = "work",
        ).getOrThrow()
        assertTrue(skipped.encryptedSkipped)
        assertFalse(exported().any { it.second in reserved })
        RescueFiles.exportSettings(context, uri, Result.success(secure), includeYtb = true, profile = "work").getOrThrow()
        assertEquals(listOf(ytCookieKey to "selected"), exported().filter { it.second in reserved }.map { it.second to it.third })
    }

    @Test
    fun `expiry is local until an accepted cookie is saved`() {
        plain.edit().putBoolean(ytCookieExpiredKey, true).commit()
        assertFalse(SettingsPreferencesBridge.export(context, plain).any { it.second == ytCookieExpiredKey })
        file.writeText("Type,Key,Value\nBoolean,$ytCookieExpiredKey,false\nString,other,value\n")
        RescueFiles.importSettings(context, uri, Result.success(secure)).getOrThrow()
        assertTrue(plain.getBoolean(ytCookieExpiredKey, false))
        file.appendText("String,$ytCookieKey,new\n")
        RescueFiles.importSettings(context, uri).getOrThrow()
        assertTrue(plain.getBoolean(ytCookieExpiredKey, false))
        val failed = mockk<SharedPreferences.Editor>()
        every { failed.commit() } returns false
        assertTrue(runCatching { SettingsPreferencesBridge.commitCredentials(failed, plain, true) }.isFailure)
        assertTrue(plain.getBoolean(ytCookieExpiredKey, false))
        RescueFiles.importSettings(context, uri, Result.success(secure)).getOrThrow()
        assertEquals("new", secure.getString(ytCookieKey, null))
        assertFalse(plain.contains(ytCookieExpiredKey))
    }

    @Test
    fun `both imports reject invalid startup values before committing earlier rows`() {
        for (row in listOf(
            "Boolean,$proxyPasswordEncryptedKey,false", "Int,$proxyPasswordKey,5",
            "String,$isLastfmScrobblingEnabledKey,true", "Boolean,$lastfmMinTrackDurationSecondsKey,true",
            "Long,$discordAdvancedRefreshIntervalMsKey,5000",
            "String,$enableYouTubeLoginKey,true", "String,$enableYouTubeSyncKey,false",
            "String,$proxyPortKey,80", "Int,$useLoginForBrowseKey,1", "Boolean,$useLoginForBrowseKey,invalid",
            "String,$exoPlayerCustomCacheKey,32", "Boolean,$ytCookieKey,true",
        )) {
            file.writeText("Type,Key,Value\nString,earlier,value\n$row\n")
            assertTrue(RescueFiles.importSettings(context, uri, Result.success(secure)).isFailure)
            assertTrue(runCatching { file.inputStream().use { ImportSettings.onImport(context, it) } }.isFailure)
            assertFalse(plain.contains("earlier"))
        }
        file.writeText("Type,Key,Value\nInteger,$proxyPortKey,8080\n")
        RescueFiles.importSettings(context, uri).getOrThrow()
        assertEquals(8080, plain.getInt(proxyPortKey, 0))
    }

    @Test
    fun `legacy proxy password only reaches the vault and explicit encrypted alias wins`() {
        val legacy = "String,$proxyPasswordKey,legacy\n"
        val current = "String,$proxyPasswordEncryptedKey,current\n"
        file.writeText("Type,Key,Value\n$legacy")
        assertTrue(RescueFiles.importSettings(context, uri).getOrThrow().encryptedSkipped)
        assertFalse(plain.contains(proxyPasswordKey))
        RescueFiles.importSettings(context, uri, Result.success(secure)).getOrThrow()
        assertEquals("legacy", secure.getString(proxyPasswordEncryptedKey, null))
        for (aliases in listOf(legacy + current, current + legacy)) {
            file.writeText("Type,Key,Value\n$aliases")
            RescueFiles.importSettings(context, uri, Result.success(secure)).getOrThrow()
            assertEquals("current", secure.getString(proxyPasswordEncryptedKey, null))
            assertFalse(plain.contains(proxyPasswordKey))
            assertFalse(plain.contains(proxyPasswordEncryptedKey))
        }
    }

    @Test
    fun `publication subscriptions round trip empty and escaped sets and reject malformed archives`() {
        val key = "themeStore.publications.9"
        val seen = setOf("first,second", "a\"b")
        plain.edit().putStringSet(key, seen).putStringSet("themeStore.publications.7", emptySet()).commit()
        RescueFiles.exportSettings(context, uri).getOrThrow()
        plain.edit().clear().commit()
        file.inputStream().use { ImportSettings.onImport(context, it) }
        assertEquals(seen, plain.getStringSet(key, null))
        assertEquals(emptySet<String>(), plain.getStringSet("themeStore.publications.7", null))
        for (bad in listOf("[123]", "[null]", "not-json", "[\"\"]", "[\"a\",\"a\"]")) {
            file.outputStream().use {
                RescueSettingsCsv.write(it, listOf(Triple("String", "other", "value"), Triple(RescueSettingsCsv.PUBLICATIONS, key, bad)))
            }
            assertTrue(RescueFiles.importSettings(context, uri).isFailure)
            assertFalse(plain.contains("other"))
            assertEquals(seen, plain.getStringSet(key, null))
        }
        file.writeText("Type,Key,Value\nString,other,ok\nHashSet,$key,[ambiguous]\n")
        RescueFiles.importSettings(context, uri).getOrThrow()
        assertEquals("ok", plain.getString("other", null))
        assertEquals(seen, plain.getStringSet(key, null))
    }
}
