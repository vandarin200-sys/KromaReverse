package com.example.engine.data

import java.text.Normalizer
import kotlin.math.roundToInt

data class FinderFont(val id: Long, val name: String)

data class FinderFamily(
    val id: Long,
    val family: String,
    val defaultFontId: Long?,
    val fonts: List<FinderFont>
) {
    val defaultFont: FinderFont? get() = fonts.firstOrNull { it.id == defaultFontId } ?: fonts.firstOrNull()
}

data class FinderMatch(val family: FinderFamily, val font: FinderFont, val score: Int) {
    /** True when the file is the one the style asks for, not merely a look-alike. */
    val exact: Boolean get() = score >= FontFinderMatcher.EXACT_SCORE
}

/**
 * Kotlin port of `app_src/fontFinderMatch.js` from TypeR (https://github.com/ScanR/TypeR),
 * MIT License, Copyright (c) 2017 Swirt.
 *
 * A requested name rarely equals the catalog family name, so several searches are tried,
 * from the exact name to shorter cleaned-up ones, and every result is scored.
 */
object FontFinderMatcher {
    const val EXACT_SCORE = 95
    private const val SAME_FAMILY_SCORE = 90
    private const val MIN_SCORE = 70
    private const val MAX_QUERIES = 5
    private const val MIN_QUERY_LENGTH = 4

    private val noiseTokens = setOf("bb", "std", "pro", "lt", "mt", "ot", "tt", "otf", "ttf", "regular")
    private val noisePattern = Regex("^w\\d\\d$")
    private val leadingNoise = setOf("cc")
    private val styleSuffix = Regex(
        "^(regular|reg|bold|bd|italic|ital|it|oblique|obl|light|lt|medium|med|semi|demi|extra|ultra|" +
            "black|blk|heavy|thin|book|roman|condensed|cond|narrow|wide|expanded|plain|normal|mt|ps)+$"
    )
    private val generic = setOf("arial", "sansserif", "serif", "monospace")

    /** Fonts every device can stand in for; never reported as missing. */
    fun isGeneric(name: String): Boolean = compact(name) in generic

    fun compact(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .replace(Regex("(\\.(otf|ttf|ttc|woff2?))+$"), "")
            .replace(Regex("[^a-z0-9]"), "")

    fun stripStyleSuffix(name: String): String {
        val value = name.trim()
        val dash = value.lastIndexOf('-')
        if (dash <= 0) return value
        return if (styleSuffix.matches(compact(value.substring(dash + 1)))) value.substring(0, dash) else value
    }

    fun splitWords(name: String): List<String> =
        name.replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
            .replace(Regex("([A-Za-z]{2,}?)(W\\d\\d)\\b"), "$1 $2")
            .split(Regex("[\\s_\\-.]+"))
            .filter { it.isNotEmpty() }

    private fun dropNoise(words: List<String>): List<String> {
        val kept = words.filterNot {
            val lower = it.lowercase()
            lower in noiseTokens || noisePattern.matches(lower)
        }.toMutableList()
        if (kept.size > 1 && kept.first().lowercase() in leadingNoise) kept.removeAt(0)
        while (kept.size > 1 && styleSuffix.matches(compact(kept.last()))) kept.removeAt(kept.lastIndex)
        return kept
    }

    private fun coreName(name: String): String =
        compact(dropNoise(splitWords(stripStyleSuffix(name))).joinToString(""))

    /** Searches to run, most precise first. */
    fun buildSearchQueries(name: String): List<String> {
        val base = stripStyleSuffix(name)
        val words = dropNoise(splitWords(base))
        val candidates = listOf(base, words.joinToString(" ")) +
            (words.size - 1 downTo 1).map { words.take(it).joinToString(" ") }
        return candidates.map { it.trim() }
            .filter { compact(it).length >= MIN_QUERY_LENGTH }
            .distinctBy { compact(it) }
            .take(MAX_QUERIES)
    }

    /** Sørensen–Dice coefficient over letter pairs, 0..1. */
    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val pairs = a.windowed(2).groupingBy { it }.eachCount().toMutableMap()
        var common = 0
        b.windowed(2).forEach { pair ->
            val count = pairs[pair] ?: 0
            if (count > 0) {
                pairs[pair] = count - 1
                common++
            }
        }
        return 2.0 * common / (a.length + b.length - 2)
    }

    private fun approximateScore(core: String, candidate: String): Int {
        if (core.isEmpty() || candidate.isEmpty()) return 0
        val shorter = if (core.length <= candidate.length) core else candidate
        val longer = if (shorter == core) candidate else core
        val ratio = shorter.length.toDouble() / longer.length
        var score = 0
        if (longer.startsWith(shorter) && ratio >= 0.65) score = 80
        else if (longer.contains(shorter) && ratio >= 0.75) score = 80
        val dice = similarity(core, candidate)
        if (dice >= 0.85) score = maxOf(score, (dice * 85).roundToInt())
        return score
    }

    fun pickBestMatch(name: String, families: List<FinderFamily>): FinderMatch? {
        val wanted = compact(name)
        val base = compact(stripStyleSuffix(name))
        val core = coreName(name)
        var best: FinderMatch? = null
        for (family in families) {
            var score = 0
            var font: FinderFont? = null
            fun consider(value: Int, candidate: FinderFont?) {
                if (value > score && candidate != null) {
                    score = value
                    font = candidate
                }
            }
            fun coreScore(candidate: String): Int = when {
                core.isEmpty() -> 0
                core == candidate -> SAME_FAMILY_SCORE
                else -> approximateScore(core, candidate)
            }
            for (f in family.fonts) {
                if (wanted.isNotEmpty() && compact(f.name) == wanted) consider(100, f)
                if (base.isNotEmpty() && compact(stripStyleSuffix(f.name)) == base) consider(EXACT_SCORE, f)
                consider(coreScore(coreName(f.name)), f)
            }
            consider(coreScore(coreName(family.family)), family.defaultFont)
            val chosen = font ?: continue
            if (score < MIN_SCORE) continue
            val current = best
            // Ties go to the shorter family name.
            if (current == null || score > current.score ||
                (score == current.score && family.family.length < current.family.family.length)
            ) {
                best = FinderMatch(family, chosen, score)
            }
        }
        return best
    }

    /** The first exact match wins; after an approximate one, one more query is tried. */
    fun findMatch(name: String, search: (String) -> List<FinderFamily>): FinderMatch? {
        val queries = buildSearchQueries(name)
        var best: FinderMatch? = null
        var bestQuery = -1
        var i = 0
        while (i < queries.size && (bestQuery < 0 || i <= bestQuery + 1)) {
            val match = pickBestMatch(name, search(queries[i]))
            if (match != null) {
                if (match.exact) return match
                val current = best
                if (current == null || match.score > current.score) {
                    if (current == null) bestQuery = i
                    best = match
                }
            }
            i++
        }
        return best
    }
}
