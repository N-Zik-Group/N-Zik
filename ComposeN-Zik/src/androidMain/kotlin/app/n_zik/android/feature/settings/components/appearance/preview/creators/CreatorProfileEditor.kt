package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogActionList
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.components.settings.accounts.githubContributionBlock
import app.n_zik.android.feature.settings.components.accounts.github.rememberGitHubPublicationAuthorization
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingShape
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreText
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeLoadingContent
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeStoreDraftDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.app.navigation.policy.currentPageNavigationEntry
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

@Composable
internal fun CreatorProfileEditor(id: Long, login: String, target: ThemeStoreCreatorTarget?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val shimmer = forceLoadingShimmerPreview()
    val offline by OfflineMode.rememberEnabled()
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val prefs = remember(context) { context.getSharedPreferences("theme_creator_drafts", Context.MODE_PRIVATE) }
    val storedDraft = remember(id) { prefs.getString(id.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() } }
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
    val publicProfile by produceState<CreatorProfile?>(null, catalog, id) {
        try {
            value = catalog.creators().firstOrNull { it.githubId == id }
            catalogLoaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The editor remains available with local defaults.
        } finally {
            loading = false
        }
    }
    val transition = rememberShimmerTransition(loading)
    // Release the loading cards' height as soon as the editable cards mount.
    val overlay = if (loading) Modifier else Modifier.layout { measurable, constraints ->
        val cards = measurable.measure(constraints)
        layout(cards.width, 0) { cards.place(0, 0) }
    }
    transition.Placeholder(overlay) {
        Column {
            SettingsSectionCard(
                title = stringResource(R.string.theme_store_creator_profile),
                icon = R.drawable.person,
                horizontalPadding = 0.dp,
                bottomSpacing = 0.dp,
                content = {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StoreLoadingShape(Modifier.fillMaxWidth().aspectRatio(2.2f))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Spacer(
                                Modifier.size(56.dp).clip(artistThumbnailShape()).shimmerEffect(),
                            )
                            Column(Modifier.weight(1f)) {
                                StoreLoadingLine(null, typography().m)
                                StoreLoadingLine("@$login", typography().s, width = 0.45f)
                            }
                        }
                    }
                },
            )
            SettingsSectionCard(
                title = stringResource(R.string.theme_store_creator_identity),
                icon = R.drawable.person,
                horizontalPadding = 0.dp,
                bottomSpacing = 0.dp,
                content = {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StoreLoadingShape(Modifier.fillMaxWidth().height(56.dp))
                        StoreLoadingShape(Modifier.fillMaxWidth().height(76.dp))
                    }
                },
            )
        }
    }
    if (loading) return
    var name by rememberSaveable { mutableStateOf(saved?.optString("name")) }
    var bio by rememberSaveable { mutableStateOf(saved?.optString("bio")) }
    var avatar by rememberSaveable { mutableStateOf(saved?.optString("avatar")) }
    var banner by rememberSaveable { mutableStateOf(saved?.optString("banner")) }
    SideEffect { imageCleanup?.candidates?.addAll(listOfNotNull(avatar, banner)) }
    var imageChoice by rememberSaveable { mutableStateOf<CreatorImageChoice?>(null) }
    val displayName = name ?: publicProfile?.displayName ?: login
    val description = bio ?: publicProfile?.bio.orEmpty()
    val published = publicProfile
    val hasPublicationChanges = catalogLoaded && hasCreatorPublicationChanges(
        published, login, displayName, description, avatar, banner,
    )
    val avatarImage by key(catalog, publicProfile, avatar) {
        produceState(CreatorImageResolution()) {
            val profile = publicProfile
            val model = if (avatar != null) avatar?.takeIf(String::isNotEmpty)?.let(Uri::parse)
            else profile?.let { creatorEditorImage(catalog, it, it.avatar) }
            value = CreatorImageResolution(model ?: "https://avatars.githubusercontent.com/u/$id?s=256", false)
        }
    }
    val bannerImage by key(catalog, publicProfile, banner) {
        produceState(CreatorImageResolution()) {
            val profile = publicProfile
            val model = if (banner != null) banner?.takeIf(String::isNotEmpty)?.let(Uri::parse)
            else profile?.let { creatorEditorImage(catalog, it, it.banner) }
            value = CreatorImageResolution(model, false)
        }
    }
    val scope = rememberCoroutineScope()
    fun cropImage(uri: Uri?, size: Size, onSelected: (String) -> Unit) {
        if (uri == null) return
        scope.launch {
            var staged: String? = null
            try {
                val edited = PickedImageEditor.edit(context, uri, aspectRatio = size) ?: return@launch
                val selected = edited.use {
                    withContext(NzikDispatchers.DATA) {
                        persistCreatorImage(context, id, it.file, size).also { staged = it }
                    }
                }
                imageCleanup?.candidates?.add(selected)
                onSelected(selected)
                staged = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("CreatorProfile").w(error, "Could not save cropped image")
                Toaster.e(R.string.theme_store_creator_image_error)
            } finally {
                staged?.let { discarded ->
                    withContext(NonCancellable + NzikDispatchers.DATA) {
                        pruneCreatorDraftImages(context.filesDir, id, setOf(discarded))
                    }
                }
            }
        }
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        cropImage(uri, Size(256, 256)) { avatar = it }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        cropImage(uri, Size(1100, 500)) { banner = it }
    }
    var packaging by remember { mutableStateOf(false) }
    var pullUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmPublish by rememberSaveable { mutableStateOf(false) }
    var authorizedDraft by rememberSaveable(id, stateSaver = CreatorPublicationDraft.Saver) {
        mutableStateOf<CreatorPublicationDraft?>(null)
    }
    SettingsSectionCard(
        modifier = transition.contentModifier(),
        title = stringResource(R.string.theme_store_creator_profile),
        icon = R.drawable.person,
        horizontalPadding = 0.dp,
        bottomSpacing = 0.dp,
        content = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(2.2f).clip(uiRoundnessShape())) {
                    val custom = bannerImage.model
                    if (shimmer) {
                        StoreLoadingShape(Modifier.matchParentSize())
                    } else if (custom == null && !bannerImage.isResolving) {
                        CreatorDemoBanner(id)
                    } else {
                        ImageCacheFactory.LocalAsyncImage(
                            model = custom,
                            contentDescription = null,
                            modifier = Modifier.matchParentSize(),
                            contentScale = ContentScale.Crop,
                            mediaArtwork = false,
                            fallback = null, shape = null, isResolvingModel = bannerImage.isResolving,
                            loadIdentity = listOf("creator-editor-banner", id, banner),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(56.dp).clip(artistThumbnailShape())) {
                        if (shimmer) StoreLoadingShape(Modifier.matchParentSize())
                        else ImageCacheFactory.LocalAsyncImage(
                            model = avatarImage.model,
                            contentDescription = null,
                            modifier = Modifier.matchParentSize(),
                            contentScale = ContentScale.Crop,
                            mediaArtwork = false,
                            shape = null, isResolvingModel = avatarImage.isResolving,
                            loadIdentity = listOf("creator-editor-avatar", id, avatar),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        if (shimmer) {
                            StoreLoadingLine(displayName, typography().m)
                            StoreLoadingLine("@$login", typography().s)
                        } else {
                            StoreText(displayName, style = typography().m)
                            StoreText("@$login", secondary = true)
                        }
                    }
                }
                if (description.isNotBlank()) {
                    if (shimmer) StoreLoadingLine(description, typography().s)
                    else StoreText(description, secondary = true)
                }
            }
        },
    )
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_identity),
        modifier = creatorTargetModifier(target, ThemeStoreCreatorTarget.PublicInformation).then(transition.contentModifier()),
        icon = R.drawable.person,
        horizontalPadding = 0.dp,
        bottomSpacing = 0.dp,
        content = {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    displayName, { if (it.themeTextLength <= 60) name = it }, Modifier.fillMaxWidth().storeLoadingContent(shimmer),
                    enabled = !shimmer,
                    label = { Text(stringResource(R.string.theme_store_creator_display_name)) },
                    singleLine = true, shape = uiRoundnessShape(), colors = creatorFieldColors(),
                )
                TextField(
                    description, { if (it.themeTextLength <= 280) bio = it }, Modifier.fillMaxWidth().storeLoadingContent(shimmer),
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
                onClick = { imageChoice = CreatorImageChoice.Avatar })
            OtherSettingsEntry(stringResource(R.string.theme_store_creator_pick_banner), "1100 × 500", R.drawable.folder,
                shimmer = shimmer,
                onClick = { imageChoice = CreatorImageChoice.Banner })
        },
    )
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
                    avatar?.let { draft.put("avatar", it) }
                    banner?.let { draft.put("banner", it) }
                    prefs.edit().putString(id.toString(), draft.toString()).apply()
                    Toaster.s(R.string.theme_store_creator_draft_saved)
                    onSaved()
                },
            ) { Text(stringResource(R.string.theme_store_creator_save_draft)) }
        },
    )
    val authPending by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    PageButton(
        modifier = creatorTargetModifier(target, ThemeStoreCreatorTarget.PublishProfile)
            .fillMaxWidth().padding(top = 20.dp).storeLoadingContent(shimmer),
        enabled = !shimmer && !offline && !packaging && !authPending && displayName.isNotBlank() && hasPublicationChanges,
        onClick = { confirmPublish = true },
    ) { Text(stringResource(R.string.theme_store_creator_publish)) }
    val submit: (CreatorPublicationDraft) -> Unit = { draft ->
        packaging = true
        Toaster.i(R.string.theme_store_submission_sending)
        Toaster.i(R.string.theme_store_creator_submitting)
        scope.launch {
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
                        val draft = CreatorPublicationDraft(displayName.trim(), description, avatar, banner)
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
    imageChoice?.let { choice ->
        val isAvatar = choice == CreatorImageChoice.Avatar
        DialogPresence(visible = true) {
            DialogActionList(
                title = stringResource(if (isAvatar) R.string.theme_store_creator_pick_avatar else R.string.theme_store_creator_pick_banner),
                onDismiss = { imageChoice = null },
                actions = listOf(
                    DialogButton(stringResource(R.string.theme_store_creator_select_image), onClick = {
                        imageChoice = null
                        val picker = if (isAvatar) avatarPicker else bannerPicker
                        picker.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
                    }),
                    DialogButton(
                        stringResource(if (isAvatar) R.string.theme_store_creator_github_avatar else R.string.theme_store_creator_generated_banner),
                        onClick = {
                            imageChoice = null
                            if (isAvatar) avatar = "" else banner = ""
                        },
                    ),
                ),
            )
        }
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
