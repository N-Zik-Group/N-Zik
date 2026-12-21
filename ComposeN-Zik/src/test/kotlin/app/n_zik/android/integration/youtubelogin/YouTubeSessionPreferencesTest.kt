package app.n_zik.android.integration.youtubelogin

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import app.n_zik.android.MainApplication
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.data.settings.autosyncLikesKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.syncImportEpisodesKey
import app.n_zik.android.data.settings.syncPushSongLikeKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.ytDataSyncIdKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.models.common.AccountInfo
import app.n_zik.innertube.session.parseYouTubeChannels

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class YouTubeSessionPreferencesTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun `renewal preserves sync but switching profile and signing out clear opt ins`() {
        val settings = context.getSharedPreferences("sync-policy", Context.MODE_PRIVATE)
        val secure = context.getSharedPreferences("sync-session", Context.MODE_PRIVATE)
        val first = newYouTubeBrowserProfileName()
        val second = newYouTubeBrowserProfileName()
        val session = YouTubeSession("SAPISID=fixture", "visitor", "channel", "0")
        val info = AccountInfo("First", "first@example.org", null, null)
        val flags = listOf(autosyncLikesKey, syncImportEpisodesKey, syncPushSongLikeKey)
        fun seedOptIns() {
            secure.edit().putBoolean(enableYouTubeSyncKey, true).apply()
            flags.forEach { settings.edit().putBoolean(it, true).apply() }
        }
        fun checkOptIns(expected: Boolean) {
            assertEquals(expected, secure.getBoolean(enableYouTubeSyncKey, !expected))
            flags.forEach { assertEquals(expected, settings.getBoolean(it, !expected)) }
        }

        secure.persistYouTubeLogin(settings, session, info, first, emptyList())
        seedOptIns()
        val anonymousChannel = session.copy(dataSyncId = null)
        secure.persistYouTubeLogin(settings, anonymousChannel, info, first, readYouTubeBrowserAccounts(secure))
        checkOptIns(false)
        seedOptIns()
        val refreshed = anonymousChannel.copy(cookie = "SAPISID=refreshed")
        secure.persistYouTubeLogin(settings, refreshed, info, first, readYouTubeBrowserAccounts(secure))
        checkOptIns(true)
        secure.persistYouTubeLogin(settings, session, info, first, readYouTubeBrowserAccounts(secure))
        checkOptIns(false)
        seedOptIns()
        val renewal = session.copy(cookie = "SAPISID=renewed")
        secure.persistYouTubeLogin(settings, renewal, info, first, readYouTubeBrowserAccounts(secure))
        checkOptIns(true)
        secure.persistYouTubeLogin(settings, renewal, info, second, readYouTubeBrowserAccounts(secure))
        checkOptIns(false)
        seedOptIns()
        secure.persistYouTubeLogin(settings, renewal.copy(dataSyncId = "other"), info, second, readYouTubeBrowserAccounts(secure))
        checkOptIns(false)
        seedOptIns()
        secure.removeYouTubeLogin(settings)
        checkOptIns(false)
        assertNull(secure.readYouTubeSession().cookie)
        assertEquals(listOf(first, second), readYouTubeBrowserAccounts(secure).map { it.profileName })
        assertNull(secure.removableYouTubeProfile(isolationSupported = false))
        assertEquals(second, secure.removableYouTubeProfile(isolationSupported = true))
        removeYouTubeBrowserAccount(secure, second)
        assertEquals(first, readYouTubeBrowserAccounts(secure).single().profileName)
        assertNull(secure.removableYouTubeProfile(isolationSupported = true))
    }

    @Test
    fun `verified expiration and reconnect preserve each profile choice`() {
        val prefs = context.getSharedPreferences("login-policy", Context.MODE_PRIVATE)
        val secure = context.getSharedPreferences("login-session", Context.MODE_PRIVATE)
        val account = YouTubeSession("SAPISID=fixture", "visitor", "channel", "2", delegated = true)
        secure.edit().apply { putYouTubeSession(account) }.putBoolean(enableYouTubeLoginKey, true).apply()
        val previous = Innertube.youtubeSessionSnapshot()
        val status = MainApplication.cookieStatus
        val browseBefore = Innertube.useLoginForBrowse
        val searchBefore = Innertube.useLoginForSearch
        try {
            for (browse in listOf(false, true)) for (search in listOf(false, true)) {
                prefs.edit().putBoolean(useLoginForBrowseKey, browse).putBoolean(useLoginForSearchKey, search).apply()
                Store.setSession(account)
                prefs.expireYouTubeLogin(secure, account.copy(delegated = false))
                assertEquals(account, Innertube.youtubeSessionSnapshot())
                prefs.expireYouTubeLogin(secure, account)
                assertEquals(true, prefs.getBoolean(ytCookieExpiredKey, false))
                assertNull(Innertube.youtubeSessionSnapshot().cookie)
                assertEquals(account, secure.readYouTubeSession())
                Store.setSession(account)
                prefs.restoreVerifiedYouTubeLogin()
                assertEquals(false, prefs.getBoolean(ytCookieExpiredKey, false))
                assertEquals(browse, Innertube.useLoginForBrowse)
                assertEquals(search, Innertube.useLoginForSearch)
            }
        } finally {
            Store.setSession(previous)
            Innertube.useLoginForBrowse = browseBefore
            Innertube.useLoginForSearch = searchBefore
            MainApplication.cookieStatus = status
        }
    }

    @Test
    fun `discovery keeps a shared channel in its first Google account and preserves add order`() {
        val prefs = context.getSharedPreferences("browser-channel-ownership", Context.MODE_PRIVATE)
        val first = newYouTubeBrowserProfileName()
        val second = newYouTubeBrowserProfileName()
        val firstChannels = parseYouTubeChannels("""
            {"accountItem":{"accountName":{"simpleText":"Original"},"channelHandle":{"simpleText":"@original"}}}
        """)
        val secondChannels = parseYouTubeChannels("""
            {"choices":[
              {"accountItem":{"accountName":{"simpleText":"New"},"channelHandle":{"simpleText":"@new"}}},
              {"accountItem":{"accountName":{"simpleText":"Original"},"channelHandle":{"simpleText":"@ORIGINAL"}}}
            ]}
        """)
        rememberYouTubeBrowserAccount(prefs, first, firstChannels)
        val roster = rememberYouTubeBrowserAccount(prefs, second, secondChannels)
        assertEquals(listOf(first, second), roster.map { it.profileName })
        assertEquals(listOf("@original"), roster[0].channels.map { it.handle })
        assertEquals(listOf("@new"), roster.uniqueDiscoveredChannels(second, secondChannels).map { it.handle })
        assertEquals(listOf("@new"), roster[1].channels.map { it.handle })
        val refreshed = rememberYouTubeBrowserAccount(prefs, first, firstChannels)
        assertEquals(listOf(first, second), refreshed.map { it.profileName })
    }

    @Test
    fun `discovered channels persist before an account is selected`() {
        val prefs = context.getSharedPreferences("discovered-browser-accounts", Context.MODE_PRIVATE)
        val first = newYouTubeBrowserProfileName()
        val second = newYouTubeBrowserProfileName()
        val channel = parseYouTubeChannels("""
            {"accountItem":{"accountName":{"simpleText":"Second channel"},"channelHandle":{"simpleText":"@second"}}}
        """)
        prefs.edit().apply {
            putYouTubeBrowserAccount(first, AccountInfo("First", "first@example.org", null, null), emptyList())
        }.apply()
        rememberYouTubeBrowserAccount(prefs, second, channel)

        val roster = readYouTubeBrowserAccounts(prefs)
        assertEquals(listOf(first, second), roster.map { it.profileName })
        assertEquals("@second", roster[1].channels.single().handle)
        assertEquals(first, readActiveYouTubeBrowserAccount(prefs))
    }

    @Test
    fun `adding and forgetting one browser account preserves the others`() {
        val prefs = context.getSharedPreferences("browser-accounts", Context.MODE_PRIVATE)
        val first = newYouTubeBrowserProfileName()
        val second = newYouTubeBrowserProfileName()
        prefs.edit().apply {
            putYouTubeBrowserAccount(first, AccountInfo("First", "first@example.org", null, null), emptyList())
        }.apply()
        prefs.edit().apply {
            putYouTubeBrowserAccount(second, AccountInfo("Second", "second@example.org", null, null), readYouTubeBrowserAccounts(prefs))
        }.apply()

        assertEquals(listOf(first, second), readYouTubeBrowserAccounts(prefs).map { it.profileName })
        assertEquals(second, readActiveYouTubeBrowserAccount(prefs))
        removeYouTubeBrowserAccount(prefs, first)
        assertEquals(listOf(second), readYouTubeBrowserAccounts(prefs).map { it.profileName })
        assertEquals(second, readActiveYouTubeBrowserAccount(prefs))
    }

    @Test
    fun `replacement persists selected channel and leaves other profile isolated`() {
        val personal = context.getSharedPreferences("personal", Context.MODE_PRIVATE)
        val other = context.getSharedPreferences("other", Context.MODE_PRIVATE)
        val first = YouTubeSession("SAPISID=fixture", "visitor-1", "channel-1", "0")
        val second = YouTubeSession("SAPISID=fixture", "visitor-2", "channel-2", "2", delegated = true)
        personal.edit().apply { putYouTubeSession(first) }.apply()
        personal.edit().apply { putYouTubeSession(second) }.apply()

        assertEquals(second, context.getSharedPreferences("personal", Context.MODE_PRIVATE).readYouTubeSession())
        assertEquals(YouTubeSession(null, null, null, null), other.readYouTubeSession())

        val initialRuntime = Innertube.youtubeSessionSnapshot()
        try {
            Store.setSession(personal.readYouTubeSession())
            assertEquals(second, Innertube.youtubeSessionSnapshot())
            Store.setSession(other.readYouTubeSession())
            assertNull(Innertube.youtubeSessionSnapshot().cookie)
            assertNull(Innertube.youtubeSessionSnapshot().dataSyncId)
        } finally {
            Store.setSession(initialRuntime)
        }
    }

    @Test
    fun `legacy credentials restore without an explicit account index`() {
        val prefs = context.getSharedPreferences("legacy", Context.MODE_PRIVATE)
        prefs.edit().putString(ytCookieKey, "SAPISID=fixture").putString(ytDataSyncIdKey, "legacy-channel").apply()

        assertNull(prefs.removableYouTubeProfile(isolationSupported = true))
        val restored = prefs.readYouTubeSession()
        assertEquals("SAPISID=fixture", restored.cookie)
        assertEquals("legacy-channel", restored.dataSyncId)
        assertNull(restored.authUser)
    }

    @Test
    fun `removing the cookie also drops orphaned channel routing`() {
        val prefs = context.getSharedPreferences("signed-out", Context.MODE_PRIVATE)
        prefs.edit().apply { putYouTubeSession(YouTubeSession("SAPISID=fixture", null, "channel", "2")) }.apply()
        prefs.edit().remove(ytCookieKey).apply()

        assertEquals(YouTubeSession(null, null, null, null), prefs.readYouTubeSession())
    }
}
