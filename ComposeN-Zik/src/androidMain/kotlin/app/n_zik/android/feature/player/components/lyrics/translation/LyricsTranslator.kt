package app.n_zik.android.feature.player.components.lyrics.translation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsTextVariants
import app.n_zik.android.feature.player.components.lyrics.rendering.alignLyricsResponse
import app.n_zik.android.feature.player.components.lyrics.rendering.buildRomanizationRequest
import app.n_zik.android.feature.player.components.lyrics.rendering.formatAlignedLyricsLine
import app.n_zik.android.feature.player.components.lyrics.rendering.lyricsResponseMatchesSource
import app.n_zik.android.feature.player.components.lyrics.rendering.normalizeLyricsResponse
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Updates the plain lyrics with the selected translation and romanization. */
@Composable
internal fun PrepareUnsyncedLyrics(
    output: MutableState<LyricsTextVariants<String>?>,
    textToTranslate: String,
    romanizationEnabled: Boolean,
    translateEnabled: Boolean,
    translator: Translator,
    destinationLanguage: Language = Language.AUTO
) {
    val offlineMode = OfflineMode.rememberEnabled().value
    LaunchedEffect(romanizationEnabled, textToTranslate, destinationLanguage, translateEnabled, offlineMode, translator) {
        if (offlineMode || textToTranslate.isBlank() || (!translateEnabled && !romanizationEnabled)) {
            output.value = LyricsTextVariants(textToTranslate)
            return@LaunchedEffect
        }
        if (translateEnabled && textToTranslate.isNotEmpty()) {
            withContext(NzikDispatchers.UI) {
                Toaster.i(R.string.lyrics_translation_in_progress_message)
            }
        }
        val result = withContext(NzikDispatchers.DATA) {
            try {
                val romanizationOnly = !translateEnabled
                val originalLines = textToTranslate.lines()
                val firstRequestedRow = if (romanizationOnly) originalLines.indexOfFirst(String::isNotBlank) else 0
                val requestedLines = if (romanizationOnly) {
                    // The provider drops outer blank lines. Preserve them in the display.
                    val lastRequestedRow = originalLines.indexOfLast(String::isNotBlank)
                    originalLines.subList(firstRequestedRow, lastRequestedRow + 1)
                } else {
                    originalLines
                }
                val requestText = if (romanizationOnly) buildRomanizationRequest(requestedLines) else textToTranslate

                val helperTranslation = translator.translate(requestText, Language.CHINESE_TRADITIONAL, Language.AUTO)
                val helperMatchesSource = lyricsResponseMatchesSource(
                    source = helperTranslation.sourceText,
                    translated = helperTranslation.translatedText,
                    romanizationOnly = romanizationOnly,
                )
                val destLanguage = when {
                    destinationLanguage != Language.AUTO -> destinationLanguage
                    helperMatchesSource -> Language.CHINESE_TRADITIONAL
                    else -> helperTranslation.sourceLanguage
                }
                val mainTranslation = translator.translate(requestText, destLanguage, Language.AUTO)
                val sourcePronunciation = if (helperMatchesSource) {
                    helperTranslation.sourcePronunciation
                } else {
                    mainTranslation.sourcePronunciation
                }
                val response = when {
                    translateEnabled && romanizationEnabled ->
                        mainTranslation.translatedPronunciation?.takeUnless(String::isBlank)
                            ?: mainTranslation.translatedText
                    translateEnabled -> mainTranslation.translatedText
                    else -> sourcePronunciation
                }

                val supportsSecondLine = !translateEnabled || mainTranslation.sourceText != mainTranslation.translatedText
                val responseRows = alignLyricsResponse(response, requestedLines.size)
                fun renderAligned(showSecondLine: Boolean): String {
                    if (responseRows == null) return textToTranslate
                    return originalLines.mapIndexed { index, original ->
                        val replacement = responseRows.getOrNull(index - firstRequestedRow)
                        formatAlignedLyricsLine(original, replacement, showSecondLine)
                    }.joinToString("\n")
                }
                val single = if (romanizationOnly) {
                    renderAligned(showSecondLine = false)
                } else {
                    response?.takeUnless(String::isBlank)?.let(::normalizeLyricsResponse) ?: textToTranslate
                }
                val second = if (supportsSecondLine) renderAligned(showSecondLine = true) else single
                LyricsTextVariants(single, second)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Timber.tag("LyricsTranslator").e(e, "Unsynchronized lyrics translation failed")
                null
            }
        }
        output.value = result ?: LyricsTextVariants(textToTranslate)

        withContext(NzikDispatchers.UI) {
            if (textToTranslate.isNotEmpty()) {
                if (result != null && translateEnabled) {
                    Toaster.s(R.string.lyrics_translation_success_message)
                } else if (translateEnabled) {
                    Toaster.e(R.string.lyrics_translation_failed_message)
                }
            }
        }
    }
}
