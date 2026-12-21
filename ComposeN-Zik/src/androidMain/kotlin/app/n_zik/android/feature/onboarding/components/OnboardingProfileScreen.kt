@file:JvmName("OnboardingProfileScreenKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.onboarding.components

import app.n_zik.android.design.glass.controls.PageIconButton
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardAlignedInset

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.image.ProfilePhotoWriteQueue
import app.n_zik.android.feature.profiles.screen.AccountLoginState
import app.n_zik.android.feature.profiles.screen.ProfileCardAvatar
import app.n_zik.android.feature.profiles.screen.loadAccountLoginState
import app.n_zik.android.feature.profiles.screen.profileAvatarSource
import app.n_zik.android.feature.profiles.screen.removeProfileAvatarFile
import app.n_zik.android.feature.profiles.screen.saveProfileAvatarFromUri
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_DISCORD
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_LASTFM
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_PROFILE
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_YOUTUBE
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.faceAvatarSource
import app.n_zik.android.data.settings.faceNameSource
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.isProfileNameValid
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.profiles.preferences.resolveFaceAvatar
import app.n_zik.android.data.profiles.preferences.resolveFaceName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.settings.saveFaceAvatarSource
import app.n_zik.android.data.settings.saveFaceNameSource
import app.n_zik.android.data.profiles.preferences.saveProfileDisplayName
import app.n_zik.android.data.profiles.preferences.takenProfileNames

/** Configures the base profile identity at the end of onboarding. */
@Composable
fun OnboardingProfileScreen(
    modifier: Modifier = Modifier,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val defaultName = stringResource(R.string.profile_base_name)
    val scrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)

    // Avoid persisting an override when the resolved name is unchanged.
    val resolvedBaseName = remember {
        resolveProfileDisplayName(DEFAULT_PROFILE_ID, app.profileDisplayName(DEFAULT_PROFILE_ID), defaultName)
    }
    // rememberSaveable: a rotation must keep the typed name and the chosen
    // sources (the same rule as the import dialogs)
    var name by rememberSaveable { mutableStateOf(resolvedBaseName) }
    var nameSource by rememberSaveable { mutableStateOf(app.faceNameSource) }
    var avatarSource by rememberSaveable { mutableStateOf(app.faceAvatarSource) }
    var invalidName by remember { mutableStateOf(false) }
    // Invalidate file-backed previews even when the photo path stays the same.
    var photoVersion by rememberSaveable { mutableStateOf(0) }

    // Account availability determines which preview sources can be selected.
    var account by remember { mutableStateOf<AccountLoginState?>(null) }
    LaunchedEffect(Unit) {
        account = withContext(NzikDispatchers.DATA) { loadAccountLoginState(app, DEFAULT_PROFILE_ID) }
    }
    val lockedSources = remember(account) {
        val acc = account
        buildSet {
            if (acc == null || !acc.youtube) add(FACE_SOURCE_YOUTUBE)
            if (acc == null || !acc.discord) add(FACE_SOURCE_DISCORD)
            if (acc == null || !acc.lastfm) add(FACE_SOURCE_LASTFM)
        }
    }

    // The base clone's photo file - re-read only when a pick/delete happened
    // (the same guarded remember as the settings face card)
    val profilePhoto = remember(photoVersion) { app.profileAvatarSource(DEFAULT_PROFILE_ID) }

    // Preview unsaved edits with the same resolvers as the profile face.
    val accountState = account
    val previewFace = ProfileFace(
        name = resolveFaceName(
            source = nameSource,
            profileName = name.ifBlank { defaultName },
            ytLoggedIn = accountState?.youtube ?: false,
            ytName = accountState?.ytName.orEmpty(),
            discordLoggedIn = accountState?.discord ?: false,
            discordName = accountState?.discordName.orEmpty(),
            lastfmLoggedIn = accountState?.lastfm ?: false,
            lastfmName = accountState?.lastfmName.orEmpty(),
            defaultName = defaultName,
        ),
        avatar = resolveFaceAvatar(
            source = avatarSource,
            profileName = name.ifBlank { defaultName },
            profilePhoto = profilePhoto,
            ytLoggedIn = accountState?.youtube ?: false,
            ytAvatar = accountState?.ytAvatar.orEmpty(),
            discordLoggedIn = accountState?.discord ?: false,
            discordAvatar = accountState?.discordAvatar.orEmpty(),
            lastfmLoggedIn = accountState?.lastfm ?: false,
            lastfmAvatar = accountState?.lastfmAvatar.orEmpty(),
        ),
    )

    // Keep imported profile identities intact.
    val baseHasCustomName = remember { app.profileDisplayName(DEFAULT_PROFILE_ID)?.isNotBlank() == true }
    val importedProfilesPresent = remember { app.readProfileIds().isNotEmpty() }
    LaunchedEffect(Unit) {
        if (
            profileStepInitialAction(baseHasCustomName, importedProfilesPresent) ==
            OnboardingProfileStepAction.AUTO_ADVANCE
        ) {
            Timber.tag("Onboarding").i("Identity settled by the import, auto-advancing the profile step")
            onComplete()
        }
    }

    val scope = rememberCoroutineScope()
    var photoProfile by remember { mutableStateOf<String?>(null) }
    var photoRequest by remember { mutableStateOf(0) }
    var photoJob by remember { mutableStateOf<Job?>(null) }
    val photoWrites = remember { ProfilePhotoWriteQueue() }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val profile = photoProfile ?: return@rememberLauncherForActivityResult
        val request = photoRequest
        if (uri == null || getActiveProfile(app) != profile) return@rememberLauncherForActivityResult
        photoJob?.cancel()
        photoJob = scope.launch {
            val edited = PickedImageEditor.edit(context, uri) ?: return@launch
            edited.use {
                if (request != photoRequest || getActiveProfile(app) != profile) return@launch
                val saved = photoWrites.save(
                    isCurrent = { request == photoRequest && getActiveProfile(app) == profile }
                ) {
                    withContext(NzikDispatchers.DATA) {
                        request == photoRequest && getActiveProfile(app) == profile &&
                            saveProfileAvatarFromUri(app, DEFAULT_PROFILE_ID, edited.uri)
                    }
                }
                if (saved) {
                    photoVersion++
                } else {
                    Toaster.e(R.string.profile_photo_failed)
                }
            }
        }
    }

    fun finishProfile() {
        val candidate = name.trim()
        // A cleared field keeps the resolved name: the preview renders the resolved
        // face for a blank field, so blank is a no-op, not an invalid name
        val nameChanged = candidate.isNotBlank() && candidate != resolvedBaseName
        // Exclude the edited profile from duplicate name checks.
        if (
            nameChanged && !isProfileNameValid(
                candidate,
                app.takenProfileNames(app.readProfileIds(), defaultName)
                    .filterNot { it.trim().equals(resolvedBaseName.trim(), ignoreCase = true) }
            )
        ) {
            invalidName = true
            return
        }
        if (nameChanged) {
            app.saveProfileDisplayName(DEFAULT_PROFILE_ID, candidate)
            Timber.tag("Onboarding").i("Base clone named: $candidate")
        }
        // The default "profil" source needs no write: the plain prefs read it back
        // when the key is absent (the same no-op rule for the avatar source)
        if (nameSource != FACE_SOURCE_PROFILE) {
            app.saveFaceNameSource(nameSource)
            Timber.tag("Onboarding").i("Face name source -> $nameSource")
        }
        if (avatarSource != FACE_SOURCE_PROFILE) {
            app.saveFaceAvatarSource(avatarSource)
            Timber.tag("Onboarding").i("Face avatar source -> $avatarSource")
        }
        onComplete()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorPalette().background0)
            // Match AppNavigation insets while onboarding owns the window.
            .statusBarsPadding()
            // Allow scrolling on small displays and with large fonts.
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            // drawable (PNG) instead of mipmap: the adaptive-icon XML wins on device and
            // Compose painterResource only supports vectors/rasters
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            tint = null,
            modifier = Modifier.size(64.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.onboarding_profile_title),
            style = typography().l,
            fontWeight = FontWeight.SemiBold,
            color = colorPalette().text
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.onboarding_profile_description),
            style = typography().s,
            color = colorPalette().textSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionCard(
            title = stringResource(R.string.profile_local_name),
            icon = R.drawable.person,
            modifier = Modifier.navigationBarsPadding(),
            horizontalPadding = 0.dp,
            bottomSpacing = 0.dp,
            content = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsCardAlignedInset()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProfileCardAvatar(previewFace, GlassArea.SettingsCards, slotSize = 32.dp)

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.profile_display_name_preview_label),
                            style = typography().xxs.copy(color = colorPalette().textSecondary)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = previewFace.name,
                            style = typography().s.copy(color = colorPalette().text),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.profileMarquee(!scrollingTextDisabled)
                        )
                    }
                }

                // stringResource is @Composable: hoisted out of the non-composable
                // semantics lambda
                val fieldHint = stringResource(R.string.onboarding_profile_field_hint)
                TextField(
                    value = name,
                    onValueChange = {
                        name = it
                        invalidName = false
                    },
                    singleLine = true,
                    placeholder = { Text(fieldHint) },
                    colors = InputDialog.defaultTextFieldColors(),
                    shape = uiRoundnessShape(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsCardAlignedInset()
                        .padding(top = 8.dp)
                        .semantics {
                            contentDescription = fieldHint
                        }
                )

                if (invalidName) {
                    Text(
                        text = stringResource(R.string.profile_name_invalid_or_taken),
                        style = typography().xxs,
                        color = colorPalette().red,
                        modifier = Modifier
                            .fillMaxWidth()
                            .settingsCardAlignedInset()
                            .padding(top = 8.dp)
                    )
                }

                FaceSourceOptions(
                    title = stringResource(R.string.profile_name_source),
                    selection = nameSource,
                    lockedSources = lockedSources,
                    marqueeEnabled = !scrollingTextDisabled,
                    onSelect = { nameSource = it },
                )
                FaceSourceOptions(
                    title = stringResource(R.string.profile_avatar_source),
                    selection = avatarSource,
                    lockedSources = lockedSources,
                    marqueeEnabled = !scrollingTextDisabled,
                    onSelect = { avatarSource = it },
                )

                OtherSettingsEntry(
                    modifier = Modifier.padding(top = 8.dp),
                    title = stringResource(R.string.profile_photo),
                    text = "",
                    icon = R.drawable.image,
                    selectedValueText = stringResource(
                        if (profilePhoto != null) R.string.profile_photo_set else R.string.profile_photo_not_set
                    ),
                    onClick = {
                        photoJob?.cancel()
                        photoRequest++
                        photoProfile = getActiveProfile(app)
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    trailingContent = if (profilePhoto != null) {
                        {
                            PageIconButton(
                                onClick = {
                                    val previousPhotoJob = photoJob
                                    previousPhotoJob?.cancel()
                                    photoRequest++
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        photoWrites.remove {
                                            previousPhotoJob?.cancelAndJoin()
                                            withContext(NzikDispatchers.DATA) {
                                                removeProfileAvatarFile(app, DEFAULT_PROFILE_ID)
                                            }
                                        }
                                        photoVersion++
                                        Timber.tag("Onboarding").i("Base clone photo removed")
                                    }
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.trash),
                                    contentDescription = stringResource(R.string.profile_photo_remove),
                                    tint = colorPalette().red,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else null,
                )

                OnboardingPrimaryButton(
                    onClick = {
                        finishProfile()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsCardAlignedInset()
                        .padding(top = 12.dp)
                ) {
                    // Single line: the button is full width, so an enlarged font must not
                    // wrap the label onto a second line
                    Text(
                        stringResource(R.string.onboarding_profile_continue),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    }
}
