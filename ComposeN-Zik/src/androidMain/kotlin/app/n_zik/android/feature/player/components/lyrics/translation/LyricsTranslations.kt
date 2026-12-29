package app.n_zik.android.feature.player.components.lyrics.translation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsTextTransition
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsTextVariants
import app.n_zik.android.feature.player.components.lyrics.rendering.alignLyricsResponse
import app.n_zik.android.feature.player.components.lyrics.rendering.buildRomanizationRequest
import app.n_zik.android.feature.player.components.lyrics.rendering.formatAlignedLyricsLine
import app.n_zik.android.feature.player.components.lyrics.rendering.lyricsResponseMatchesSource
import app.n_zik.android.feature.player.components.lyrics.rendering.rememberLyricsTextTransition

internal data class PreparedLyricsRows(
    val rows: Map<Int, String> = emptyMap(),
    val showSecondLine: Boolean = false,
)

@Composable
internal fun <T> rememberLyricsTranslations(
    lines: List<T>,
    showSecondLine: Boolean,
    translateEnabled: Boolean,
    romanizationEnabled: Boolean,
    languageDestination: Language,
    translator: Translator,
    logTag: String,
    textOf: (T) -> String,
): LyricsTextTransition<PreparedLyricsRows> {
    val original = remember { PreparedLyricsRows() }
    val offlineMode = OfflineMode.rememberEnabled().value
    val enabled = !offlineMode && (translateEnabled || romanizationEnabled)
    var prepared by remember(lines, translateEnabled, romanizationEnabled, languageDestination, offlineMode, translator) {
        mutableStateOf<LyricsTextVariants<PreparedLyricsRows>?>(null)
    }

    LaunchedEffect(lines, translateEnabled, romanizationEnabled, languageDestination, offlineMode, translator) {
        if (!enabled) return@LaunchedEffect

        val result = withContext(NzikDispatchers.DATA) {
            val linesToTranslate = lines.mapIndexedNotNull { index, line ->
                textOf(line).trim().takeIf(String::isNotEmpty)?.let { index to it }
            }
            if (linesToTranslate.isEmpty()) return@withContext LyricsTextVariants(original)

            if (translateEnabled) {
                withContext(NzikDispatchers.UI) {
                    Toaster.i(R.string.lyrics_translation_in_progress_message)
                }
            }

            try {
                translateTimedRows(linesToTranslate, translator, languageDestination, translateEnabled, romanizationEnabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Timber.tag(logTag).e(e, "Timed lyrics translation failed")
                null
            }
        }

        prepared = result ?: LyricsTextVariants(original)
        if (translateEnabled) {
            if (result != null) {
                Toaster.s(R.string.lyrics_translation_success_message)
            } else {
                Toaster.e(R.string.lyrics_translation_failed_message)
            }
        }
    }
    return rememberLyricsTextTransition(lines, original, if (enabled) prepared?.select(showSecondLine) else original)
}

private suspend fun translateTimedRows(
    linesToTranslate: List<Pair<Int, String>>,
    translator: Translator,
    languageDestination: Language,
    translateEnabled: Boolean,
    romanizationEnabled: Boolean,
): LyricsTextVariants<PreparedLyricsRows>? {
    val romanizationOnly = !translateEnabled
    val requestText = if (romanizationOnly) {
        buildRomanizationRequest(linesToTranslate.map { it.second })
    } else {
        linesToTranslate.joinToString("\n") { it.second }
    }

    val (response, sourcePronunciation, supportsSecondLine) = translateLyricsRequest(
        translator, requestText, languageDestination, translateEnabled, romanizationEnabled,
    )
    val responseRows = alignLyricsResponse(response, linesToTranslate.size)
    val primaryRows = if (supportsSecondLine && translateEnabled && romanizationEnabled) {
        alignLyricsResponse(sourcePronunciation, linesToTranslate.size)
    } else {
        null
    }
    if (responseRows == null) return null
    return timedVariants(linesToTranslate, responseRows, primaryRows, supportsSecondLine)
}

private fun timedVariants(
    linesToTranslate: List<Pair<Int, String>>,
    responseRows: List<String>,
    primaryRows: List<String>?,
    supportsSecondLine: Boolean,
): LyricsTextVariants<PreparedLyricsRows> {
    val singleLine = buildMap {
        linesToTranslate.forEachIndexed { responseIndex, (sentenceIndex, sourceText) ->
            val replacement = responseRows[responseIndex]
            if (replacement.isNotBlank() && replacement != sourceText) put(sentenceIndex, replacement)
        }
    }
    val single = PreparedLyricsRows(singleLine)
    if (!supportsSecondLine) return LyricsTextVariants(single)
    val secondLine = buildMap {
        linesToTranslate.forEachIndexed { responseIndex, (sentenceIndex, sourceText) ->
            val displayed = formatAlignedLyricsLine(
                original = sourceText,
                replacement = responseRows[responseIndex],
                showSecondLine = true,
                primary = primaryRows?.get(responseIndex),
            )
            if (displayed != sourceText) put(sentenceIndex, displayed)
        }
    }
    return LyricsTextVariants(single, PreparedLyricsRows(secondLine, showSecondLine = true))
}
internal data class LyricsRequestResult(
    val response: String?,
    val sourcePronunciation: String?,
    val supportsSecondLine: Boolean,
)

internal suspend fun translateLyricsRequest(
    translator: Translator,
    requestText: String,
    languageDestination: Language,
    translateEnabled: Boolean,
    romanizationEnabled: Boolean,
): LyricsRequestResult {
    val helperTranslation = translator.translate(requestText, Language.CHINESE_TRADITIONAL, Language.AUTO)
    val helperMatchesSource = lyricsResponseMatchesSource(
        source = helperTranslation.sourceText,
        translated = helperTranslation.translatedText,
        romanizationOnly = !translateEnabled,
    )
    val destLanguage = when {
        languageDestination != Language.AUTO -> languageDestination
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

    return LyricsRequestResult(
        response, sourcePronunciation,
        !translateEnabled || mainTranslation.sourceText != mainTranslation.translatedText,
    )
}
