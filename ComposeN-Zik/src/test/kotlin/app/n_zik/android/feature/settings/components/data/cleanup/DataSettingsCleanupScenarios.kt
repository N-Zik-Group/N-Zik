package app.n_zik.android.feature.settings.components.data.cleanup

import java.io.File
import java.nio.file.Files
import java.util.UUID
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import app.n_zik.android.R
import app.n_zik.android.core.debug.diagnosticFileMutationLock
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.data.profiles.cleanup.captureFiles
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.feature.settings.components.data.space.ProfileStorageUsage

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class DataSettingsCleanupScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val appearance: Appearance,
) {

    private fun withDiagnosticIdentity(log: File, exercise: () -> Unit) {
        if (File.separatorChar != '\\') return exercise()

        // Windows fileKey() is null. A second name tracks the original file across appends and replacements.
        val reference = Files.createLink(context.filesDir.resolve(UUID.randomUUID().toString()).toPath(), log.toPath())
        try {
            mockkStatic(::captureFiles)
            try {
                every { captureFiles(any(), any(), CleanupAction.DIAGNOSTIC_LOGS, any(), any()) } answers {
                    callOriginal()?.map { root ->
                        root.copy(files = root.files.map { file ->
                            val path = root.directory.resolve(file.name)
                            if (path != log) file else file.copy(inode = if (Files.isSameFile(reference, path.toPath())) 1L else 2L)
                        })
                    }
                }
                exercise()
            } finally {
                unmockkStatic(::captureFiles)
            }
        } finally {
            Files.deleteIfExists(reference)
        }
    }

    private fun openCleanupReview(option: Int) {
        composeRule.onNodeWithTag("data.storage.cleanup.all").performScrollTo().performClick()
        val selection = context.getString(option)
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasText(selection)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(selection).performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithText(context.getString(R.string.storage_cleanup_review_selection))
            .assertIsEnabled().performClick()
    }

    fun `confirming populated active diagnostics removes only the selected logs`() {
        val owner = checkNotNull(profileStorageIdentity(context, "default"))
        val profile = ProfileStorageUsage(owner, "Main", emptyMap())
        val logs = context.filesDir.resolve("profiles/${owner.id}/diagnostics").apply { mkdirs() }
        val confirmedLog = logs.resolve("N-Zik_log.txt").apply { writeText("original diagnostics") }
        val protectedLog = context.filesDir.resolve("N-Zik_log.txt").apply { writeText("historical diagnostics") }
        val beforeCleanup = storageCleanupRevision.value
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCleanup(listOf(profile), profile)
                }
            }
        }

        try {
            withDiagnosticIdentity(confirmedLog) {
                openCleanupReview(R.string.storage_cleanup_option_diagnostic_logs)
                composeRule.waitUntil(10_000) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    composeRule.onAllNodes(hasTestTag("data.storage.cleanup.confirmation")).fetchSemanticsNodes().isNotEmpty()
                }
                confirmedLog.appendText("\nlog written while confirming")
                composeRule.onNodeWithText(context.getString(R.string.common_action_clear)).assertIsEnabled().performClick()
                composeRule.waitUntil(10_000) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    storageCleanupRevision.value == beforeCleanup + 1
                }
                assertFalse(confirmedLog.exists())
                assertEquals("historical diagnostics", protectedLog.readText())
            }
        } finally {
            confirmedLog.delete()
            protectedLog.delete()
        }
    }

    fun `cleanup keeps empty actions usable and confirms a zero byte temporary by scope`() {
        val profile = ProfileStorageUsage(checkNotNull(profileStorageIdentity(context, "default")), "Main", emptyMap())
        val selected = mutableStateOf<ProfileStorageUsage?>(profile)
        val beforeCleanup = storageCleanupRevision.value
        val cover = coversDir(context, "default").apply { mkdirs() }.resolve("cover.jpg").apply { writeText("cover") }
        val unknown = context.cacheDir.resolve("export.tmp").apply { writeText("export") }
        val editor = ScopedTemporaryFiles.directory(context, ScopedTemporaryFiles.IMAGE_EDITOR, profile.identity)
            .resolve(UUID.randomUUID().toString()).apply { mkdirs() }
        val temporary = editor.resolve("input.jpg").apply { check(createNewFile()) }
        val fixture = checkNotNull(captureFiles(context, profile.identity, CleanupAction.TEMPORARY_FILES))
        assertTrue("The temporary fixture must be captured before exercising the dialog", fixture.any { root ->
            root.files.any { it.name == editor.name }
        })
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DataStorageCleanup(listOf(profile), selected.value)
                }
            }
        }

        try {
            openCleanupReview(R.string.storage_cleanup_option_network_cache)
            val noFiles = context.getString(R.string.storage_cleanup_no_files)
            composeRule.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(hasText(noFiles, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText(context.getString(R.string.common_action_clear)).assertDoesNotExist()
            composeRule.onNodeWithText(context.getString(R.string.common_action_close)).performClick()
            composeRule.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
            }
            assertEquals(beforeCleanup, storageCleanupRevision.value)
            assertTrue(temporary.exists())
            assertEquals(0L, temporary.length())

            fun assertConfirmation(scope: String, verifiedProfiles: List<String> = emptyList()) {
                openCleanupReview(R.string.storage_cleanup_option_temporary_files)
                val bodyTag = "data.storage.cleanup.confirmation"
                composeRule.waitUntil(10_000) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    composeRule.onAllNodes(hasTestTag(bodyTag)).fetchSemanticsNodes().isNotEmpty()
                }
                val body = composeRule.onNodeWithTag(bodyTag).fetchSemanticsNode().config[SemanticsProperties.Text]
                    .single().text
                val description = context.getString(R.string.storage_cleanup_selected_confirmation)
                val files = context.getString(R.string.storage_cleanup_option_temporary_files)
                val profiles = verifiedProfiles.joinToString("\n", prefix = "\n").takeIf { verifiedProfiles.isNotEmpty() }.orEmpty()
                assertEquals(context.getString(R.string.storage_cleanup_dialog_scope, scope, description) + profiles + "\n\n" + files, body)
                composeRule.onNodeWithText(context.getString(R.string.common_action_clear)).assertIsEnabled()
            }

            assertConfirmation("Main")
            composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
            composeRule.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
            }
            assertTrue(temporary.exists())

            composeRule.runOnIdle { selected.value = null }
            assertConfirmation(context.getString(R.string.storage_cleanup_all_profiles), listOf("Main"))
            composeRule.onNodeWithText(context.getString(R.string.common_action_clear)).performClick()
            composeRule.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                storageCleanupRevision.value == beforeCleanup + 1
            }
            assertFalse(temporary.exists())
            assertEquals("cover", cover.readText())
            assertEquals("export", unknown.readText())
        } finally {
            temporary.delete()
            editor.delete()
            cover.delete()
            unknown.delete()
        }
    }

    fun `an incomplete cleanup is reported once after the storage screen is recreated`() {
        val owner = checkNotNull(profileStorageIdentity(context, "default"))
        val profile = ProfileStorageUsage(owner, "Main", emptyMap())
        val logs = context.filesDir.resolve("profiles/${owner.id}/diagnostics").apply { mkdirs() }
        val log = logs.resolve("N-Zik_log.txt").apply { writeText("confirmed") }
        val original = logs.resolve("original.txt")
        val visible = mutableStateOf(true)
        val beforeCleanup = storageCleanupRevision.value
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (visible.value) DataStorageCleanup(listOf(profile), profile)
                }
            }
        }

        try {
            withDiagnosticIdentity(log) {
                openCleanupReview(R.string.storage_cleanup_option_diagnostic_logs)
                composeRule.waitUntil(10_000) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    composeRule.onAllNodes(hasTestTag("data.storage.cleanup.confirmation")).fetchSemanticsNodes().isNotEmpty()
                }
                synchronized(diagnosticFileMutationLock) {
                    check(log.renameTo(original))
                    log.writeText("replacement")
                    composeRule.onNodeWithText(context.getString(R.string.common_action_clear)).performClick()
                    composeRule.runOnIdle { visible.value = false }
                    composeRule.onNodeWithTag("data.storage.cleanup.all").assertDoesNotExist()
                }
                composeRule.waitUntil(10_000) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    storageCleanupRevision.value == beforeCleanup + 1
                }
                assertEquals("replacement", log.readText())
                composeRule.runOnIdle { visible.value = true }
                val result = context.getString(R.string.storage_cleanup_result_counts, 0, 1, 0)
                composeRule.waitUntil(10_000) {
                    composeRule.onAllNodes(hasText(result)).fetchSemanticsNodes().isNotEmpty()
                }
                val detail = context.getString(
                    R.string.storage_cleanup_target_detail,
                    profile.label,
                    context.getString(R.string.storage_cleanup_option_diagnostic_logs),
                    context.getString(R.string.storage_cleanup_unverified),
                )
                composeRule.onNodeWithText(detail).assertExists()
                composeRule.onNodeWithText(context.getString(R.string.common_action_close)).performClick()
                composeRule.runOnIdle { visible.value = false }
                composeRule.onNodeWithTag("data.storage.cleanup.all").assertDoesNotExist()
                composeRule.runOnIdle { visible.value = true }
                composeRule.onNodeWithText(result).assertDoesNotExist()
            }
        } finally {
            original.delete()
            log.delete()
        }
    }
}
