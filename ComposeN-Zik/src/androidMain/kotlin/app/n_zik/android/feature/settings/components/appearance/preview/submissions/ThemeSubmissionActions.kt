package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.cleanup.withPreviewWrites
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.accounts.github.rememberGitHubPublicationAuthorization
import app.n_zik.android.feature.settings.components.appearance.preview.archive.cacheThemeArchivePreviews
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationBlocked
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationProfileRequired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationSessionExpired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationWorkflowPermission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.notifyCreatorSubmissionSent
import app.n_zik.android.feature.settings.components.appearance.preview.creators.submitCreatorProfile

internal class ThemeSubmissionActions(
    private val context: Context,
    private val id: Long,
    private val preview: ThemeSubmissionPreviewState,
    private val discardDraft: (Set<String>) -> Unit,
    private val packageTheme: suspend () -> Pair<StoreTheme, Map<String, ByteArray>>,
    private val dismiss: () -> Unit,
) {
    suspend fun saveLocalTheme(localTheme: SavedTheme?, onLocalSaved: (SavedTheme) -> Unit) {
        try {
            val (theme, files) = packageTheme()
            withPreviewWrites {
                withContext(NzikDispatchers.DATA) {
                    cacheThemeArchivePreviews(context, theme) { files.getValue(it) }
                }
                val appearance = files.getValue(theme.appearance.path).decodeToString()
                onLocalSaved(SavedTheme(theme.title, appearance, theme, imported = true, storeOrigin = localTheme?.storeOrigin))
            }
            discardDraft(preview.currentPreviewUris())
            Toaster.s(R.string.theme_store_local_saved)
            dismiss()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not update local theme")
            Toaster.e(R.string.theme_store_local_save_failed)
        }
    }

    suspend fun submit() {
        try {
            val token = checkNotNull(GitHubAccount.tokenFor(context, id))
            val (theme, files) = packageTheme()
            val url = submitCreatorProfile(token, id, files.mapKeys { theme.directory + it.key }, theme)
            val number = url.substringAfterLast('/').toInt()
            context.getSharedPreferences("theme_creator_submissions", 0).edit().putString("$id:$number", "open").apply()
            discardDraft(preview.currentPreviewUris())
            notifyCreatorSubmissionSent(context, id, number, R.string.theme_store_theme_submitted)
            Toaster.s(R.string.theme_store_theme_submitted)
            dismiss()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (blocked: CreatorPublicationBlocked) {
            Toaster.e(blocked.publicMessage, Toast.LENGTH_LONG)
        } catch (_: CreatorPublicationProfileRequired) {
            Toaster.e(R.string.theme_store_published_creator_required)
        } catch (_: CreatorPublicationWorkflowPermission) {
            GitHubAccount.requireWorkflowAuthorization(context)
            Toaster.i(R.string.theme_store_creator_workflow_authorization)
        } catch (expired: CreatorPublicationSessionExpired) {
            GitHubAccount.clearPublicationToken(context)
            Toaster.i(R.string.theme_store_creator_session_expired)
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Theme submission failed")
            Toaster.e(R.string.theme_store_theme_submit_error)
        }
    }
}

internal class ThemeSubmissionManifest(
    val themeId: String,
    val revision: Int,
    val title: String,
    val description: String,
    val tags: ThemeSubmissionTags,
    val id: Long,
    val login: String,
    val localCreator: String?,
    val minimumVersionCode: Int?,
    val currentVersionCode: Int,
    val schemaMinimum: Int,
    val manifestSchema: Int,
    val appearance: String,
    val supported: Boolean,
) {
    suspend fun packageTheme(
        context: Context,
        catalog: ThemeStoreCatalog,
        preview: ThemeSubmissionPreviewState,
        existing: StoreTheme?,
    ): Pair<StoreTheme, Map<String, ByteArray>> = withContext(NzikDispatchers.DATA) {
        require(tags.valid)
        require(supported) { "Unsupported theme draft appearance" }
        require(currentVersionCode >= schemaMinimum) {
            "This theme requires Android version code $schemaMinimum"
        }
        val compatibility = StoreCompatibility(checkNotNull(minimumVersionCode))
        createThemeSubmissionPackage(
            context, appearance, compatibility, preview.packagedSlots, preview.previews, preview.publishedPreviews,
            existing, catalog, preview.previewLimit, preview.captionFor,
        ) { appearanceFile, gallery ->
            StoreTheme(manifestSchema, themeId, revision, title.trim(), description.trim(),
                if (login == "local") StoreAuthor(0, login) else StoreAuthor(id, login), tags.values,
                compatibility, appearanceFile, gallery,
                localCreatorName = localCreator)
        }
    }
}

internal class SubmissionCommands(
    val busy: Boolean,
    val save: () -> Unit,
    val publish: () -> Unit,
)

@Composable
internal fun rememberSubmissionCommands(
    actions: ThemeSubmissionActions,
    id: Long,
    canPublish: Boolean,
    localTheme: SavedTheme?,
    onLocalSaved: (SavedTheme) -> Unit,
    saveDraft: () -> Unit,
): SubmissionCommands {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun launchSubmission(send: Boolean) {
        busy = true
        if (send) Toaster.i(R.string.theme_store_submission_sending)
        scope.launch {
            try {
                if (send) actions.submit() else actions.saveLocalTheme(localTheme, onLocalSaved)
            } finally {
                busy = false
            }
        }
    }
    val submit = { launchSubmission(send = true) }
    val authorizePublication = rememberGitHubPublicationAuthorization(submit)
    fun publish() {
        if (!canPublish) {
            Toaster.e(R.string.theme_store_published_creator_required)
            return
        }
        saveDraft()
        if (GitHubAccount.tokenFor(context, id) != null) submit()
        else authorizePublication(id)
    }
    return SubmissionCommands(busy, { launchSubmission(send = false) }, ::publish)
}
