package app.n_zik.android.playback.utils

import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.utils.NZikRadioResponseFixtures.stubRadioFetch

internal fun NZikRadioTest.startWithAutoFillAndDiscovery() {
    setupState(autoFillEnabled = true, discoverEnabled = true)
    // Run the fetch through the deterministic harness (no real Innertube network job on the
    // IO pool) with a successful fetch, so no stray empty-fetch error toast fires and the
    // case stays focused on the start toast it asserts.
    setupFetchHarness()
    stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

    nZikRadio.startRadio(createMediaItem(), isExplicit = true)

    verify { Toaster.i(R.string.radio_discover_started_message) }
    assertTrue(nZikRadio.isRadioActive)
}

internal fun NZikRadioTest.startWithAutoFillAndClassic() {
    setupState(autoFillEnabled = true, discoverEnabled = false)
    setupFetchHarness()
    stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

    nZikRadio.startRadio(createMediaItem(), isExplicit = true)

    verify { Toaster.i(R.string.radio_classic_started_message) }
}

internal fun NZikRadioTest.startWithDiscoveryWithoutAutoFill() {
    setupState(autoFillEnabled = false, discoverEnabled = true)
    setupFetchHarness()
    stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

    nZikRadio.startRadio(createMediaItem(), isExplicit = true)

    verify { Toaster.i(R.string.radio_discover_started_message) }
}

internal fun NZikRadioTest.startClassicWithoutAutoFill() {
    setupState(autoFillEnabled = false, discoverEnabled = false)
    setupFetchHarness()
    stubRadioFetch("test_id", "PL_880_matrix", listOf("r1", "r2"))

    nZikRadio.startRadio(createMediaItem(), isExplicit = true)

    verify { Toaster.i(R.string.radio_classic_started_message) }
}
