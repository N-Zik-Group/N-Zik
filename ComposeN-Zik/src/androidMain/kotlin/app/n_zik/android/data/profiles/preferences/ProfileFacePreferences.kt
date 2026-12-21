package app.n_zik.android.data.profiles.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

import app.n_zik.android.data.settings.discordAvatarKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.faceAvatarSourceKey
import app.n_zik.android.data.settings.faceNameSourceKey
import app.n_zik.android.data.settings.ytAccountNameKey
import app.n_zik.android.data.settings.ytAccountThumbnailKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.integration.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.integration.lastfm.lastfmUsernameKey
import app.n_zik.innertube.session.hasYouTubeAuthCookie

/** Invalidates the always-composed header when the active profile face changes. */
var profileFaceUpdateTrigger by mutableIntStateOf(0)

    private set

/** Publish only after a successful mutation. */
internal fun notifyProfileFaceChanged() {
    profileFaceUpdateTrigger++
}

/** Resolves only the requested profile's preferences, accounts and avatar. */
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
