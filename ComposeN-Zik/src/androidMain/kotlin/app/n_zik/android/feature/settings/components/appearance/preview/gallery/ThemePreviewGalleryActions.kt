package app.n_zik.android.feature.settings.components.appearance.preview.gallery

import java.io.File
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.feature.settings.components.appearance.preview.capture.CaptureFrame
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers

@Composable
internal fun GalleryActions(
    gallery: Map<CaptureFrame, File>,
    failed: CaptureFrame?,
    onGenerate: () -> Unit,
    onReplace: (CaptureFrame, File) -> Unit,
) {
    val context = LocalContext.current
    var replacement by remember { mutableStateOf<CaptureFrame?>(null) }
    var replacementUri by remember { mutableStateOf<Uri?>(null) }
    var replacementFailed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        replacementUri = uri
    }
    LaunchedEffect(replacementUri) {
        val uri = replacementUri ?: return@LaunchedEffect
        val target = replacement ?: return@LaunchedEffect
        try {
            val file = withContext(NzikDispatchers.DATA) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    BitmapFactory.decodeStream(input, null, options)
                }
                check(options.outWidth > 0 && options.outHeight > options.outWidth)
                check(options.outWidth.toLong() * options.outHeight <= 16_000_000)
                val image = checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    checkNotNull(BitmapFactory.decodeStream(input))
                }
                val destination = checkNotNull(gallery[target])
                val atomic = AtomicFile(destination)
                try {
                    val stream = atomic.startWrite()
                    try {
                        @Suppress("DEPRECATION")
                        check(image.compress(Bitmap.CompressFormat.WEBP, 92, stream))
                        atomic.finishWrite(stream)
                    } catch (error: Exception) {
                        atomic.failWrite(stream)
                        throw error
                    }
                } finally {
                    image.recycle()
                }
                destination
            }
            onReplace(target, file)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemePreview").w("Image replacement failed (%s)", error.javaClass.simpleName)
            replacementFailed = true
        } finally {
            replacementUri = null
            replacement = null
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().appearanceBackground().statusBarsPadding().navigationBarsPadding(),
    ) {
        item {
            HeaderWithIcon(
                title = stringResource(R.string.theme_store_title),
                iconId = R.drawable.color_palette,
                enabled = false,
                showIcon = true,
                modifier = Modifier,
                onClick = {},
            )
            SettingsDescription(
                text = stringResource(R.string.theme_preview_gallery_description),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        item {
            SettingsSectionCard(
                title = stringResource(R.string.theme_store_preview_section),
                icon = R.drawable.color_palette,
                content = {
                    ButtonRow(listOf(DialogButton(stringResource(R.string.theme_preview_generate), onGenerate)))
                    if (failed != null) PreviewText(stringResource(R.string.theme_preview_scene_failed, failed.name))
                    if (replacementFailed) PreviewText(stringResource(R.string.theme_preview_replacement_failed))
                },
            )
        }
        items(gallery.entries.toList(), key = { it.key.name }) { (target, file) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                PreviewText(target.name)
                ImageCacheFactory.LocalAsyncImage(
                    model = file,
                    contentDescription = target.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    cacheKey = "${file.absolutePath}:${file.lastModified()}",
                    fallback = null,
                    shape = null,
                )
                ButtonRow(listOf(DialogButton(stringResource(R.string.theme_preview_replace), {
                    replacementFailed = false
                    replacement = target
                    picker.launch("image/*")
                })))
            }
        }
    }
}

@Composable
private fun PreviewText(text: String) {
    BasicText(text, style = typography().s.copy(color = colorPalette().text))
}
