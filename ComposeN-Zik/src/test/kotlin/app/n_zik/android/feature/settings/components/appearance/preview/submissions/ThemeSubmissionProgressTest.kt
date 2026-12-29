package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSubmissionProgressTest {
    @Test
    fun firstStepOnlyNeedsValidInformation() {
        assertTrue(allowed(step = 0, withinLimit = false, complete = false, canSubmit = false))
        assertFalse(allowed(step = 0, valid = false))
    }

    @Test
    fun localPreviewMayBeIncompleteButMayNotBeImportingOrOverTheLimit() {
        assertTrue(allowed(step = 1, local = true, complete = false))
        assertFalse(allowed(step = 1, local = true, importing = true))
        assertFalse(allowed(step = 1, local = true, withinLimit = false))
        assertFalse(allowed(step = 1, complete = false))
        assertTrue(allowed(step = 1, canSubmit = false))
    }

    @Test
    fun onlyPublicationRequiresAuthorizationAndRights() {
        assertFalse(allowed(step = 2, canSubmit = false))
        assertTrue(allowed(step = 2, local = true, canSubmit = false))
        assertTrue(allowed(step = 2))
        assertFalse(allowed(step = 2, busy = true))
        assertFalse(allowed(step = 2, local = true, valid = false))
        assertFalse(allowed(step = 2, withinLimit = false))
    }

    private fun allowed(
        step: Int,
        valid: Boolean = true,
        local: Boolean = false,
        busy: Boolean = false,
        importing: Boolean = false,
        complete: Boolean = true,
        withinLimit: Boolean = true,
        canSubmit: Boolean = true,
    ) = themeSubmissionCanContinue(step, valid, local, busy, importing, complete, withinLimit, canSubmit)
}
