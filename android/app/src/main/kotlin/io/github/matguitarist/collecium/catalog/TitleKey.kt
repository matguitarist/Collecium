package io.github.matguitarist.collecium.catalog

import java.text.Normalizer
import java.util.Locale

/**
 * A title as it's compared: no accents, case, punctuation, or article in front. "Legend of Zelda, The" is
 * "The Legend of Zelda", and a slash or "&" is "and". Held to shared/title-keys.json, with the Swift side.
 *
 * No regular expressions: Android keeps each match outside the heap, and over a whole catalog that was 250 MB.
 */
object TitleKey {
    fun of(title: String): String {
        val lower = title.lowercase(Locale.ROOT)
        val plain = if (lower.all { it.code < 128 }) lower else Normalizer.normalize(lower, Normalizer.Form.NFKD)
        val words = StringBuilder(plain.length + 8)
        for (char in plain) when {
            char == '/' || char == '&' -> words.append(" and ")
            !char.isMark() -> words.append(char)
        }
        val start = words.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val article = ARTICLES.firstOrNull { words.startsWith(it, start) }
        val key = StringBuilder(words.length)
        var index = start + (article?.length ?: 0)
        while (index < words.length) {
            if (words.startsWith(AFTER, index) && words.getOrNull(index + AFTER.length)?.isLetterOrDigit() != true) {
                index += AFTER.length
                continue
            }
            val point = Character.codePointAt(words, index)
            if (Character.isLetter(point) || point.isNumber()) key.appendCodePoint(point)
            index += Character.charCount(point)
        }
        return key.toString()
    }

    /** Without what's in square brackets, which some lists use for the edition. */
    fun bare(title: String): String {
        var rest = title
        while (true) {
            val open = rest.indexOf('[')
            val close = if (open < 0) -1 else rest.indexOf(']', open)
            if (close < 0) return of(rest)
            rest = rest.take(open) + " " + rest.drop(close + 1)
        }
    }

    private val ARTICLES = listOf("the ", "a ", "an ")
    private const val AFTER = ", the"

    private fun Char.isMark() = when (Character.getType(this).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }

    private fun Int.isNumber() = when (Character.getType(this).toByte()) {
        Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
        else -> false
    }
}
