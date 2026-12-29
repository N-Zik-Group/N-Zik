package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.content.Context
import android.net.Uri
import android.util.Size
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.loading.ShimmerTransition
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingShape
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreText
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard

@Composable
internal fun CreatorLoadingCards(
    transition: ShimmerTransition,
    loading: Boolean,
    login: String,
) {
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
}

@Composable
internal fun rememberCreatorAvatar(
    catalog: ThemeStoreCatalog,
    profileState: State<CreatorProfile?>,
    avatar: String?,
    id: Long,
): State<CreatorImageResolution> {
    return key(catalog, profileState.value, avatar) {
        produceState(CreatorImageResolution()) {
            val profile = profileState.value
            val model = if (avatar != null) avatar.takeIf(String::isNotEmpty)?.let(Uri::parse)
            else profile?.let { creatorEditorImage(catalog, it, it.avatar) }
            value = CreatorImageResolution(model ?: "https://avatars.githubusercontent.com/u/$id?s=256", false)
        }
    }
}

@Composable
internal fun rememberCreatorBanner(
    catalog: ThemeStoreCatalog,
    profileState: State<CreatorProfile?>,
    banner: String?,
): State<CreatorImageResolution> {
    return key(catalog, profileState.value, banner) {
        produceState(CreatorImageResolution()) {
            val profile = profileState.value
            val model = if (banner != null) banner.takeIf(String::isNotEmpty)?.let(Uri::parse)
            else profile?.let { creatorEditorImage(catalog, it, it.banner) }
            value = CreatorImageResolution(model, false)
        }
    }
}

internal fun CoroutineScope.cropCreatorImage(
    context: Context,
    id: Long,
    imageCleanup: CreatorDraftImageCleanup?,
    uri: Uri?,
    size: Size,
    onSelected: (String) -> Unit,
) {
    if (uri == null) return
    launch {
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

@Composable
internal fun CreatorPreviewCard(
    transition: ShimmerTransition,
    id: Long,
    login: String,
    shimmer: Boolean,
    displayName: String,
    description: String,
    avatar: String?,
    banner: String?,
    avatarImage: CreatorImageResolution,
    bannerImage: CreatorImageResolution,
) {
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
}
