package io.github.matguitarist.collecium.catalog

import java.text.Normalizer
import java.util.Locale

/**
 * A title as it's compared: no accents, case, punctuation, or article in front. "Legend of Zelda, The" is
 * "The Legend of Zelda", and a slash or "&" is "and". Held to shared/title-keys.json, with the Swift side.
 */
object TitleKey {
    private val brackets = Regex("\\[.*?]")
    private val marks = Regex("\\p{M}+")
    private val slash = Regex("\\s*/\\s*")
    private val article = Regex("^(the|a|an) ")
    private val articleAfter = Regex(", the\\b")
    private val other = Regex("[^\\p{L}\\p{N}]")

    fun of(title: String): String {
        val plain = Normalizer.normalize(title.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(marks, "")
        return plain.replace(slash, " and ").replace("&", " and ").trim()
            .replace(article, "").replace(articleAfter, "").replace(other, "")
    }

    /** Without what's in square brackets, which some lists use for the edition. */
    fun bare(title: String): String = of(title.replace(brackets, " "))
}
