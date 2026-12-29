package app.n_zik.android.playback.services.artwork

import java.util.IdentityHashMap

import android.media.MediaMetadata.METADATA_KEY_DURATION
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.session.MediaConstants.EXTRAS_KEY_IS_EXPLICIT
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.artwork.ArtworkRevisions
import app.n_zik.android.playback.services.automotive.artwork.resolveArtworkFile
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.metadata.COMMITTED_TRACK_IDENTITY_EXTRA
import app.n_zik.android.playback.services.session.ExplicitForwardingPlayerListener
import app.n_zik.android.playback.services.session.ResolvedSessionDuration
import app.n_zik.android.playback.services.session.SessionDurationMetadata
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.playback.utils.sessionTrackTitle
import app.n_zik.android.playback.utils.withoutSmartShuffleSessionPrefix

/** Publishes lightweight session metadata with profile-owned artwork identity. */
@UnstableApi
class SessionArtworkPlayer(upstream: Player, private val now: () -> Long = { System.currentTimeMillis() }) : ForwardingPlayer(upstream) {
    private val listeners = IdentityHashMap<Player.Listener, Player.Listener>()
    private var profile = getActiveProfile(appContext())
    private val identityProfile = profile
    private var square = appContext().preferences.getBoolean(cropVideoThumbnailsKey, true)
    private var expires = now() + 24 * 60 * 60 * 1000L
    private var localArtwork: LocalSessionArtwork? = null
    private var providerArtwork: ProviderArtwork? = null
    private var observedArtwork: ArtworkObservation? = null
    private var artworkItem: MediaItem? = null
    private var artworkProfile = profile
    private var durationMediaId: String? = null
    private var knownDurationMs: Long? = null
    private var lastDurationDiagnostic: String? = null
    private var sourceTimeline: Timeline? = null
    private var sessionTimeline: Timeline? = null
    private var visibility = MediaVisibility.current

    private data class LocalSessionArtwork(
        val source: String,
        val songId: String,
        val profile: String,
        val revision: Long,
        val uri: Uri,
    )

    private data class ArtworkObservation(
        val source: String?,
        val sourceRevision: Long,
        val providerUri: Uri?,
        val refreshedProviderUri: Uri?,
    )

    private data class ProviderArtwork(val uri: Uri, val sequence: Long, val refreshedUri: Uri?)

    private fun artworkObservation(source: String?, providerUri: Uri?): ArtworkObservation =
        ArtworkObservation(
            source,
            ImageCacheFactory.artworkSourceRevision(source, profile),
            providerUri,
            providerUri?.let(::currentProviderArtworkUri),
        )

    private fun currentProviderArtworkUri(uri: Uri): Uri? {
        if (uri.pathSegments == listOf("remote")) return uri
        val sequence = ArtworkRevisions.current()
        val cached = providerArtwork
        if (cached?.uri == uri && cached.sequence == sequence) return cached.refreshedUri
        val context = appContext()
        val scoped = ArtworkContentProvider.bindLocalRequestUri(context, profile, uri)
        val refreshedUri = scoped?.let { ArtworkContentProvider.refreshLocalUri(context, profile, it) }
        providerArtwork = ProviderArtwork(uri, sequence, refreshedUri)
        return refreshedUri
    }

    private fun localArtworkUri(mediaId: String, source: String): Uri? {
        if (!source.startsWith("file:") && !source.startsWith('/')) return null
        val songId = LocalArtworkRules.songIdOf(mediaId)
        val revision = ImageCacheFactory.artworkSourceRevision(source, profile)
        val cached = localArtwork
        if (cached?.source == source && cached.songId == songId &&
            cached.profile == profile && cached.revision == revision
        ) return cached.uri
        val path = source.takeIf { it.startsWith('/') } ?: source.toUri().path ?: return null
        val file = resolveArtworkFile(source, path)
        val context = appContext()
        val uri = runCatching { ArtworkContentProvider.uriForSource(context, profile, songId, file) }
            .getOrElse { ArtworkContentProvider.scopedUriFor(context, profile, songId) } ?: return null
        localArtwork = LocalSessionArtwork(source, songId, profile, revision, uri)
        return uri
    }

    override fun getBufferedPosition(): Long = when (val buffered = super.getBufferedPosition()) {
        // Media3's legacy bridge copies these values into platform playback state unchanged.
        C.TIME_UNSET, C.TIME_END_OF_SOURCE -> currentPosition.coerceAtLeast(0L)
        else -> buffered
    }

    override fun getContentBufferedPosition(): Long = when (val buffered = super.getContentBufferedPosition()) {
        C.TIME_UNSET, C.TIME_END_OF_SOURCE -> contentPosition.coerceAtLeast(0L)
        else -> buffered
    }

    override fun getCurrentMediaItem(): MediaItem? = super.getCurrentMediaItem()?.visibleSessionItem()

    override fun getMediaItemAt(index: Int): MediaItem = super.getMediaItemAt(index).visibleSessionItem()

    override fun getPlaylistMetadata(): MediaMetadata = super.getPlaylistMetadata().visibleSessionMetadata()

    override fun getCurrentTimeline(): Timeline {
        val source = super.getCurrentTimeline()
        if (source === sourceTimeline) return sessionTimeline ?: source
        val published = if (source.isEmpty) source else object : ForwardingTimeline(source) {
            private val markedItems = IdentityHashMap<MediaItem, MediaItem>()

            override fun getWindow(windowIndex: Int, window: Timeline.Window, defaultPositionProjectionUs: Long): Timeline.Window {
                val result = super.getWindow(windowIndex, window, defaultPositionProjectionUs)
                val item = result.mediaItem
                if (item.isSmartShuffleRecommendation || item.mediaMetadata.sessionExplicit) {
                    result.mediaItem = markedItems.getOrPut(item) { item.withSessionDisplayTitle() }
                }
                result.mediaItem = result.mediaItem.visibleSessionItem()
                return result
            }
        }
        sourceTimeline = source
        sessionTimeline = published
        return published
    }

    override fun addListener(listener: Player.Listener) {
        if (listener in listeners) return
        val translated = object : ExplicitForwardingPlayerListener(listener) {
            override fun onMediaMetadataChanged(metadata: MediaMetadata) = listener.onMediaMetadataChanged(mediaMetadata)
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
                listener.onMediaItemTransition(mediaItem?.visibleSessionItem(), reason)
            override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) =
                listener.onPlaylistMetadataChanged(mediaMetadata.visibleSessionMetadata())
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int,
            ) = listener.onPositionDiscontinuity(
                oldPosition.visibleSessionPosition(), newPosition.visibleSessionPosition(), reason,
            )
            override fun onTimelineChanged(timeline: Timeline, reason: Int) = listener.onTimelineChanged(currentTimeline, reason)
            override fun onEvents(player: Player, events: Player.Events) = listener.onEvents(this@SessionArtworkPlayer, events)
        }
        listeners[listener] = translated
        super.addListener(translated)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)?.let { super.removeListener(it) }
    }

    /** Called on the player thread after profile, crop or connectivity policy changes. */
    fun refreshArtwork() {
        val selectedProfile = getActiveProfile(appContext())
        if (selectedProfile != profile) rememberArtworkItem(super.getCurrentMediaItem())
        profile = selectedProfile
        square = appContext().preferences.getBoolean(cropVideoThumbnailsKey, true)
        expires = now() + 24 * 60 * 60 * 1000L
        localArtwork = null
        providerArtwork = null
        observedArtwork = null
        val changed = visibility !== MediaVisibility.current
        visibility = MediaVisibility.current
        if (changed) sourceTimeline = null
        publishMetadata(changed)
    }

    /** Republishes metadata when pixels change behind the same URI. */
    internal fun refreshChangedArtwork(): Boolean {
        val previous = observedArtwork ?: return false
        val current = artworkObservation(previous.source, previous.providerUri)
        if (current == previous) return false
        observedArtwork = current
        publishMetadata()
        return true
    }

    /** Called on the player thread when stream resolution learns a finite track length. */
    internal fun refreshDuration() {
        if (currentMediaItem == null || isCurrentMediaItemLive) return
        publishMetadata()
    }

    internal fun refreshTrackIdentity() = publishMetadata()

    private fun publishMetadata(visibilityChanged: Boolean = false) {
        val metadata = mediaMetadata
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).apply {
            if (visibilityChanged) add(Player.EVENT_TIMELINE_CHANGED).add(Player.EVENT_PLAYLIST_METADATA_CHANGED)
        }.build())
        listeners.keys.toList().forEach {
            if (visibilityChanged) {
                it.onTimelineChanged(currentTimeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
                it.onPlaylistMetadataChanged(playlistMetadata)
            }
            it.onMediaMetadataChanged(metadata)
            it.onEvents(this, events)
        }
    }

    private fun rememberArtworkItem(currentItem: MediaItem?) {
        // A retained item still belongs to the profile that supplied its artwork.
        if (artworkItem !== currentItem) {
            artworkItem = currentItem
            artworkProfile = profile
        }
    }

    override fun getMediaMetadata(): MediaMetadata {
        val currentItem = super.getCurrentMediaItem()
        val upstream = super.getMediaMetadata()
        val activeProfile = getActiveProfile(appContext())
        val metadata = sessionIdentity(currentItem, upstream, activeProfile)
        rememberArtworkItem(currentItem)
        val ownsArtwork = !MediaVisibility.hidden && (currentItem == null || artworkProfile == profile) && profile == activeProfile
        val hasLoadedTrack = currentItem != null && playbackState != Player.STATE_IDLE
        val mediaId = currentItem?.mediaId
        val selectedArtwork = currentItem?.mediaMetadata?.takeIf { it.extras?.getBoolean("isCoverModified") == true }
            ?.artworkUri
        val source = selectedArtwork?.toString()
            ?: metadata.extras?.getString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA)
                ?.let(::cleanPrefix) ?: metadata.artworkUri?.toString()
        if (now() >= expires) expires = now() + 24 * 60 * 60 * 1000L
        val existingProviderUri = selectedArtwork?.takeIf { it.authority == ArtworkContentProvider.AUTHORITY }
            ?: metadata.artworkUri?.takeIf { it.authority == ArtworkContentProvider.AUTHORITY }
        val observation = observeArtwork(ownsArtwork, source, existingProviderUri)
        val rejectedProvider = existingProviderUri != null && observation?.refreshedProviderUri == null
        val providerArtworkUri = if (observation == null || rejectedProvider) null
            else sessionArtworkUri(observation, source, currentItem, mediaId)
        return displayMetadata(metadata, currentItem, mediaId, hasLoadedTrack, providerArtworkUri, !ownsArtwork || rejectedProvider)
    }

    private fun observeArtwork(ownsArtwork: Boolean, source: String?, existingProviderUri: Uri?): ArtworkObservation? {
        val observation = if (ownsArtwork) artworkObservation(source, existingProviderUri) else null
        if (observation?.source != observedArtwork?.source || observation?.providerUri != observedArtwork?.providerUri) {
            observedArtwork = observation
        }
        return observation
    }

    private fun sessionIdentity(
        currentItem: MediaItem?,
        upstream: MediaMetadata,
        activeProfile: String,
    ): MediaMetadata {
        val identity = currentItem?.mediaMetadata?.takeIf {
            it.extras?.getBoolean(COMMITTED_TRACK_IDENTITY_EXTRA) == true
        }
        return when {
            identity == null -> upstream
            activeProfile != identityProfile -> upstream.withoutPreviousCredit(identity)
            else -> upstream.buildUpon()
                .setTitle(identity.title)
                .setArtist(identity.artist)
                .setAlbumTitle(identity.albumTitle)
                .setExtras(Bundle(upstream.extras ?: Bundle()).apply { identity.extras?.let(::putAll) })
                .build()
        }
    }

    private fun sessionArtworkUri(
        observation: ArtworkObservation,
        source: String?,
        currentItem: MediaItem?,
        mediaId: String?,
    ): Uri? {
        return source?.takeIf { currentItem != null }?.let { remote ->
            ArtworkContentProvider.uriForRemote(remote, profile, square, observation.sourceRevision, expires)
        } ?: observation.refreshedProviderUri
            ?: mediaId?.let { id -> source?.let { localArtworkUri(id, it) } }
            ?: mediaId?.takeIf {
                LocalArtworkRules.needsProviderArtwork(it, source, ArtworkContentProvider.AUTHORITY)
            }?.let { ArtworkContentProvider.scopedUriFor(appContext(), profile, LocalArtworkRules.songIdOf(it)) }
    }

    private fun displayMetadata(
        metadata: MediaMetadata,
        currentItem: MediaItem?,
        mediaId: String?,
        hasLoadedTrack: Boolean,
        providerArtworkUri: Uri?,
        clearArtwork: Boolean,
    ): MediaMetadata {
        val needsTitleFallback = hasLoadedTrack && SessionMetadataFallbacks.needsFallback(metadata.title)
        val needsArtistFallback = hasLoadedTrack && SessionMetadataFallbacks.needsFallback(metadata.artist)
        val declaredDuration = declaredDuration(currentItem, mediaId, metadata)
        logDuration(currentItem, mediaId, declaredDuration)
        val hasReservedDuration = metadata.extras?.containsKey(METADATA_KEY_DURATION) == true
        val recommended = currentItem?.isSmartShuffleRecommendation == true
        val explicit = metadata.sessionExplicit || currentItem?.mediaMetadata?.sessionExplicit == true
        if (providerArtworkUri == null && !clearArtwork && !needsTitleFallback && !needsArtistFallback && !recommended && !explicit &&
            declaredDuration == metadata.durationMs && !hasReservedDuration
        ) return metadata
        return buildDisplayMetadata(
            metadata, declaredDuration, hasReservedDuration, clearArtwork, providerArtworkUri,
            recommended, explicit, needsTitleFallback, needsArtistFallback,
        )
    }

    private fun declaredDuration(currentItem: MediaItem?, mediaId: String?, metadata: MediaMetadata): Long? {
        if (durationMediaId != mediaId || isCurrentMediaItemLive) {
            durationMediaId = mediaId
            knownDurationMs = null
        }
        if (mediaId != null && !isCurrentMediaItemLive) {
            duration.takeIf { it > 0 }?.let { knownDurationMs = it }
        }
        // Media3 prefers the real player duration over this declared-duration fallback.
        val declaredDuration = currentItem?.let {
            knownDurationMs
                ?: metadata.durationMs?.takeIf { it > 0 }
                ?: it.mediaMetadata.durationMs?.takeIf { duration -> duration > 0 }
                ?: SessionDurationMetadata.fromDurationText(metadata.extras?.getString("durationText"))
                ?: SessionDurationMetadata.fromDurationText(it.mediaMetadata.extras?.getString("durationText"))
                ?: ResolvedSessionDuration.forMediaId(it.mediaId)
        }?.takeUnless { isCurrentMediaItemLive }
        if (declaredDuration != null) knownDurationMs = declaredDuration
        return declaredDuration
    }

    private fun logDuration(currentItem: MediaItem?, mediaId: String?, declaredDuration: Long?) {
        if (BuildConfig.DEBUG && currentItem != null) {
            val diagnostic = "id=$mediaId state=$playbackState engineMs=$duration declaredMs=$declaredDuration " +
                "itemMs=${currentItem.mediaMetadata.durationMs} " +
                "cachedMs=${mediaId?.let(ResolvedSessionDuration::forMediaId)} live=$isCurrentMediaItemLive"
            if (diagnostic != lastDurationDiagnostic) {
                lastDurationDiagnostic = diagnostic
                Timber.tag("SessionDuration").d(diagnostic)
            }
        }
    }

    private fun buildDisplayMetadata(
        metadata: MediaMetadata,
        declaredDuration: Long?,
        hasReservedDuration: Boolean,
        clearArtwork: Boolean,
        providerArtworkUri: Uri?,
        recommended: Boolean,
        explicit: Boolean,
        needsTitleFallback: Boolean,
        needsArtistFallback: Boolean,
    ): MediaMetadata {
        return metadata.buildUpon().apply {
            setDurationMs(declaredDuration)
            // Legacy conversion applies extras last, so a reserved key could clobber the real duration.
            if (hasReservedDuration) setExtras(Bundle(metadata.extras).apply { remove(METADATA_KEY_DURATION) })
            if (clearArtwork || providerArtworkUri != null) {
                setArtworkUri(providerArtworkUri)
                setArtworkData(null, null)
            }
            if (recommended || explicit) applySessionTitle(metadata, recommended, explicit)
            else if (needsTitleFallback) setTitle(appTextResources().getString(R.string.metadata_unknown_title))
            if (needsArtistFallback) setArtist(appTextResources().getString(R.string.metadata_unknown_artist))
        }.build().visibleSessionMetadata()
    }
}

private fun MediaMetadata.withoutPreviousCredit(identity: MediaMetadata): MediaMetadata {
    if (identity.extras?.getBoolean("isArtistModified") != true) return this
    val previous = identity.artist?.toString()?.takeIf(String::isNotBlank) ?: return this
    if (artist?.toString() != previous) return this
    return buildUpon().apply {
        setArtist(null)
        if (this@withoutPreviousCredit.subtitle?.toString() == previous) setSubtitle(null)
        setExtras(this@withoutPreviousCredit.extras?.let { source ->
            Bundle(source).apply {
                remove("artistNames")
                remove("artistIds")
                remove(ARTIST_LINKED_NAMES_EXTRA)
                remove("isArtistModified")
            }
        })
    }.build()
}

internal val MediaMetadata.sessionExplicit: Boolean
    get() = extras?.getBoolean(EXPLICIT_BUNDLE_TAG) == true || extras?.getBoolean("isExplicit") == true ||
        extras?.getBoolean(EXTRAS_KEY_IS_EXPLICIT) == true ||
        title?.toString()?.withoutSmartShuffleSessionPrefix()?.startsWith("🅴 ") == true

internal fun MediaItem.withSessionDisplayTitle(): MediaItem {
    val recommended = isSmartShuffleRecommendation
    val explicit = mediaMetadata.sessionExplicit
    if (!recommended && !explicit) return this
    val displayed = mediaMetadata.buildUpon().apply {
        applySessionTitle(mediaMetadata, recommended, explicit)
    }.build()
    return buildUpon().setMediaMetadata(displayed).build()
}

private fun MediaMetadata.Builder.applySessionTitle(metadata: MediaMetadata, recommended: Boolean, explicit: Boolean) {
    val title = cleanPrefix(metadata.title?.toString().orEmpty().withoutSmartShuffleSessionPrefix())
        .takeUnless(SessionMetadataFallbacks::needsFallback) ?: appTextResources().getString(R.string.metadata_unknown_title)
    val displayedTitle = sessionTrackTitle(title, explicit, recommended)
    setTitle(displayedTitle)
    if (metadata.displayTitle != null) {
        setDisplayTitle(displayedTitle)
        setSubtitle(metadata.subtitle ?: metadata.artist)
    }
}
