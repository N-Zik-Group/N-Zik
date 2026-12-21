package app.n_zik.android.feature.settings.components.network

import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.Runs
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class DownloadQualityRefreshFeedbackTest {
    @BeforeEach
    fun setUp() {
        mockkObject(Toaster)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(Toaster)
    }

    @Test
    fun `all requests submitted shows success with the count`() {
        every { Toaster.s(R.string.downloads_refresh_quality_submitted, formatArgs = arrayOf(2)) } just Runs

        showQualityRefreshFeedback(submitted = 2, requested = 2)

        verify(exactly = 1) { Toaster.s(R.string.downloads_refresh_quality_submitted, formatArgs = arrayOf(2)) }
    }

    @Test
    fun `partial submission shows a warning with both counts`() {
        every { Toaster.w(R.string.downloads_refresh_quality_partial, 1, 2) } just Runs

        showQualityRefreshFeedback(submitted = 1, requested = 2)

        verify(exactly = 1) { Toaster.w(R.string.downloads_refresh_quality_partial, 1, 2) }
    }

    @Test
    fun `no requests submitted shows failure`() {
        every { Toaster.e(R.string.downloads_failed) } just Runs

        showQualityRefreshFeedback(submitted = 0, requested = 2)

        verify(exactly = 1) { Toaster.e(R.string.downloads_failed) }
    }
}
