package app.n_zik.android.feature.library.playlists.screen.header

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.configuration.contentTranslationChoices
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.glass.controls.GlassDescriptionExpansion
import app.n_zik.android.design.glass.controls.GlassDescriptionTranslate
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.styling.align
import app.n_zik.android.design.styling.color
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun OnlinePlaylistDescription(
    description: String,
    showSongPlaceholders: Boolean,
    translator: Translator,
    languageDestination: Language?,
    translateEnabledState: MutableState<Boolean>,
    showTranslateLanguageDialogState: MutableState<Boolean>,
    otherLanguageAppState: MutableState<Languages>,
) {
    val translateEnabled by translateEnabledState

    var isDescriptionExpanded by remember { mutableStateOf(false) }
    val attributionsIndex = description.lastIndexOf("\n\nFrom Wikipedia")
    val nonTranslatedText = if (attributionsIndex == -1) description
    else description.substring(0, attributionsIndex)

    val translationTarget = languageDestination.takeIf { translateEnabled }
    var translatedText by remember(nonTranslatedText, translationTarget) {
        mutableStateOf<String?>(null)
    }
    if (translationTarget != null && !showSongPlaceholders) {
        LaunchedEffect(nonTranslatedText, translationTarget) {
            translatedText = translatePlaylistDescription(translator, nonTranslatedText, translationTarget)
        }
    }

    var showMoreButton by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .animateContentSize()
            .clip(uiRoundnessShape())
            .clickable(enabled = showMoreButton || isDescriptionExpanded) { isDescriptionExpanded = !isDescriptionExpanded }
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            PlaylistTranslationControls(translateEnabledState, showTranslateLanguageDialogState, otherLanguageAppState)

            ShimmerSlot(showSongPlaceholders, placeholder = {
                MeasuredMetadataPlaceholder("“", typography().xxl.semiBold, Modifier.offset(y = (-8).dp))
            }) {
                BasicText(
                    text = "“",
                    style = typography().xxl.semiBold,
                    modifier = Modifier.offset(y = (-8).dp)
                )
            }

            Box(Modifier.weight(1f)) {
                ShimmerSlot(showSongPlaceholders, placeholder = {
                    MeasuredMetadataPlaceholder(
                        text = translatedText ?: nonTranslatedText,
                        style = typography().xs.secondary.align(TextAlign.Justify),
                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }) {
                    BasicText(
                        text = translatedText ?: nonTranslatedText,
                        style = typography().xs.secondary.align(TextAlign.Justify),
                        maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                        onTextLayout = { textLayoutResult ->
                            if (textLayoutResult.hasVisualOverflow) {
                                showMoreButton = true
                            } else if (!isDescriptionExpanded) {
                                showMoreButton = false
                            }
                        }
                    )
                }
            }

            Box(Modifier.align(Alignment.Bottom)) {
                ShimmerSlot(showSongPlaceholders, placeholder = {
                    MeasuredMetadataPlaceholder("”", typography().xxl.semiBold, Modifier.offset(y = 4.dp))
                }) {
                    BasicText(
                        text = "”",
                        style = typography().xxl.semiBold,
                        modifier = Modifier.offset(y = 4.dp)
                    )
                }
            }
        }

        PlaylistDescriptionFooter(showMoreButton, showSongPlaceholders, isDescriptionExpanded, attributionsIndex) {
            isDescriptionExpanded = !isDescriptionExpanded
        }
    }
}

private suspend fun translatePlaylistDescription(
    translator: Translator,
    nonTranslatedText: String,
    translationTarget: Language,
): String? = withContext(NzikDispatchers.DATA) {
    try {
        translator.translate(
            nonTranslatedText,
            translationTarget,
            Language.AUTO
        ).translatedText.takeIf { it.isNotBlank() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("PlaylistSongList").e(e, "Failed to translate text")
        null
    }
}

@Composable
private fun PlaylistTranslationControls(
    translateEnabledState: MutableState<Boolean>,
    showTranslateLanguageDialogState: MutableState<Boolean>,
    otherLanguageAppState: MutableState<Languages>,
) {
    var translateEnabled by translateEnabledState
    var showTranslateLanguageDialog by showTranslateLanguageDialogState
    var otherLanguageApp by otherLanguageAppState

    GlassDescriptionTranslate(
        color = if (translateEnabled) colorPalette().text else colorPalette().textDisabled,
        onClick = { translateEnabled = !translateEnabled },
        onLongClick = { showTranslateLanguageDialog = true },
    ) {
        IconButton(
            icon = R.drawable.translate,
            color = if (translateEnabled) colorPalette().text else colorPalette().textDisabled,
            enabled = true,
            contentDescription = stringResource(R.string.common_action_translate),
            onLongClickLabel = stringResource(R.string.library_action_choose_translation_language),
            modifier = Modifier.padding(all = 8.dp).size(18.dp).clip(uiRoundnessShape()),
            onClick = { translateEnabled = !translateEnabled },
            onLongClick = { showTranslateLanguageDialog = true }
        )
    }

    DialogPresence(visible = showTranslateLanguageDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.common_translation_title),
            selectedValue = otherLanguageApp,
            onValueSelected = {
                otherLanguageApp = it
                translateEnabled = it.translatorLanguage != Language.ENGLISH
                showTranslateLanguageDialog = false
            },
            valueText = { it.text },
            values = contentTranslationChoices,
            onDismiss = { showTranslateLanguageDialog = false }
        )
    }
}

@Composable
private fun ColumnScope.PlaylistDescriptionFooter(
    showMoreButton: Boolean,
    showSongPlaceholders: Boolean,
    isDescriptionExpanded: Boolean,
    attributionsIndex: Int,
    onToggle: () -> Unit,
) {
    if (showMoreButton || isDescriptionExpanded) {
        GlassDescriptionExpansion(
            label = stringResource(if (isDescriptionExpanded) R.string.common_action_show_less else R.string.common_action_show_more),
            onClick = onToggle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }

    if (!showSongPlaceholders && isDescriptionExpanded && attributionsIndex != -1) {
        BasicText(
            text = stringResource(R.string.metadata_wikipedia_attribution),
            style = typography().xxs
                .color(colorPalette().textDisabled)
                .align(TextAlign.Start),
            modifier = Modifier.padding(top = 8.dp, start = 8.dp)
        )
    }
}
