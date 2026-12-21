package app.n_zik.android.feature.profiles.screen

import java.io.File
import java.util.Date
import android.content.Context
import android.icu.text.RelativeDateTimeFormatter
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.PageIconButton
import app.n_zik.android.design.glass.controls.glassChipBackground
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.feature.maintenance.components.formatBytes
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.integration.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.integration.lastfm.lastfmUsernameKey
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.profiles.preferences.FACE_INITIALS_COLOR_COUNT
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_PROFILE
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.data.profiles.preferences.RelativeUnit
import app.n_zik.android.data.settings.discordAvatarKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.faceAvatarSourceKey
import app.n_zik.android.data.profiles.preferences.faceInitials
import app.n_zik.android.data.profiles.preferences.faceInitialsColorIndex
import app.n_zik.android.data.settings.faceNameSourceKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.relativeTime
import app.n_zik.android.data.profiles.preferences.resolveFaceAvatar
import app.n_zik.android.data.profiles.preferences.resolveFaceName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect
import app.n_zik.android.data.settings.ytAccountNameKey
import app.n_zik.android.data.settings.ytAccountThumbnailKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.innertube.session.hasYouTubeAuthCookie

/** Invalidates the always-composed header when the active profile face changes. */
var profileFaceUpdateTrigger by mutableIntStateOf(0)

/**
 * Resolves the face of [profileId]: its own face sources (plain profiled prefs), its
 * display name, its own account state (per-profile secure prefs) and its own photo.
 * Every chunk is guarded — a failing read blanks its chunk and the fallbacks keep the
 * face rendering something.
 */
fun loadProfileFace(context: Context, profileId: String, defaultName: String): ProfileFace {
    val app = context.applicationContext
    val prefs = plainProfilePrefs(app, profileId)
    val nameSource = prefs.getString(faceNameSourceKey, FACE_SOURCE_PROFILE) ?: FACE_SOURCE_PROFILE
    val avatarSource = prefs.getString(faceAvatarSourceKey, FACE_SOURCE_PROFILE) ?: FACE_SOURCE_PROFILE

    val profileName = resolveProfileDisplayName(profileId, app.profileDisplayName(profileId), defaultName)

    val secure = runCatching { profileSecurePrefs(app, profileId) }.getOrNull()
    val ytLoggedIn = runCatching {
        hasYouTubeAuthCookie(secure?.getString(ytCookieKey, ""))
    }.getOrDefault(false)
    val ytName = secure?.getString(ytAccountNameKey, "").orEmpty()
    val ytAvatar = secure?.getString(ytAccountThumbnailKey, "")?.takeIf { it.isNotBlank() }.orEmpty()
    val discordLoggedIn = secure?.getString(discordPersonalAccessTokenKey, "")?.isNotBlank() == true
    val discordName = secure?.getString(discordUsernameKey, "").orEmpty()
    val discordAvatar = secure?.getString(discordAvatarKey, "")?.takeIf { it.isNotBlank() }.orEmpty()
    val lastfmLoggedIn = secure?.getString(lastfmSessionKey, "")?.isNotBlank() == true
    val lastfmName = secure?.getString(lastfmUsernameKey, "").orEmpty()
    val lastfmAvatar = secure?.getString(lastfmAvatarUrlKey, "")?.takeIf { it.isNotBlank() }.orEmpty()

    return ProfileFace(
        name = resolveFaceName(
            source = nameSource,
            profileName = profileName,
            ytLoggedIn = ytLoggedIn,
            ytName = ytName,
            discordLoggedIn = discordLoggedIn,
            discordName = discordName,
            lastfmLoggedIn = lastfmLoggedIn,
            lastfmName = lastfmName,
            defaultName = defaultName,
        ),
        avatar = resolveFaceAvatar(
            source = avatarSource,
            profileName = profileName,
            profilePhoto = app.profileAvatarSource(profileId),
            ytLoggedIn = ytLoggedIn,
            ytAvatar = ytAvatar,
            discordLoggedIn = discordLoggedIn,
            discordAvatar = discordAvatar,
            lastfmLoggedIn = lastfmLoggedIn,
            lastfmAvatar = lastfmAvatar,
        ),
    )
}

/** Face of the active profile (Welcome greeting, Rewind deck, Accounts card). */
fun loadActiveProfileFace(context: Context, defaultName: String): ProfileFace =
    loadProfileFace(context, getActiveProfile(context), defaultName)

/** The relative "last used" label of [lastUsed] (epoch millis), null when the profile was never used (the caller shows "Never"). */
fun lastUsedRelativeText(context: Context, lastUsed: Long?, nowMillis: Long = System.currentTimeMillis()): String? {
    val millis = lastUsed ?: return null
    val relative = relativeTime(millis, nowMillis)
    val unit = when (relative.unit) {
        RelativeUnit.JustNow -> return context.getString(R.string.profile_last_used_now)
        RelativeUnit.Minutes -> RelativeDateTimeFormatter.RelativeUnit.MINUTES
        RelativeUnit.Hours -> RelativeDateTimeFormatter.RelativeUnit.HOURS
        RelativeUnit.Days -> RelativeDateTimeFormatter.RelativeUnit.DAYS
        RelativeUnit.Weeks -> RelativeDateTimeFormatter.RelativeUnit.WEEKS
        RelativeUnit.Months -> RelativeDateTimeFormatter.RelativeUnit.MONTHS
        RelativeUnit.Date -> return DateFormat.getDateFormat(context).format(Date(millis)).toString()
    }
    val formatter = RelativeDateTimeFormatter.getInstance(context.resources.configuration.locales[0])
    return formatter.format(relative.value.toDouble(), RelativeDateTimeFormatter.Direction.LAST, unit)
}

/** Deterministic backgrounds of the initials avatar (index by [faceInitialsColorIndex]). */
private val INITIALS_BACKGROUNDS = listOf(
    Color(0xFF7B4FD8),
    Color(0xFF1E88E5),
    Color(0xFF2E9E5B),
    Color(0xFFE8842C),
    Color(0xFFD64550),
    Color(0xFF00ACC1),
    Color(0xFFC0921C),
    Color(0xFF8D6E63),
)

/**
 * The face avatar: a photo (URL or local file) over the deterministic initials, both
 * clipped to the artist roundness ([artistThumbnailShape] — the same shape the artist
 * logo uses). While the photo is loading the app-wide Coil loader shows (the same
 * static expressive placeholder the other thumbnails use); a failing photo load keeps
 * the initials visible, so the face always renders something (spec decision Q1). Every
 * logo of the app renders through this composable, so the treatment applies everywhere
 * it is called; the clickable callers clip to the shape before their `.clickable`,
 * so the click ripple follows the shape (artist roundness in the header, card
 * roundness on the profile cards) instead of flashing a square outline.
 */
@Composable
fun ProfileFaceAvatar(
    avatar: FaceAvatar,
    faceName: String,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
    isLoadingPhoto: Boolean = false,
    photoLoadIdentity: Any? = null,
) {
    val initialsName = when (avatar) {
        is FaceAvatar.Initials -> avatar.name
        is FaceAvatar.Photo -> faceName
    }
    Box(modifier = modifier.size(size)) {
        // The initials are always rendered underneath: the photo covers them when
        // loaded, and a failing photo load keeps them visible.
        ProfileInitialsFace(initialsName, size)
        if (avatar is FaceAvatar.Photo || isLoadingPhoto) {
            val source = (avatar as? FaceAvatar.Photo)?.source
            val isUrl = source?.startsWith("http://", ignoreCase = true) == true ||
                source?.startsWith("https://", ignoreCase = true) == true
            val model = remember(source) { source?.let { if (isUrl) it else File(it) } }
            val revision = ImageCacheFactory.rememberLocalArtworkRevision(source)
            val cacheKey = remember(source, revision) {
                if (isUrl || source == null) null else ImageCacheFactory.generateCacheKeySync(source, ImageCacheFactory.NetworkQuality.HIGH)
            }
            ImageCacheFactory.LocalAsyncImage(
                model = model,
                cacheKey = cacheKey,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                fallback = null,
                shape = null,
                isResolvingModel = isLoadingPhoto,
                loadIdentity = photoLoadIdentity ?: source,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(artistThumbnailShape()),
            )
        }
    }
}

@Composable
private fun ProfileInitialsFace(name: String, size: Dp) {
    // The index is bounded by FACE_INITIALS_COLOR_COUNT (see faceInitialsColorIndex).
    require(FACE_INITIALS_COLOR_COUNT == INITIALS_BACKGROUNDS.size) {
        "FACE_INITIALS_COLOR_COUNT must match the initials palette size"
    }
    val background = INITIALS_BACKGROUNDS[faceInitialsColorIndex(name)]
    Box(
        modifier = Modifier
            .size(size)
            .clip(artistThumbnailShape())
            .background(background, artistThumbnailShape()),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = faceInitials(name),
            style = typography().s.semiBold.copy(color = Color.White),
        )
    }
}

/** The NZik profile card (Profiles page + Accounts tab): face (avatar + resolved name), separate/shared data line, database size, last use (relative), and the switch / rename / delete actions (null hides the action; the card click switches when an action is provided). */
@Composable
fun ProfileCard(
    face: ProfileFace?,
    lastUsed: Long?,
    dbSizeBytes: Long?,
    settingsSizeBytes: Long?,
    imagesSizeBytes: Long?,
    songCacheSizeBytes: Long?,
    downloadsSizeBytes: Long?,
    sharedItems: Set<ProfileDataItem> = emptySet(),
    isActive: Boolean,
    onSwitch: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onToggleShare: ((ProfileDataItem, Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = colorPalette()
    ProfileCardSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        onClick = { onSwitch?.invoke() },
        enabled = onSwitch != null,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShimmerSlot(face == null, placeholder = {
                    Spacer(Modifier.size(ProfileCardAvatarSize).clip(artistThumbnailShape()).shimmerEffect())
                }) {
                    ProfileCardAvatar(requireNotNull(face), GlassArea.SettingsCards)
                }
                Column(modifier = Modifier.weight(1f)) {
                    ShimmerSlot(face == null, placeholder = {
                        Column {
                            ItemTextPlaceholder(null, typography().s.semiBold, width = 0.64f)
                            Spacer(modifier = Modifier.height(2.dp))
                            ItemTextPlaceholder(null, typography().xxs, width = 0.85f)
                        }
                    }) {
                        Column {
                            BasicText(
                                text = requireNotNull(face).name,
                                style = typography().s.semiBold.copy(color = palette.text),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            BasicText(
                                // Database, settings and sessions stay separate. The larger stores follow the sharing toggles.
                                text = if (sharedItems.isEmpty()) {
                                    stringResource(R.string.profile_data_status_all_separate)
                                } else {
                                    // Resolve localized labels before joining them in their display order.
                                    val downloadsLabel = stringResource(R.string.profile_data_downloads)
                                    val mediaCacheLabel = stringResource(R.string.profile_data_media_cache)
                                    val imagesLabel = stringResource(R.string.profile_data_images)
                                    val waveformsLabel = stringResource(R.string.profile_data_waveforms)
                                    fun labelsOf(items: Set<ProfileDataItem>) =
                                        (if (ProfileDataItem.DOWNLOADS in items) listOf(downloadsLabel) else emptyList()) +
                                        (if (ProfileDataItem.MEDIA_CACHE in items) listOf(mediaCacheLabel) else emptyList()) +
                                        (if (ProfileDataItem.IMAGES in items) listOf(imagesLabel) else emptyList()) +
                                        (if (ProfileDataItem.WAVEFORMS in items) listOf(waveformsLabel) else emptyList())
                                            .joinToString(", ")
                                    // Prefix extra separate stores with a comma after the fixed set of stores.
                                    val separateHeavy = labelsOf(ProfileDataItem.ALL.toSet() - sharedItems)
                                    stringResource(
                                        R.string.profile_data_status_shared,
                                        separateHeavy.takeIf { it.isNotEmpty() }?.let { ", $it" }.orEmpty(),
                                        labelsOf(sharedItems),
                                    )
                                },
                                style = typography().xxs.copy(color = palette.textSecondary),
                            )
                        }
                    }
                }
                if (isActive) {
                    BasicText(
                        text = stringResource(R.string.profile_active),
                        style = typography().xxs.semiBold.copy(color = palette.accent),
                        modifier = Modifier
                            .clip(uiRoundnessShape())
                            .glassChipBackground(palette.accent.copy(alpha = 0.12f), uiRoundnessShape())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            ProfileCardInfoRow(
                icon = R.drawable.data_migration,
                label = stringResource(R.string.profile_database),
                value = if (face == null) null else dbSizeBytes?.let { formatBytes(it) } ?: stringResource(R.string.profile_no_data),
            )
            ProfileCardInfoRow(
                icon = R.drawable.settings,
                label = stringResource(R.string.settings_title),
                value = if (face == null) null else settingsSizeBytes?.let { formatBytes(it) } ?: stringResource(R.string.profile_no_data),
            )
            // Shared data (app-level, identical on every card) — the same sources
            // and labels as the maintenance sheet.
            ProfileCardInfoRow(
                icon = R.drawable.image,
                label = stringResource(R.string.maintenance_image_cache),
                value = if (face == null) null else imagesSizeBytes?.let { formatBytes(it) } ?: stringResource(R.string.profile_no_data),
            )
            // The shared icons match the Settings (data) page entries: image,
            // music_file (song cache) and download.
            ProfileCardInfoRow(
                icon = R.drawable.music_file,
                label = stringResource(R.string.maintenance_song_cache),
                value = if (face == null) null else songCacheSizeBytes?.let { formatBytes(it) } ?: stringResource(R.string.profile_no_data),
            )
            ProfileCardInfoRow(
                icon = R.drawable.download,
                label = stringResource(R.string.maintenance_downloads),
                value = if (face == null) null else downloadsSizeBytes?.let { formatBytes(it) } ?: stringResource(R.string.profile_no_data),
            )
            ProfileCardInfoRow(
                icon = R.drawable.history,
                label = stringResource(R.string.profile_last_used),
                value = if (face == null) null else lastUsedRelativeText(context, lastUsed) ?: stringResource(R.string.profile_never_used),
            )

            if (onToggleShare != null) {
                Spacer(modifier = Modifier.height(12.dp))
                // The sharing toggles (spec-profile-data-separation): one per shareable
                // item. The location change applies at the NEXT process boot — the
//
                // locations are resolved at boot, never swapped hot in process.
                OtherSwitchSettingEntry(
                    title = stringResource(R.string.profile_share_downloads),
                    text = stringResource(R.string.profile_share_downloads_description),
                    isChecked = ProfileDataItem.DOWNLOADS in sharedItems,
                    onCheckedChange = { onToggleShare(ProfileDataItem.DOWNLOADS, it) },
                    icon = R.drawable.download,
                )
                OtherSwitchSettingEntry(
                    title = stringResource(R.string.profile_share_media_cache),
                    text = stringResource(R.string.profile_share_media_cache_description),
                    isChecked = ProfileDataItem.MEDIA_CACHE in sharedItems,
                    onCheckedChange = { onToggleShare(ProfileDataItem.MEDIA_CACHE, it) },
                    icon = R.drawable.music_file,
                )
                OtherSwitchSettingEntry(
                    title = stringResource(R.string.profile_share_images),
                    text = stringResource(R.string.profile_share_images_description),
                    isChecked = ProfileDataItem.IMAGES in sharedItems,
                    onCheckedChange = { onToggleShare(ProfileDataItem.IMAGES, it) },
                    icon = R.drawable.image,
                )
                OtherSwitchSettingEntry(
                    title = stringResource(R.string.profile_share_waveforms),
                    text = stringResource(R.string.profile_share_waveforms_description),
                    isChecked = ProfileDataItem.WAVEFORMS in sharedItems,
                    onCheckedChange = { onToggleShare(ProfileDataItem.WAVEFORMS, it) },
                    icon = R.drawable.sound_effect,
                )
            }

            ShimmerSlot(face == null, placeholder = {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    Spacer(Modifier.size(48.dp).clip(uiRoundnessShape()).shimmerEffect())
                }
            }) {
                if (onRename != null || onDelete != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onRename != null) {
                            PageIconButton(onClick = onRename, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    painter = painterResource(R.drawable.pencil),
                                    contentDescription = stringResource(R.string.profile_rename),
                                    tint = colorPalette().textSecondary,
                                )
                            }
                        }
                        if (onDelete != null) {
                            PageIconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    painter = painterResource(R.drawable.trash),
                                    contentDescription = stringResource(R.string.profile_action_remove),
                                    tint = Color.Red,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One stat row of the card (the shared settings icon-box pattern: icon + label + value). */
@Composable
private fun ProfileCardInfoRow(icon: Int, label: String, value: String?) {
    val palette = colorPalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = (ProfileCardAvatarSize - 32.dp) / 2)
                .size(32.dp)
                .iconBadgeBackground(palette.accent.copy(alpha = 0.1f), uiRoundnessShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                tint = palette.accent,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        BasicText(
            text = label,
            style = typography().xxs.copy(color = palette.textSecondary),
        )
        Spacer(modifier = Modifier.weight(1f))
        ShimmerSlot(value == null, placeholder = {
            ItemTextPlaceholder(null, typography().xxs.semiBold, width = 0.24f)
        }) {
            BasicText(
                text = requireNotNull(value),
                style = typography().xs.copy(color = palette.text),
            )
        }
    }
}
