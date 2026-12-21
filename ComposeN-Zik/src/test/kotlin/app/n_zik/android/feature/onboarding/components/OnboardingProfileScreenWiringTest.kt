package app.n_zik.android.feature.onboarding.components

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.content.edit
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.profileAvatarFile
import app.n_zik.android.data.profiles.preferences.profileDisplayNameKey
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.data.settings.faceAvatarSourceKey
import app.n_zik.android.data.settings.faceNameSourceKey
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
internal class OnboardingProfileScreenWiringTest : OnboardingProfileScreenWiringTestBase() {
    @Test
    fun localSourcesAreSelectedAndDisconnectedAccountsAreDisabled() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        composeRule.onAllNodes(
            hasText(context.getString(R.string.profile_name_source_local)) and isSelected()
        ).assertCountEquals(2)
        composeRule.onAllNodes(
            hasText(context.getString(R.string.profile_display_name_source_youtube)) and isNotEnabled()
        ).assertCountEquals(2)
    }

    @Test
    fun accountSourceLabelsStayOnOneLineWithLargeText() {
        mockSecurePrefs("")
        showScreen(fontScale = 2f)
        waitForLockState(6)
        val labels = composeRule.onAllNodesWithText(
            context.getString(R.string.profile_display_name_source_youtube),
            useUnmergedTree = true,
        )
        labels.assertCountEquals(2)
        for (index in 0..1) {
            val layouts = mutableListOf<TextLayoutResult>()
            labels[index].performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                it(layouts)
            }
            assertEquals(1, layouts.single().lineCount)
        }
    }
    @Test
    fun glassPhotoRemovalDeletesTheLocalAvatar() {
        mockSecurePrefs("")
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val settings = GlassSettings(enabled = true, quality = GlassQuality.Performance)
        assertTrue(settings.usesGlassMaterial(GlassArea.ActionButtons))
        val avatar = profileAvatarFile(context, DEFAULT_PROFILE_ID)
        avatar.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        avatar.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
        bitmap.recycle()

        try {
            showScreen(settings)
            // Check the screen action wiring; Glass button pointer handling has dedicated tests.
            composeRule.onNodeWithContentDescription(context.getString(R.string.profile_photo_remove))
                .performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitUntil(10_000) { !avatar.exists() }
            val noPhoto = context.getString(R.string.settings_current_value, context.getString(R.string.profile_photo_not_set))
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText(noPhoto).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithContentDescription(context.getString(R.string.profile_photo_remove))
                .assertDoesNotExist()
        } finally {
            avatar.delete()
        }
    }

    @Test
    fun continuingWithANewNameWritesTheBaseDisplayNameIntoTheProfileStore() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        val nameNodes = composeRule.onAllNodesWithText(context.getString(R.string.profile_base_name))
        nameNodes.assertCountEquals(2)
        nameNodes[1].performTextReplacement("Moi")
        // The Continue button sits below the fold of the test window: scroll it into
        // view first, then click (performClick hit-tests, so an off-screen node is a no-op)
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // The face chain's store: the base clone is renamed through the profile store
        assertEquals(
            "Moi",
            profileStore.getString(profileDisplayNameKey("default"), null)
        )
        // No face source was changed: the default "profil" needs no write (name AND
        // avatar source)
        assertEquals(null, plainPrefs.getString(faceNameSourceKey, null))
        assertEquals(null, plainPrefs.getString(faceAvatarSourceKey, null))
        // The legacy keys are dead: nothing was written to the old store
        assertFalse(legacyStore.contains("username"))
        assertFalse(legacyStore.contains("display_name_source"))
        assertTrue(completed)
    }

    @Test
    fun keepingTheResolvedNameStoresNoCustomName() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // No-op rule: the resolved base name is not stored as a custom name, and
        // the default "profil" face sources need no write either
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertEquals(null, plainPrefs.getString(faceNameSourceKey, null))
        assertEquals(null, plainPrefs.getString(faceAvatarSourceKey, null))
        assertTrue(completed)
    }

    @Test
    fun aLoggedInYouTubeSourceWritesTheFaceNameSource() {
        // A cookie restored by the import: the YouTube source is unlocked
        mockSecurePrefs("SID=abc; SAPISID=secret")
        showScreen()
        waitForLockState(4)

        // The name section's YouTube row (the avatar section's row is the
        // second one in document order)
        val ytRows = composeRule.onAllNodesWithText(context.getString(R.string.profile_display_name_source_youtube))
        ytRows.assertCountEquals(2)
        ytRows[0].performScrollTo().performClick()
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // The face chain consumes the onboarding write: the face name comes from
        // the YouTube account from the next launch
        assertEquals("youtube", plainPrefs.getString(faceNameSourceKey, null))
        // The name was left as-is: no custom name is stored, and the avatar
        // source was left as-is too
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertEquals(null, plainPrefs.getString(faceAvatarSourceKey, null))
        assertTrue(completed)
    }

    @Test
    fun aLoggedInYouTubeAvatarSourceWritesTheFaceAvatarSource() {
        // A cookie restored by the import: the YouTube source is unlocked
        mockSecurePrefs("SID=abc; SAPISID=secret")
        showScreen()
        waitForLockState(4)

        // The avatar section's YouTube row (the name section's row is the
        // first one in document order, so the avatar one is last)
        val ytRows = composeRule.onAllNodesWithText(context.getString(R.string.profile_display_name_source_youtube))
        ytRows.assertCountEquals(2)
        ytRows[1].performScrollTo().performClick()
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // The face chain consumes the onboarding write: the face avatar comes
        // from the YouTube account from the next launch
        assertEquals("youtube", plainPrefs.getString(faceAvatarSourceKey, null))
        // The name source was left as-is: no write (the name either)
        assertEquals(null, plainPrefs.getString(faceNameSourceKey, null))
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertTrue(completed)
    }

    @Test
    fun anInvalidNameShowsTheErrorAndStaysOnTheStep() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        val nameNodes = composeRule.onAllNodesWithText(context.getString(R.string.profile_base_name))
        nameNodes.assertCountEquals(2)
        nameNodes[1].performTextReplacement("Bad/Name")
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.profile_name_invalid_or_taken))
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertFalse(completed)
    }

    @Test
    fun aClearedNameFieldIsANoOp() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        // Clearing the field keeps the resolved name: the preview renders the
        // resolved face for a blank field, so continuing is a no-op, not an error
        val nameNodes = composeRule.onAllNodesWithText(context.getString(R.string.profile_base_name))
        nameNodes.assertCountEquals(2)
        nameNodes[1].performTextReplacement("")
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertTrue(
            composeRule
                .onAllNodesWithText(context.getString(R.string.profile_name_invalid_or_taken))
                .fetchSemanticsNodes()
                .isEmpty()
        )
        assertTrue(completed)
    }

    @Test
    fun aCaseVariantOfTheResolvedNameIsAccepted() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        // The base's own resolved name in another case is accepted like the rename
        // flows accept it (the name being edited is excluded from the taken set)
        val base = context.getString(R.string.profile_base_name)
        val nameNodes = composeRule.onAllNodesWithText(base)
        nameNodes.assertCountEquals(2)
        nameNodes[1].performTextReplacement(base.lowercase())
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(base.lowercase(), profileStore.getString(profileDisplayNameKey("default"), null))
        assertTrue(completed)
    }

    @Test
    fun anAlreadyTakenNameShowsTheErrorAndStaysOnTheStep() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        // "default" is reserved (the base profile ID): a fresh install's taken set
        // carries it, so it is rejected even though it is file-name safe
        val nameNodes = composeRule.onAllNodesWithText(context.getString(R.string.profile_base_name))
        nameNodes.assertCountEquals(2)
        nameNodes[1].performTextReplacement("default")
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.profile_name_invalid_or_taken))
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertFalse(completed)
    }

    @Test
    fun aLockedSourceRowCannotBeSelected() {
        mockSecurePrefs("")
        showScreen()
        waitForLockState(6)

        // No account connected: the account rows are faded and unclickable - the
        // click is a no-op, the source stays on the default "profil" (no write)
        val ytRows = composeRule.onAllNodesWithText(context.getString(R.string.profile_display_name_source_youtube))
        ytRows.assertCountEquals(2)
        ytRows[0].performScrollTo().performClick()
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_profile_continue))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(null, plainPrefs.getString(faceNameSourceKey, null))
        assertEquals(null, plainPrefs.getString(faceAvatarSourceKey, null))
        assertTrue(completed)
    }

    @Test
    fun aRestoredBaseNameAutoAdvancesWithoutInteraction() {
        mockSecurePrefs("")
        // The import restored a custom base name: the identity is settled, the
        // step advances on its own
        profileStore.edit { putString(profileDisplayNameKey("default"), "Restored") }
        showScreen()
        composeRule.waitForIdle()

        assertTrue(completed)
        // The restored name is kept as-is, never silently overwritten
        assertEquals("Restored", profileStore.getString(profileDisplayNameKey("default"), null))
    }

    @Test
    fun restoredProfilesAutoAdvanceWithoutInteraction() {
        mockSecurePrefs("")
        context.writeProfileEntries(listOf("work" to ""))
        showScreen()
        composeRule.waitForIdle()

        assertTrue(completed)
        // The auto-advance writes nothing
        assertEquals(null, profileStore.getString(profileDisplayNameKey("default"), null))
        assertEquals(null, plainPrefs.getString(faceNameSourceKey, null))
    }
}
