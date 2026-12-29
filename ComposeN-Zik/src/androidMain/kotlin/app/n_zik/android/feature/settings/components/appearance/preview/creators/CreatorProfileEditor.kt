package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.policy.currentPageNavigationEntry
import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogActionList
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.design.loading.ShimmerTransition
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.accounts.github.rememberGitHubPublicationAuthorization
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreText
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeLoadingContent
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeStoreDraftDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard

@Composable
internal fun CreatorProfileEditor(id: Long, login: String, target: ThemeStoreCreatorTarget?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val shimmer = forceLoadingShimmerPreview()
    val offline by OfflineMode.rememberEnabled()
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val prefs = remember(context) { context.getSharedPreferences("theme_creator_drafts", Context.MODE_PRIVATE) }
    val storedDraft = remember(id) { prefs.getString(id.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() } }
    val imageCleanup = rememberCreatorImageCleanup(context, id, prefs, storedDraft)
    var useDraft by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }
    if (storedDraft != null && useDraft == null) {
        ThemeStoreDraftDialog(onSaved, onDiscard = {
            prefs.edit().remove(id.toString()).apply()
            useDraft = false
        }, onContinue = { useDraft = true })
        return
    }
    val saved = storedDraft.takeIf { useDraft == true }
    var catalogLoaded by remember(catalog, id) { mutableStateOf(false) }
    var loading by remember(catalog, id) { mutableStateOf(!offline) }
    val profileState = rememberEditorProfile(
        catalog = catalog,
        id = id,
        onLoaded = { catalogLoaded = true },
        onFinished = { loading = false },
    )
    val transition = rememberShimmerTransition(loading)
    CreatorLoadingCards(transition, loading, login)
    if (loading) return
    val publicProfile by profileState
    val fields = rememberCreatorEditorFields(saved)
    SideEffect { imageCleanup?.candidates?.addAll(listOfNotNull(fields.avatar, fields.banner)) }
    val displayName = fields.name ?: publicProfile?.displayName ?: login
    val description = fields.bio ?: publicProfile?.bio.orEmpty()
    val published = publicProfile
    val hasPublicationChanges = catalogLoaded && hasCreatorPublicationChanges(
        published, login, displayName, description, fields.avatar, fields.banner,
    )
    val avatarImage by rememberCreatorAvatar(catalog, profileState, fields.avatar, id)
    val bannerImage by rememberCreatorBanner(catalog, profileState, fields.banner)
    val scope = rememberCoroutineScope()

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        scope.cropCreatorImage(context, id, imageCleanup, uri, Size(256, 256)) { fields.avatar = it }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        scope.cropCreatorImage(context, id, imageCleanup, uri, Size(1100, 500)) { fields.banner = it }
    }
    var packaging by remember { mutableStateOf(false) }
    val pullUrlState = rememberSaveable { mutableStateOf<String?>(null) }
    var confirmPublish by rememberSaveable { mutableStateOf(false) }
    var authorizedDraft by rememberSaveable(id, stateSaver = CreatorPublicationDraft.Saver) {
        mutableStateOf<CreatorPublicationDraft?>(null)
    }
    CreatorPreviewCard(
        transition = transition,
        id = id,
        login = login,
        shimmer = shimmer,
        displayName = displayName,
        description = description,
        avatar = fields.avatar,
        banner = fields.banner,
        avatarImage = avatarImage,
        bannerImage = bannerImage,
    )
    CreatorEditableCards(
        transition = transition,
        target = target,
        shimmer = shimmer,
        displayName = displayName,
        description = description,
        fields = fields,
    )
    CreatorSaveDraftCard(
        id = id,
        shimmer = shimmer,
        displayName = displayName,
        description = description,
        fields = fields,
        prefs = prefs,
        onSaved = onSaved,
    )
    CreatorPublishButton(target, shimmer, offline, packaging, displayName, hasPublicationChanges) {
        confirmPublish = true
    }
    val submit: (CreatorPublicationDraft) -> Unit = { draft ->
        packaging = true
        Toaster.i(R.string.theme_store_submission_sending)
        Toaster.i(R.string.theme_store_creator_submitting)
        scope.launch {
            try {
                submitCreatorDraft(context, catalog, profileState, id, login, draft, pullUrlState)
            } finally {
                packaging = false
            }
        }
    }
    val authorizePublication = rememberGitHubPublicationAuthorization(
        onAuthorized = {
            val draft = authorizedDraft
            authorizedDraft = null
            if (draft != null) submit(draft)
        },
        onRejected = { authorizedDraft = null },
    )
    DialogPresence(visible = confirmPublish) {
        DefaultDialog(
            title = stringResource(R.string.theme_store_creator_publish),
            onDismiss = { confirmPublish = false },
            footer = {
                ButtonRow(listOf(
                    DialogButton(stringResource(R.string.common_action_cancel), { confirmPublish = false }, danger = true),
                    DialogButton(stringResource(R.string.theme_store_creator_continue_publish), {
                        confirmPublish = false
                        val draft = CreatorPublicationDraft(displayName.trim(), description, fields.avatar, fields.banner)
                        if (GitHubAccount.tokenFor(context, id) != null) submit(draft) else {
                            authorizedDraft = draft
                            Toaster.i(R.string.theme_store_creator_authorizing)
                            authorizePublication(id)
                        }
                    }),
                ))
            },
        ) { StoreText(stringResource(R.string.theme_store_creator_publish_warning)) }
    }
    CreatorPublicationResultDialog(context, pullUrlState)
    CreatorImageChoiceDialog(fields) { isAvatar ->
        val picker = if (isAvatar) avatarPicker else bannerPicker
        picker.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
    }
}

private enum class CreatorImageChoice { Avatar, Banner }

@Composable
private fun creatorFieldColors() = InputDialog.defaultTextFieldColors().copy(
    unfocusedTextColor = colorPalette().text,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

private data class CreatorPublicationDraft(val name: String, val bio: String, val avatar: String?, val banner: String?) {
    companion object {
        val Saver = mapSaver<CreatorPublicationDraft?>(
            save = { draft ->
                draft?.let { mapOf("name" to it.name, "bio" to it.bio, "avatar" to it.avatar, "banner" to it.banner) }
                    ?: emptyMap()
            },
            restore = { values ->
                (values["name"] as? String)?.let { name ->
                    CreatorPublicationDraft(name, values["bio"] as String, values["avatar"] as String?, values["banner"] as String?)
                }
            },
        )
    }
}

@Composable
private fun rememberCreatorImageCleanup(
    context: Context,
    id: Long,
    prefs: SharedPreferences,
    storedDraft: JSONObject?,
): CreatorDraftImageCleanup? {
    val navigationEntry = currentPageNavigationEntry()
    val imageCleanup = if (navigationEntry != null) {
        viewModel<CreatorDraftImageCleanup>(viewModelStoreOwner = navigationEntry, key = "creator-images-$id")
    } else null
    SideEffect {
        val app = context.applicationContext
        imageCleanup?.onExit = { candidates ->
            val retained = creatorDraftImages(prefs.getString(id.toString(), null))
            pruneCreatorDraftImages(app.filesDir, id, candidates - retained)
        }
        imageCleanup?.candidates?.addAll(creatorDraftImages(storedDraft?.toString()))
    }
    return imageCleanup
}

@Composable
private fun rememberEditorProfile(
    catalog: ThemeStoreCatalog,
    id: Long,
    onLoaded: () -> Unit,
    onFinished: () -> Unit,
): State<CreatorProfile?> {
    return produceState<CreatorProfile?>(null, catalog, id) {
        try {
            value = catalog.creators().firstOrNull { it.githubId == id }
            onLoaded()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The editor remains available with local defaults.
        } finally {
            onFinished()
        }
    }
}

private class CreatorEditorFields(
    name: MutableState<String?>,
    bio: MutableState<String?>,
    avatar: MutableState<String?>,
    banner: MutableState<String?>,
    imageChoice: MutableState<CreatorImageChoice?>,
) {
    var name by name
    var bio by bio
    var avatar by avatar
    var banner by banner
    var imageChoice by imageChoice
}

@Composable
private fun rememberCreatorEditorFields(saved: JSONObject?): CreatorEditorFields {
    val name = rememberSaveable { mutableStateOf(saved?.optString("name")) }
    val bio = rememberSaveable { mutableStateOf(saved?.optString("bio")) }
    val avatar = rememberSaveable { mutableStateOf(saved?.optString("avatar")) }
    val banner = rememberSaveable { mutableStateOf(saved?.optString("banner")) }
    val imageChoice = rememberSaveable { mutableStateOf<CreatorImageChoice?>(null) }
    return remember(name, bio, avatar, banner, imageChoice) {
        CreatorEditorFields(name, bio, avatar, banner, imageChoice)
    }
}

@Composable
private fun CreatorEditableCards(
    transition: ShimmerTransition,
    target: ThemeStoreCreatorTarget?,
    shimmer: Boolean,
    displayName: String,
    description: String,
    fields: CreatorEditorFields,
) {
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_identity),
        modifier = creatorTargetModifier(target, ThemeStoreCreatorTarget.PublicInformation).then(transition.contentModifier()),
        icon = R.drawable.person,
        horizontalPadding = 0.dp,
        bottomSpacing = 0.dp,
        content = {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    displayName, { if (it.themeTextLength <= 60) fields.name = it }, Modifier.fillMaxWidth().storeLoadingContent(shimmer),
                    enabled = !shimmer,
                    label = { Text(stringResource(R.string.theme_store_creator_display_name)) },
                    singleLine = true, shape = uiRoundnessShape(), colors = creatorFieldColors(),
                )
                TextField(
                    description, { if (it.themeTextLength <= 280) fields.bio = it }, Modifier.fillMaxWidth().storeLoadingContent(shimmer),
                    enabled = !shimmer,
                    label = { Text(stringResource(R.string.theme_store_creator_bio)) },
                    minLines = 2, maxLines = 5, shape = uiRoundnessShape(), colors = creatorFieldColors(),
                )
            }
        },
    )
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_images),
        icon = R.drawable.folder,
        horizontalPadding = 0.dp,
        bottomSpacing = 0.dp,
        content = {
            OtherSettingsEntry(stringResource(R.string.theme_store_creator_pick_avatar), "256 × 256", R.drawable.person,
                shimmer = shimmer,
                onClick = { fields.imageChoice = CreatorImageChoice.Avatar })
            OtherSettingsEntry(stringResource(R.string.theme_store_creator_pick_banner), "1100 × 500", R.drawable.folder,
                shimmer = shimmer,
                onClick = { fields.imageChoice = CreatorImageChoice.Banner })
        },
    )
}

@Composable
private fun CreatorSaveDraftCard(
    id: Long,
    shimmer: Boolean,
    displayName: String,
    description: String,
    fields: CreatorEditorFields,
    prefs: SharedPreferences,
    onSaved: () -> Unit,
) {
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_save_draft),
        icon = R.drawable.information,
        horizontalPadding = 0.dp,
        bottomSpacing = 0.dp,
        content = {
            SettingsDescription(
                stringResource(R.string.theme_store_creator_draft),
                Modifier.storeLoadingContent(shimmer),
            )
            PageButton(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).storeLoadingContent(shimmer),
                enabled = !shimmer && displayName.isNotBlank(),
                onClick = {
                    val draft = JSONObject().put("name", displayName.trim()).put("bio", description)
                    fields.avatar?.let { draft.put("avatar", it) }
                    fields.banner?.let { draft.put("banner", it) }
                    prefs.edit().putString(id.toString(), draft.toString()).apply()
                    Toaster.s(R.string.theme_store_creator_draft_saved)
                    onSaved()
                },
            ) { Text(stringResource(R.string.theme_store_creator_save_draft)) }
        },
    )
}

@Composable
private fun CreatorPublishButton(
    target: ThemeStoreCreatorTarget?,
    shimmer: Boolean,
    offline: Boolean,
    packaging: Boolean,
    displayName: String,
    hasPublicationChanges: Boolean,
    onPublish: () -> Unit,
) {
    val authPending by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    PageButton(
        modifier = creatorTargetModifier(target, ThemeStoreCreatorTarget.PublishProfile)
            .fillMaxWidth().padding(top = 20.dp).storeLoadingContent(shimmer),
        enabled = !shimmer && !offline && !packaging && !authPending && displayName.isNotBlank() && hasPublicationChanges,
        onClick = onPublish,
    ) { Text(stringResource(R.string.theme_store_creator_publish)) }
}

private suspend fun submitCreatorDraft(
    context: Context,
    catalog: ThemeStoreCatalog,
    profileState: State<CreatorProfile?>,
    id: Long,
    login: String,
    draft: CreatorPublicationDraft,
    pullUrlState: MutableState<String?>,
) {
    val publicProfile by profileState
    var pullUrl by pullUrlState
    try {
        val message = githubContributionBlock(id)
        if (message == null) {
            val files = prepareCreatorSubmission(
                context, catalog, publicProfile, id, login,
                draft.name, draft.bio, draft.avatar, draft.banner,
            )
            val token = checkNotNull(GitHubAccount.tokenFor(context, id))
            pullUrl = submitCreatorProfile(token, id, files)
            val number = pullUrl?.substringAfterLast('/')?.toIntOrNull()
            if (number != null) {
                context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
                    .edit().putString("$id:$number", "open").apply()
                notifyCreatorSubmissionSent(context, id, number)
            }
            Toaster.s(R.string.theme_store_creator_pr_submitted)
        } else {
            GitHubAccount.disconnect(context)
            Toaster.e(message, Toast.LENGTH_LONG)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (blocked: CreatorPublicationBlocked) {
        GitHubAccount.disconnect(context)
        Toaster.e(blocked.publicMessage, Toast.LENGTH_LONG)
    } catch (_: CreatorPublicationAccountMismatch) {
        Toaster.e(R.string.theme_store_creator_publisher_account)
    } catch (_: CreatorPublicationUnchanged) {
        Toaster.i(R.string.theme_store_creator_unchanged)
    } catch (_: CreatorPublicationWorkflowPermission) {
        GitHubAccount.requireWorkflowAuthorization(context)
        Toaster.i(R.string.theme_store_creator_workflow_authorization)
    } catch (_: CreatorPublicationSessionExpired) {
        GitHubAccount.clearPublicationToken(context)
        Toaster.i(R.string.theme_store_creator_session_expired)
    } catch (error: Exception) {
        Timber.tag("CreatorProfile").w(error, "Profile submission failed")
        Toaster.e(R.string.theme_store_creator_publish_error)
    }
}

@Composable
private fun CreatorPublicationResultDialog(context: Context, pullUrlState: MutableState<String?>) {
    var pullUrl by pullUrlState
    DialogPresence(visible = pullUrl != null) {
        DialogActionList(
            title = stringResource(R.string.theme_store_creator_pr_submitted),
            onDismiss = { pullUrl = null },
            actions = listOf(DialogButton(stringResource(R.string.theme_store_creator_open_github), onClick = {
                val url = pullUrl
                pullUrl = null
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(checkNotNull(url))))
                }.onFailure { Toaster.e(R.string.theme_store_creator_publish_error) }
            })),
        )
    }
}

@Composable
private fun CreatorImageChoiceDialog(fields: CreatorEditorFields, onPick: (Boolean) -> Unit) {
    fields.imageChoice?.let { choice ->
        val isAvatar = choice == CreatorImageChoice.Avatar
        DialogPresence(visible = true) {
            DialogActionList(
                title = stringResource(if (isAvatar) R.string.theme_store_creator_pick_avatar else R.string.theme_store_creator_pick_banner),
                onDismiss = { fields.imageChoice = null },
                actions = listOf(
                    DialogButton(stringResource(R.string.theme_store_creator_select_image), onClick = {
                        fields.imageChoice = null
                        onPick(isAvatar)
                    }),
                    DialogButton(
                        stringResource(if (isAvatar) R.string.theme_store_creator_github_avatar else R.string.theme_store_creator_generated_banner),
                        onClick = {
                            fields.imageChoice = null
                            if (isAvatar) fields.avatar = "" else fields.banner = ""
                        },
                    ),
                ),
            )
        }
    }
}
