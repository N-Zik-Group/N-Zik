package app.n_zik.android.feature.settings.components.accounts

import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardRowOutset
import app.n_zik.android.feature.settings.components.common.controls.settingsCardRowHorizontalPadding
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.profiles.screen.ProfileCardAvatar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog
import app.n_zik.android.design.glass.controls.PageIconButton
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.image.ProfilePhotoWriteQueue
import app.n_zik.android.design.image.keepsOriginalArtwork
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.profiles.screen.AccountLoginState
import app.n_zik.android.feature.profiles.screen.faceSourceIcon
import app.n_zik.android.feature.profiles.screen.faceSourceLabel
import app.n_zik.android.feature.profiles.screen.loadAccountLoginState
import app.n_zik.android.feature.profiles.screen.loadProfileFace
import app.n_zik.android.feature.profiles.screen.profileAvatarSource
import app.n_zik.android.feature.profiles.screen.profileFaceUpdateTrigger
import app.n_zik.android.feature.profiles.screen.removeProfileAvatarFile
import app.n_zik.android.feature.profiles.screen.saveProfileAvatarFromUri
import app.n_zik.android.core.notifications.renameProfileChannels
import app.n_zik.android.data.profiles.ProfileNameChange
import app.n_zik.android.data.profiles.ProfileRegistry
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.shortcuts.registerAppShortcuts
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_DISCORD
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_LASTFM
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_PROFILE
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_YOUTUBE
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.faceAvatarSource
import app.n_zik.android.data.settings.faceNameSource
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.helpers.ui.medium
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.settings.saveFaceAvatarSource
import app.n_zik.android.data.settings.saveFaceNameSource

private data class ProfileFaceCardData(
    val account: AccountLoginState,
    val profileName: String,
    val face: ProfileFace?,
    val owner: ProfileStorageIdentity?,
)

/** The active profile's face preview and identity settings at the top of Accounts. */
@Composable
fun ProfileFaceCard(
    modifier: Modifier = Modifier,
    onOpenProfiles: (() -> Unit)? = null
) {
    SettingsSectionCard(
        title = stringResource(R.string.profile_face),
        icon = R.drawable.person,
        showDescription = true,
        description = stringResource(R.string.profile_face_description),
        modifier = modifier,
        content = {
            val context = LocalContext.current
            val app = context.applicationContext
            val palette = colorPalette()
            val defaultName = stringResource(R.string.profile_base_name)
            val activeId = remember { getActiveProfile(app) }

            // The stored face sources; the states mirror the saved values and key the
            // face re-resolution (a pick re-reads the prefs through [loadProfileFace]).
            var nameSource by remember { mutableStateOf(app.faceNameSource) }
            var avatarSource by remember { mutableStateOf(app.faceAvatarSource) }
            var faceVersion by remember { mutableStateOf(0) }
            var photoVersion by remember { mutableStateOf(0) }

            var account by remember { mutableStateOf<AccountLoginState?>(null) }
            var profileName by remember { mutableStateOf(defaultName) }
            var face by remember { mutableStateOf<ProfileFace?>(null) }
            var owner by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
            LaunchedEffect(activeId, nameSource, avatarSource, faceVersion, photoVersion, profileFaceUpdateTrigger) {
                val loaded = withContext(NzikDispatchers.DATA) {
                    ProfileFaceCardData(
                        account = loadAccountLoginState(app, activeId),
                        profileName = resolveProfileDisplayName(activeId, app.profileDisplayName(activeId), defaultName),
                        face = runCatching { loadProfileFace(app, activeId, defaultName) }.getOrNull(),
                        owner = runCatching { profileStorageIdentity(app, activeId) }
                            .onFailure { Timber.tag("ProfileFace").w(it, "Could not load the profile identity") }
                            .getOrNull(),
                    )
                }
                account = loaded.account
                profileName = loaded.profileName
                face = loaded.face
                owner = loaded.owner
            }
            val lockedSources = remember(account) {
                val acc = account
                buildSet {
                    if (acc == null || !acc.youtube) add(FACE_SOURCE_YOUTUBE)
                    if (acc == null || !acc.discord) add(FACE_SOURCE_DISCORD)
                    if (acc == null || !acc.lastfm) add(FACE_SOURCE_LASTFM)
                }
            }
            val hasPhoto = remember(photoVersion) { app.profileAvatarSource(activeId) != null }
            val shownFace = face ?: ProfileFace(profileName, FaceAvatar.Initials(profileName))

            var showNameSourceDialog by remember { mutableStateOf(false) }
            var showAvatarSourceDialog by remember { mutableStateOf(false) }
            var renameTarget by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
            var renameInProgress by remember { mutableStateOf(false) }
            var showErrorPopup by remember { mutableStateOf(false) }

            val scope = rememberCoroutineScope()
            var photoTarget by remember { mutableStateOf<String?>(null) }
            var photoRequest by remember { mutableStateOf(0) }
            var photoJob by remember { mutableStateOf<Job?>(null) }
            val photoWrites = remember { ProfilePhotoWriteQueue() }
            val photoPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                val target = photoTarget ?: return@rememberLauncherForActivityResult
                val request = photoRequest
                if (uri == null || getActiveProfile(app) != target) return@rememberLauncherForActivityResult
                photoJob?.cancel()
                photoJob = scope.launch {
                    val edited = if (keepsOriginalArtwork(context, target)) {
                        runCatching { PickedImageEditor.prepareSource(context, uri) }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                            .getOrNull()
                    } else PickedImageEditor.edit(context, uri)
                    if (edited == null) return@launch
                    edited.use {
                        if (request != photoRequest || getActiveProfile(app) != target) return@launch
                        val saved = photoWrites.save(
                            isCurrent = { request == photoRequest && getActiveProfile(app) == target }
                        ) {
                            withContext(NzikDispatchers.DATA) {
                                request == photoRequest && getActiveProfile(app) == target &&
                                    saveProfileAvatarFromUri(app, target, edited.uri)
                            }
                        }
                        if (saved) {
                            photoVersion++
                            faceVersion++
                        } else {
                            Toaster.e(R.string.profile_photo_failed)
                        }
                    }
                }
            }

            // Preview: the face avatar + the name shown in-app.
            val outset = LocalSettingsCardRowOutset.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset) - outset, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileCardAvatar(shownFace, GlassArea.SettingsCards, slotSize = 32.dp)

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    BasicText(
                        text = stringResource(R.string.profile_display_name_preview_label),
                        style = typography().xxs.copy(color = palette.textSecondary)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        text = shownFace.name,
                        style = typography().s.copy(color = palette.text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Optional deep link to the Profiles screen (wired by the Accounts tab,
            // spec-customizable-burger-menu goal B).
            onOpenProfiles?.let { onOpen ->
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("embedded.profile.module_open"),
                    title = stringResource(R.string.modules_open),
                    text = stringResource(R.string.profile_open_desc),
                    icon = R.drawable.chevron_forward,
                    onClick = onOpen
                )
            }

            SearchableSettingsSectionHeading(R.string.settings_group_profile_name, "embedded.profile.section.display_name", showDivider = false)
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.profile.face_name_source"),
                title = stringResource(R.string.profile_name_source),
                text = stringResource(R.string.profile_display_name_source_description),
                selectedValueText = faceSourceLabel(nameSource),
                icon = faceSourceIcon(nameSource),
                onClick = { showNameSourceDialog = true }
            )

            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.profile.face_profile_name"),
                title = stringResource(R.string.profile_local_name),
                text = stringResource(R.string.profile_local_name_description),
                selectedValueText = profileName,
                icon = R.drawable.pencil,
                isEnabled = owner != null && !renameInProgress,
                onClick = { renameTarget = owner },
            )

            SearchableSettingsSectionHeading(R.string.settings_group_avatar, "embedded.profile.section.avatar")

            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.profile.face_avatar_source"),
                title = stringResource(R.string.profile_avatar_source),
                text = stringResource(R.string.profile_avatar_source_description),
                selectedValueText = faceSourceLabel(avatarSource),
                icon = faceSourceIcon(avatarSource),
                onClick = { showAvatarSourceDialog = true }
            )

            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.profile.face_photo"),
                title = stringResource(R.string.profile_photo),
                text = stringResource(R.string.profile_photo_description),
                selectedValueText = stringResource(
                    if (hasPhoto) R.string.profile_photo_set else R.string.profile_photo_not_set
                ),
                icon = R.drawable.image,
                onClick = {
                    photoJob?.cancel()
                    photoRequest++
                    photoTarget = getActiveProfile(app)
                    photoPicker.launch(
                        PickVisualMediaRequest(
                            mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                trailingContent = if (hasPhoto) {
                    {
                        PageIconButton(
                            modifier = Modifier.settingsSearchTarget("embedded.profile.face_photo_remove"),
                            onClick = {
                                val previousPhotoJob = photoJob
                                previousPhotoJob?.cancel()
                                photoRequest++
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    photoWrites.remove {
                                        previousPhotoJob?.cancelAndJoin()
                                        withContext(NzikDispatchers.DATA) {
                                            removeProfileAvatarFile(app, activeId)
                                        }
                                    }
                                    photoVersion++
                                    faceVersion++
                                    Timber.tag("ProfileFace").i("Profile photo removed for %s", activeId)
                                }
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.trash),
                                contentDescription = stringResource(R.string.profile_photo_remove_description),
                                tint = Color.Red,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    null
                }
            )

            DialogPresence(visible = showNameSourceDialog) {
                ValueSelectorDialog(
                    onDismiss = { showNameSourceDialog = false },
                    title = stringResource(R.string.profile_name_source),
                    selectedValue = nameSource,
                    values = listOf(
                        FACE_SOURCE_PROFILE,
                        FACE_SOURCE_YOUTUBE,
                        FACE_SOURCE_DISCORD,
                        FACE_SOURCE_LASTFM
                    ),
                    valueText = { faceSourceLabel(it) },
                    lockedValues = lockedSources,
                    lockedLabel = stringResource(R.string.profile_identity_source_not_connected),
                    onValueSelected = { value ->
                        nameSource = value
                        app.saveFaceNameSource(value)
                        // The resolved face name can change: let the header re-resolve it.
                        profileFaceUpdateTrigger++
                        Timber.tag("ProfileFace").i("Face name source -> $value")
                    }
                )
            }

            DialogPresence(visible = showAvatarSourceDialog) {
                ValueSelectorDialog(
                    onDismiss = { showAvatarSourceDialog = false },
                    title = stringResource(R.string.profile_avatar_source),
                    selectedValue = avatarSource,
                    values = listOf(
                        FACE_SOURCE_PROFILE,
                        FACE_SOURCE_YOUTUBE,
                        FACE_SOURCE_DISCORD,
                        FACE_SOURCE_LASTFM
                    ),
                    valueText = { faceSourceLabel(it) },
                    lockedValues = lockedSources,
                    lockedLabel = stringResource(R.string.profile_identity_source_not_connected),
                    onValueSelected = { value ->
                        avatarSource = value
                        app.saveFaceAvatarSource(value)
                        // The resolved face avatar can change: let the header re-resolve it.
                        profileFaceUpdateTrigger++
                        Timber.tag("ProfileFace").i("Face avatar source -> $value")
                    }
                )
            }

            DialogPresence(target = renameTarget) { target ->
                SettingsInputDialog(
                    title = stringResource(R.string.profile_rename),
                    initialValue = profileName,
                    placeholder = stringResource(R.string.profile_name_input_hint),
                    onDismiss = { renameTarget = null },
                    onSetValue = rename@{ name ->
                        if (renameInProgress) return@rename
                        renameInProgress = true
                        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                            try {
                                when (val result = ProfileRegistry.rename(app, target, name, defaultName, requireSelected = true)) {
                                    is ProfileNameChange.Saved -> {
                                        withContext(NzikDispatchers.DATA) {
                                            registerAppShortcuts(app)
                                            runCatching { renameProfileChannels(app, result.id) }
                                                .onFailure { Timber.tag("ProfileFace").w(it, "Could not update profile channels") }
                                        }
                                        faceVersion++
                                        profileFaceUpdateTrigger++
                                    }
                                    ProfileNameChange.InvalidName -> showErrorPopup = true
                                    ProfileNameChange.Unchanged -> Unit
                                    ProfileNameChange.MissingProfile -> Toaster.e(R.string.profile_save_failed)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("ProfileFace").w(error, "Could not save profile name")
                                Toaster.e(R.string.profile_save_failed)
                            } finally {
                                renameInProgress = false
                            }
                        }
                    },
                ).apply {
                    showDialog()
                    Render()
                }
            }

            DialogPresence(visible = showErrorPopup) {
                DefaultDialog(
                    title = stringResource(R.string.profile_error_dialog_title),
                    onDismiss = { showErrorPopup = false },
                    modifier = Modifier,
                    footer = {
                        ButtonRow(
                            buttons = listOf(
                                DialogButton(
                                    text = stringResource(R.string.common_action_close),
                                    danger = true,
                                    onClick = {
                                        showErrorPopup = false
                                    }
                                )
                            )
                        )
                    }
                ) {
                    BasicText(
                        text = stringResource(R.string.profile_name_invalid_or_taken),
                        style = typography().xs.medium.center,
                    )


                }
            }
        }
    )
}
