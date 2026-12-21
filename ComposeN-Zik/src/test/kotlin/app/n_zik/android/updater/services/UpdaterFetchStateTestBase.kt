package app.n_zik.android.updater.services

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Before

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.components.dialog.updater.NewUpdateAvailableDialog
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.updater.models.GithubRelease

internal abstract class UpdaterFetchStateTestBase {
    protected lateinit var httpClient: OkHttpClient

    @Before
    fun setUp() {
        // Service-locator stub - the repo convention (MediaItemUtilsTest):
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

    /** Scripts every [OkHttpClient.newCall] to the same canned [Response] (the releases list; the changelog fetch reuses it harmlessly). */
    protected fun scriptResponse(code: Int, body: String? = null) {
        val call = mockk<Call>()
        every { httpClient.newCall(any()) } returns call
        every { call.execute() } returns response(code, body)
    }

    protected fun response(code: Int, body: String?): Response {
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
    protected fun releasesJson(tagName: String, vararg assetNames: String): String {
        val assets = assetNames.joinToString(",") { name ->
            """{"id":1,"url":"https://api.github.com/repos/N-Zik-Group/N-Zik/releases/assets/1","name":"$name","size":1048576,"created_at":"2026-01-01T00:00:00Z","browser_download_url":"https://github.com/N-Zik-Group/N-Zik/releases/download/$tagName/$name"}"""
        }
        return """[{"id":1,"tag_name":"$tagName","name":"$tagName","body":"","prerelease":false,"assets":[$assets]}]"""
    }

    protected fun release(tagName: String): GithubRelease = GithubRelease(
        id = 1u,
        tagName = tagName,
        name = tagName,
        body = "",
        builds = emptyList()
    )

    /** `checkForUpdate` is fire-and-forget on a background dispatcher - poll until the asserted terminal state is reached (or fail loudly). */
    protected fun awaitUntil(timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) {
                "condition not met within ${timeoutMs} ms"
            }
            Thread.sleep(50)
        }
    }
}
