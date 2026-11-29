package app.n_zik.android.updater.services

import android.app.Application
import android.content.Intent
import android.os.Environment
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.BuildConfig
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplicationimport app.n_zik.android.MainActivity
import app.n_zik.android.components.dialog.updater.CheckForUpdateDialog
import app.n_zik.android.components.dialog.updater.NewUpdateAvailableDialog
import app.n_zik.android.components.settings.common.hasAutoUpdate
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.updater.models.CheckUpdateState
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.utils.checkBetaUpdatesKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.lastUpdateCheckKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.setActiveProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Assert.assertEqualsimport org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Pins the [Updater.githubRelease] state machine around `fetchUpdate`:
 * a previously published release is cleared when a re-check fails (bad
 * network response, or a release whose APK cannot be extracted for the
 * user), and a release is only published once its APK resolved. That is
 * what keeps a failed or undeliverable update from staying visible in
 * the UI (review #2 fix, pinned here per review #3).
 *
 * Robolectric + plain [Application] (the repo idiom from
 * NewUpdateAvailableDialogLandscapeWidthTest) so SharedPreferences,
 * resources and toasts behave natively; the network is scripted through
 * [NetworkClientFactory]. JUnit 4 executed through the project's
 * junit-vintage-engine on the JUnit 5 platform.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UpdaterFetchStateTest {

    private lateinit var httpClient: OkHttpClient

    @Before
    fun setUp() {
        // Service-locator stub — the repo convention (MediaItemUtilsTest):
        // a mockk'd MainApplication over the running plain Application
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns appContext
        Dependencies.init(mainApplication)

        httpClient = mockk()
        mockkObject(NetworkClientFactory)
        every { NetworkClientFactory.getClient() } returns httpClient
        mockkStatic(::hasAutoUpdate)
        every { hasAutoUpdate() } returns true
        NewUpdateAvailableDialog.isCancelled = false
    }

    @After
    fun tearDown() {
        unmockkObject(NetworkClientFactory)
        unmockkStatic(::hasAutoUpdate)
        Updater.githubRelease = null
        Updater.latestChangelog = null
        NewUpdateAvailableDialog.isCancelled = false
        NewUpdateAvailableDialog.isActive = false
    }

    @Test
    fun `unsupported build ignores forced release checks`() {
        every { hasAutoUpdate() } returns false
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.preferences.edit().putLong(lastUpdateCheckKey, 42L).commit()

        // JUnit's synchronous test entry point waits for the updater's process-scoped job.
        runBlocking { Updater.checkForUpdate(isForced = true, checkBetaUpdates = true).join() }
        assertEquals(42L, context.preferences.getLong(lastUpdateCheckKey, 0L))
        verify(exactly = 0) { NetworkClientFactory.getClient() }
    }

    @Test
    fun `last checked time advances only for a valid release response`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val call = mockk<Call>()
        every { httpClient.newCall(any()) } returns call
        context.preferences.edit().putLong(lastUpdateCheckKey, 42L).commit()
        NewUpdateAvailableDialog.isCancelled = true
        // JUnit waits for the updater job before reading preferences.
        runBlocking { Updater.checkForUpdate(automatic = true).join() }
        assertEquals(42L, context.preferences.getLong(lastUpdateCheckKey, 0L))
        verify(exactly = 0) { NetworkClientFactory.getClient() }

        every { call.execute() } returns response(503, null)
        runBlocking { Updater.checkForUpdate(isForced = true).join() }
        assertEquals(42L, context.preferences.getLong(lastUpdateCheckKey, 0L))
        assertFalse(Updater.noCompatibleRelease)
        every { call.execute() } returns response(200, "[]")
        runBlocking { Updater.checkForUpdate(isForced = true).join() }
        assertTrue(context.preferences.getLong(lastUpdateCheckKey, 0L) > 42L)
        assertTrue(Updater.noCompatibleRelease)        assertNull(Updater.githubRelease)    }

    @Test
    // The synchronous JUnit test waits for both updater requests to finish.
    fun `reenabling automatic checks retries a failed stable channel request`() = runBlocking {
        Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = false)
        scriptResponse(code = 503)
        checkNotNull(Updater.reconcileUpdatePreferences(CheckUpdateState.Enabled, false)).join()
        assertTrue(NewUpdateAvailableDialog.isCancelled)

        Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, false)
        scriptResponse(code = 200, body = "[]")
        checkNotNull(Updater.reconcileUpdatePreferences(CheckUpdateState.Enabled, false)).join()
        verify(exactly = 2) { NetworkClientFactory.getClient() }
    }

    @Test
    fun `applying Ask or Disabled with a different channel clears the cached release without calling GitHub`() {
        Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = true)
        Updater.githubRelease = release("v8.5.0-beta")
        assertNull(Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = false))
        assertNull(Updater.githubRelease)
        assertEquals(true, CheckForUpdateDialog.isActive)
        Updater.githubRelease = release("v8.5.0")
        assertNull(Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = true))
        assertNull(Updater.githubRelease)
        assertEquals(false, CheckForUpdateDialog.isActive)
        verify(exactly = 0) { NetworkClientFactory.getClient() }
    }
    @Test
    fun `dismissing Ask only suppresses the prompt until the next mode activation`() {        Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = false)        try {            Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = false)            assertTrue(CheckForUpdateDialog.isActive)            CheckForUpdateDialog.onDismiss()            Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = false)            Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = true)            assertFalse(CheckForUpdateDialog.isActive)            Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = true)            Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = true)            assertTrue(CheckForUpdateDialog.isActive)            verify(exactly = 0) { NetworkClientFactory.getClient() }        } finally {            Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = false)        }    }    @Test    fun `changing mode invalidates a pending automatic result and preserves a manual result`() {        val automaticStarted = CountDownLatch(1)
        val manualStarted = CountDownLatch(1)
        val finishAutomatic = CountDownLatch(1)
        val finishManual = CountDownLatch(1)
        val automaticCall = mockk<Call>()
        val manualCall = mockk<Call>()
        every { httpClient.newCall(any()) } returnsMany listOf(automaticCall, manualCall)
        every { automaticCall.execute() } answers {
            automaticStarted.countDown()
            check(finishAutomatic.await(10, TimeUnit.SECONDS))
            response(200, "[]")
        }
        every { manualCall.execute() } answers {
            manualStarted.countDown()
            check(finishManual.await(10, TimeUnit.SECONDS))
            response(200, "[]")
        }
        Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = false)
        val automaticCheck = checkNotNull(Updater.reconcileUpdatePreferences(CheckUpdateState.Enabled, checkBetaUpdates = false))
        try {
            check(automaticStarted.await(10, TimeUnit.SECONDS))
            Updater.githubRelease = release("v8.5.0")
            Updater.isFetchingChangelog = true
            Updater.reconcileUpdatePreferences(CheckUpdateState.Disabled, checkBetaUpdates = false)
            assertNull(Updater.githubRelease)
            assertEquals(false, Updater.isFetchingChangelog)
            finishAutomatic.countDown()
            // Wait for both background requests to attempt to publish their results.
            runBlocking { automaticCheck.join() }
            assertEquals(false, NewUpdateAvailableDialog.isCancelled)
            val manualCheck = Updater.checkForUpdate(isForced = true, checkBetaUpdates = false)
            check(manualStarted.await(10, TimeUnit.SECONDS))
            Updater.reconcileUpdatePreferences(CheckUpdateState.Ask, checkBetaUpdates = false)
            finishManual.countDown()
            // The explicitly requested check still publishes a no-update result.
            runBlocking { manualCheck.join() }
            assertEquals(true, NewUpdateAvailableDialog.isCancelled)
        } finally {
            finishAutomatic.countDown()
            finishManual.countDown()
        }
    }

    @Test
    fun `the explicit check can run after a cancelled automatic check`() {
        NewUpdateAvailableDialog.isCancelled = true
        scriptResponse(code = 200, body = "[]")

        // The Ask dialog checks explicitly without forcing a result toast.
        runBlocking { Updater.checkForUpdate(showDialog = false).join() }

        verify(exactly = 1) { httpClient.newCall(any()) }
    }

    @Test
    fun `the notification restores the approved download and opens the normal update screen`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val initialProfile = getActiveProfile(context)
        val version = "v99.0.0-beta64"
        val downloads = checkNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
        val file = File(downloads, "nzik_updates/nzik-update-$version-test.apk")
        file.parentFile?.mkdirs()
        file.writeText("test download")
        val apk = Uri.parse("content://${context.packageName}.fileprovider/nzik_updates/${file.name}")
        mockkStatic(FileProvider::class)
        every { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) } returns apk
        val action = Intent().setData(apk)
            .putExtra(UpdateDownloadManager.INSTALL_VERSION_EXTRA, version)
        val generationField = UpdateDownloadManager::class.java.getDeclaredField("downloadGeneration")
        generationField.isAccessible = true
        val previousGeneration = generationField.getLong(UpdateDownloadManager)
        try {
            // The manager is shared across tests in the Robolectric sandbox.
            generationField.setLong(UpdateDownloadManager, 0L)
            setActiveProfile("stable-updater-test", context)
            context.preferences.edit().putBoolean(checkBetaUpdatesKey, false).commit()
            setActiveProfile("beta-updater-test", context)
            context.preferences.edit().putBoolean(checkBetaUpdatesKey, true).commit()
            setActiveProfile("stable-updater-test", context)
            assertFalse(UpdateDownloadManager.prepareNotificationDownload(context, action))
            setActiveProfile("beta-updater-test", context)
            assertTrue(UpdateDownloadManager.prepareNotificationDownload(context, action))
            assertEquals(UpdateDownloadManager.DownloadState.Completed(file.absolutePath), UpdateDownloadManager.downloadState.value)
            assertTrue(UpdateDownloadManager.hasCompletedDownloadFor(version))
            assertFalse(UpdateDownloadManager.hasCompletedDownloadFor("v99.0.0"))
            assertFalse(UpdateDownloadManager.hasCompletedDownloadFor("v99.0.0-beta65"))
            val navigation = UpdateDownloadManager.updateScreenIntent(context)
            assertEquals(MainActivity::class.java.name, navigation.component?.className)
            assertEquals(UpdateDownloadManager.OPEN_DOWNLOADED_UPDATE_ACTION, navigation.action)
            assertNull(shadowOf(context).nextStartedActivity)
        } finally {
            UpdateDownloadManager.clearCache(context)
            generationField.setLong(UpdateDownloadManager, previousGeneration)
            unmockkStatic(FileProvider::class)
            setActiveProfile(initialProfile, context)
        }
    }
    @Test
    fun `changing channels invalidates the release and ignores the previous in-flight request`() {
        val oldStarted = CountDownLatch(1)
        val newStarted = CountDownLatch(1)
        val finishOld = CountDownLatch(1)
        val finishNew = CountDownLatch(1)
        val oldCall = mockk<Call>()
        val newCall = mockk<Call>()
        every { httpClient.newCall(any()) } returnsMany listOf(oldCall, newCall)
        every { oldCall.execute() } answers {
            oldStarted.countDown()
            check(finishOld.await(10, TimeUnit.SECONDS))
            throw UnknownHostException()
        }
        every { newCall.execute() } answers {
            newStarted.countDown()
            check(finishNew.await(10, TimeUnit.SECONDS))
            response(200, "[]")
        }

        val oldCheck = Updater.checkForUpdate(isForced = true, checkBetaUpdates = true)
        try {
            check(oldStarted.await(10, TimeUnit.SECONDS))
            Updater.githubRelease = release("v8.5.0-beta")
            Updater.latestChangelog = "Beta release notes"
            NewUpdateAvailableDialog.isActive = true

            val newCheck = Updater.checkForUpdate(isForced = true, checkBetaUpdates = false, showDialog = false)
            check(newStarted.await(10, TimeUnit.SECONDS))
            assertNull(Updater.githubRelease)
            assertNull(Updater.latestChangelog)
            assertEquals(false, NewUpdateAvailableDialog.isActive)

            finishOld.countDown()
            // JUnit's synchronous test entry point waits for the updater's process-scoped job.
            runBlocking { oldCheck.join() }
            assertNull(Updater.githubRelease)
            assertEquals(false, NewUpdateAvailableDialog.isCancelled)

            finishNew.countDown()
            // The current check can now publish its no-update result.
            runBlocking { newCheck.join() }
            assertEquals(true, NewUpdateAvailableDialog.isCancelled)
        } finally {
            finishOld.countDown()
            finishNew.countDown()
        }
    }

    @Test
    fun `a failed fetch clears a previously published release`() {
        Updater.githubRelease = release("v8.5.0")
        scriptResponse(code = 404)

        // Wait for the request to finish before asserting the cleared release.

        runBlocking { Updater.checkForUpdate(isForced = true, showDialog = false).join() }
        assertNull(Updater.githubRelease)
    }

    @Test
    fun `a successful fetch publishes the release only after the asset extracted`() {
        // The test source set runs per build type — serve the asset this
        // variant's user can actually install, derived from the same pure

        // helpers the production code uses (dev variants live on the dated
        // dev channel, so they need the dated dev tag)
        val currentVersion = BuildConfig.VERSION_NAME
        val tag = if (Updater.isDevFamily(currentVersion)) "v9.0.0-dev-20260101" else "v9.0.0"
        val assets = Updater.targetBuildTypes(currentVersion, checkBetaUpdates = false)
            .map { "${BuildConfig.APP_NAME}-$it.apk" }
            .ifEmpty { listOf("${BuildConfig.APP_NAME}-${Updater.extractBuildType(currentVersion)}.apk") }
        scriptResponse(code = 200, body = releasesJson(tag, *assets.toTypedArray()))

        if (!Updater.isKnownFlavor(currentVersion)) {
            // Unrecognized flavors (e.g. debug) are targeted at the
            // non-existent "-unknown" tag — the served stable release with
            // the matching base asset is never published: a previously
            // published release is cleared and the no-update path completes
            // (isCancelled flips) with nothing republished
            Updater.githubRelease = release("v8.5.0")
            Updater.checkForUpdate(isForced = true, showDialog = false)
            awaitUntil { NewUpdateAvailableDialog.isCancelled }
            assertNull(Updater.githubRelease)
            return
        }

        Updater.checkForUpdate(isForced = true, showDialog = false)

        awaitUntil { Updater.githubRelease != null }
        assertEquals(tag, Updater.githubRelease?.tagName)
        assertEquals(assets.first(), Updater.build.name)
    }

    @Test
    fun `a release without an installable asset leaves no published release`() {
        Updater.githubRelease = release("v8.5.0")
        scriptResponse(code = 200, body = releasesJson("v9.0.0", "N-Zik-beta.apk"))

        // Wait for the request to finish before asserting the cleared release.

        runBlocking { Updater.checkForUpdate(isForced = true, showDialog = false).join() }
        assertNull(Updater.githubRelease)
    }

    /** Scripts every [OkHttpClient.newCall] to the same canned [Response] (the releases list; the changelog fetch reuses it harmlessly). */
    private fun scriptResponse(code: Int, body: String? = null) {
        val call = mockk<Call>()
        every { httpClient.newCall(any()) } returns call
        every { call.execute() } returns response(code, body)
    }

    private fun response(code: Int, body: String?): Response {
        val request = Request.Builder()
            .url("https://api.github.com/repos/N-Zik-Group/N-Zik/releases")
            .build()
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Failed")
        builder.body(ResponseBody.create("application/json".toMediaType(), body.orEmpty()))
        return builder.build()
    }

    /** A single GitHub release carrying the given APK assets. */
    private fun releasesJson(tagName: String, vararg assetNames: String): String {
        val assets = assetNames.joinToString(",") { name ->
            """{"id":1,"url":"https://api.github.com/repos/N-Zik-Group/N-Zik/releases/assets/1","name":"$name","size":1048576,"created_at":"2026-01-01T00:00:00Z","browser_download_url":"https://github.com/N-Zik-Group/N-Zik/releases/download/$tagName/$name"}"""
        }
        return """[{"id":1,"tag_name":"$tagName","name":"$tagName","body":"","prerelease":false,"assets":[$assets]}]"""
    }

    private fun release(tagName: String): GithubRelease = GithubRelease(
        id = 1u,
        tagName = tagName,
        name = tagName,
        body = "",
        builds = emptyList()
    )

    /** `checkForUpdate` is fire-and-forget on a background dispatcher — poll until the asserted terminal state is reached (or fail loudly). */
    private fun awaitUntil(timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) {
                "condition not met within ${timeoutMs} ms"
            }
            Thread.sleep(50)
        }
    }
}
