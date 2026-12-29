package app.n_zik.android.feature.player.components.lyrics.karaoke

import java.util.TreeMap
import kotlin.math.roundToLong

import androidx.compose.runtime.Immutable

import app.n_zik.android.feature.player.components.lyrics.fetching.LYRICSFILE_WORD_TIMINGS_PREFIX
import app.n_zik.android.feature.player.components.lyrics.fetching.parseLyricsFileLineText
import app.n_zik.android.feature.player.components.lyrics.fetching.unescapeLyricsFileWord

/** Word timing and character offset in the displayed line. */
@Immutable
data class KaraokeWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val charStartIndex: Int = 0,
    val hasExplicitEnd: Boolean = true
)

/** A timed line with optional voice and backing-vocal placement. */
@Immutable
data class KaraokeLine(
    val timeMs: Long,
    val text: String,
    val words: List<KaraokeWord>,
    val agent: String? = null,
    val isBackground: Boolean = false,
    val endMs: Long? = null
)

/** Parses extended LRC including multiline word timings and escaped imported text. */
fun parseKaraokeLrc(text: String, preserveText: Boolean = false): List<KaraokeLine> {
    val lines = if (preserveText) text.lines() else text.trim().lines()
    val result = mutableListOf<KaraokeLine>()

    val agentRegex = Regex("\\{agent:([^}]+)\\}")
    val bgRegex = Regex("\\{bg\\}")

    var i = 0
    while (i < lines.size) {
        val line = parseKaraokeHeader(lines[i], preserveText, agentRegex, bgRegex)
        if (line != null) {
            if (i + 1 < lines.size && lines[i + 1].trim().startsWith("<")) {
                val (words, lastLine) = readKaraokeWords(lines, i + 1, line.text)
                i = lastLine
                result.add(line.copy(words = words))
            } else {
                result.add(line)
            }
        }
        i++
    }
    return result
}

private fun parseKaraokeHeader(line: String, preserveText: Boolean, agentRegex: Regex, bgRegex: Regex): KaraokeLine? {
    if (!line.startsWith("[")) return null
    val closeBracket = line.indexOf(']')
    if (closeBracket < 0) return null
    val timeStr = line.substring(1, closeBracket)
    var lineText = line.substring(closeBracket + 1)
    val importedLine = parseLyricsFileLineText(lineText)
    val agentMatch = if (importedLine == null) agentRegex.find(lineText) else null
    val agent = agentMatch?.groupValues?.get(1)
    if (agentMatch != null) {
        lineText = lineText.replaceFirst(agentRegex, "")
    }
    val isBg = importedLine == null && bgRegex.containsMatchIn(lineText)
    if (isBg) {
        lineText = lineText.replaceFirst(bgRegex, "")
    }

    val untaggedText = importedLine?.text ?: lineText
    val cleanText = if (preserveText) untaggedText else untaggedText.trim()
    val timeMs = parseLrcTime(timeStr)
    if (timeMs == null) return null
    return KaraokeLine(timeMs, cleanText, emptyList(), agent, isBg, importedLine?.endMs)
}

private fun readKaraokeWords(lines: List<String>, start: Int, cleanText: String): Pair<List<KaraokeWord>, Int> {
    val wordsRawBuilder = StringBuilder()
    var i = start
    while (i < lines.size) {
        val lineTrim = lines[i].trim()
        wordsRawBuilder.append(lineTrim)
        if (lineTrim.endsWith(">")) {
            break
        }
        i++
    }
    return alignKaraokeWords(cleanText, parseWordTimings(wordsRawBuilder.toString())) to i
}

internal fun alignKaraokeWords(text: CharSequence, words: List<KaraokeWord>): List<KaraokeWord> {
    var cursor = 0
    var misses: MutableSet<String>? = null
    var lastStarts: Map<String, Int>? = null
    return words.mapIndexed { index, word ->
        if (word.text.length > text.length - cursor) return@mapIndexed word
        if (word.text.isNotEmpty() && (lastStarts?.get(word.text) ?: Int.MAX_VALUE) < cursor) return@mapIndexed word
        if (misses?.contains(word.text) == true) return@mapIndexed word
        val start = text.indexOf(word.text, cursor)
        if (start >= 0) {
            cursor = start + word.text.length
            word.copy(charStartIndex = start)
        } else {
            // The cursor only advances. A miss remains absent even for words outside the trie budget.
            val absent = misses ?: linkedSetOf<String>().also { misses = it }
            if (absent.size == MAX_MISSED_WORDS) absent.remove(absent.first())
            absent.add(word.text)
            if (absent.size == 2 && words.lastIndex - index > 2) {
                lastStarts = lastWordStarts(text, cursor, words.subList(index + 1, words.size))
            }
            word
        }
    }
}

// Bound trie memory independently of imported file size. Other words keep exact sequential matching.
private const val MAX_WORD_INDEX_CHARS = 8192
private const val MAX_MISSED_WORDS = 64

private class WordPrefix {
    val children = mutableMapOf<Char, WordPrefix>()
    var suffix: WordPrefix? = null
    var lastEnd = -1

    fun advance(char: Char): WordPrefix {
        var prefix = this
        while (true) {
            prefix.children[char]?.let { return it }
            prefix = prefix.suffix ?: return prefix
        }
    }
}

/** Aho-Corasick finds the last possible start for each remaining word in one scan. */
private fun lastWordStarts(text: CharSequence, cursor: Int, words: List<KaraokeWord>): Map<String, Int> {
    val root = WordPrefix()
    val terminals = mutableMapOf<String, WordPrefix>()
    var budget = MAX_WORD_INDEX_CHARS
    for (word in words) {
        val token = word.text
        if (token.isEmpty() || token.length > budget || token.length > text.length - cursor || token in terminals) continue
        budget -= token.length
        terminals[token] = token.fold(root) { prefix, char -> prefix.children.getOrPut(char, ::WordPrefix) }
    }
    if (terminals.isEmpty()) return emptyMap()
    val prefixes = mutableListOf(root)
    var head = 0
    while (head < prefixes.size) {
        val prefix = prefixes[head++]
        for ((char, child) in prefix.children) {
            child.suffix = prefix.suffix?.advance(char) ?: root
            prefixes.add(child)
        }
    }
    var match = root
    for (index in cursor until text.length) {
        match = match.advance(text[index])
        match.lastEnd = index + 1
    }
    // A longer match also ends every suffix represented by its failure links.
    for (index in prefixes.lastIndex downTo 1) {
        val prefix = prefixes[index]
        val suffix = checkNotNull(prefix.suffix)
        suffix.lastEnd = maxOf(suffix.lastEnd, prefix.lastEnd)
    }
    return terminals.mapValues { (word, prefix) -> prefix.lastEnd - word.length }
}

private val karaokeTimestamp = Regex("""(\d{1,9}):([0-5]\d)(?:[.:](\d{1,3}))?""")

private fun parseLrcTime(timeStr: String): Long? {
    val match = karaokeTimestamp.matchEntire(timeStr) ?: return null
    val (minutes, seconds, fraction) = match.destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
}

private fun parseWordTimings(line: String): List<KaraokeWord> {
    val imported = line.startsWith(LYRICSFILE_WORD_TIMINGS_PREFIX)
    val content = line.removePrefix(if (imported) LYRICSFILE_WORD_TIMINGS_PREFIX else "<").removeSuffix(">")
    if (content.isBlank()) return emptyList()

    return content.split("|").mapNotNull { part ->
        // A word itself can contain colons.
        val lastColon = part.lastIndexOf(':')
        if (lastColon < 0) return@mapNotNull null
        val secondLastColon = part.lastIndexOf(':', lastColon - 1)
        if (secondLastColon < 0) return@mapNotNull null

        val encodedWordText = part.substring(0, secondLastColon)
        val wordText = if (imported) unescapeLyricsFileWord(encodedWordText) else encodedWordText
        val endField = part.substring(lastColon + 1)
        val inferredEnd = imported && endField.endsWith('~')
        val startSec = part.substring(secondLastColon + 1, lastColon).toDoubleOrNull()
        val endSec = (if (inferredEnd) endField.dropLast(1) else endField).toDoubleOrNull()
        if (startSec == null || endSec == null || !startSec.isFinite() || !endSec.isFinite()) return@mapNotNull null
        KaraokeWord(
            text = wordText,
            startMs = (startSec * 1000).roundToLong(),
            endMs = (endSec * 1000).roundToLong(),
            hasExplicitEnd = !inferredEnd
        )
    }
}

/** Finds the initial and per-line gaps, keeping one interval indicator during overlapping duet gaps. */
fun computeKaraokeGapWindows(lines: List<KaraokeLine>): Pair<Pair<Long, Long>?, Map<Int, Pair<Long, Long>>> {
    val firstStart = lines.firstOrNull { !it.isBackground }?.timeMs ?: 0L
    val initialGapWindow = if (firstStart > 3000L) Pair(0L, firstStart - 650L) else null

    val gaps = mutableMapOf<Int, Pair<Long, Long>>()
    val laterEnds = TreeMap<Long, Long>()
    var nextStart: Long? = null
    for (index in lines.indices.reversed()) {
        val line = lines[index]
        if (line.isBackground) continue
        val next = nextStart ?: (line.timeMs + 10000L)
        nextStart = line.timeMs
        val start = line.words.maxOfOrNull { it.endMs } ?: (line.timeMs + 2000L)
        if (next - start <= 2500L) continue
        val end = next - 650L
        // Prefix maxima of later windows allow unsorted input. Touching edges do not overlap.
        if ((laterEnds.lowerEntry(end)?.value ?: Long.MIN_VALUE) <= start) gaps[index] = start to end

        // Even a discarded window can hide an earlier one.
        if ((laterEnds.floorEntry(start)?.value ?: Long.MIN_VALUE) >= end) continue
        laterEnds[start] = end
        while (true) {
            val dominated = laterEnds.higherEntry(start) ?: break
            if (dominated.value > end) break
            laterEnds.remove(dominated.key)
        }
    }

    return initialGapWindow to
        gaps.entries
            .toList()
            .asReversed()
            .associate { it.toPair() }
}
