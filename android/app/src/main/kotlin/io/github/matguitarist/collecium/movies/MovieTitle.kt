package io.github.matguitarist.collecium.movies

import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.catalog.TitleKey

/** What a shop's name says of a disc: the film's [titles], the most likely first, its [format], and its [year] when it's there. */
data class MovieName(val titles: List<String>, val format: Platform, val year: Int?, val isSeries: Boolean = false, val season: String? = null) {
    /** Two seasons aren't the same box: the one that's found under its series' name keeps its number. */
    fun withSeason(title: String): String = if (season == null || TitleKey.of(title).endsWith(TitleKey.of(season))) title else "$title ${season.lowercase()}"
}

/** Reads names like "Awake (Blu-ray)(2007)" and "Heidi (Version Francaise) (DVD)", as shops write them. */
object MovieTitle {
    /** Null when no disc or tape is named: it isn't a movie. */
    fun read(name: String): MovieName? {
        if (notMovies.containsMatchIn(name)) return null
        val format = format(name) ?: return null
        val year = Regex("[(\\[]((?:19|20)\\d\\d)[)\\]]").findAll(name).lastOrNull()?.groupValues?.get(1)?.toInt()
        val bare = withoutBrackets(name)
        val whole = withoutShopWords(bare)
        val short = withoutShopWords(bare.substringBefore(" - "))
        val plain = whole.replace(Regex("\\s*[:-]?\\s*the movie$", RegexOption.IGNORE_CASE), "")
        return MovieName(
            listOf(whole, plain, seasonIn(whole), short).filter { TitleKey.of(it).isNotEmpty() }.distinct(), format, year,
            isSeries = Regex("\\b(series|season|saison|série)\\b", RegexOption.IGNORE_CASE).containsMatchIn(name),
            season = Regex("\\b(season|saison) \\d+\\b", RegexOption.IGNORE_CASE).find(seasonIn(whole))?.value,
        )
    }

    /** As Wikipedia names a series: "The Office: The Complete Third Season" is The Office season 3, and a whole one has its own name. */
    private fun seasonIn(title: String): String {
        val whole = Regex("\\W+(the )?complete( \\w+)? (series|collection)\\b.*", RegexOption.IGNORE_CASE).replace(title, "")
        val order = Regex("\\W+(the )?(complete )?(\\w+) season\\b.*", RegexOption.IGNORE_CASE).replace(whole) { found ->
            number(found.groupValues[3])?.let { " season $it" } ?: found.value
        }
        return Regex("\\W+season (\\w+)\\b.*", RegexOption.IGNORE_CASE).replace(order) { found -> number(found.groupValues[1])?.let { " season $it" } ?: found.value }
    }

    private fun number(word: String): Int? = word.lowercase().let { said ->
        said.removeSuffix("st").removeSuffix("nd").removeSuffix("rd").removeSuffix("th").toIntOrNull()
            ?: ordinals.indexOf(said).takeIf { it >= 0 }?.plus(1) ?: cardinals.indexOf(said).takeIf { it >= 0 }?.plus(1)
    }

    private val ordinals = "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth".split(' ')
    private val cardinals = "one two three four five six seven eight nine ten eleven twelve".split(' ')

    /** The best one in the box: one that has the 4K disc often has the Blu-ray too. */
    private fun format(name: String): Platform? = when {
        ultra.containsMatchIn(name) -> Platform.UltraHd
        bluRay.containsMatchIn(name) -> Platform.BluRay
        dvd.containsMatchIn(name) -> Platform.Dvd
        Regex("\\bvhs\\b", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Platform.Vhs
        Regex("\\blaser ?disc\\b", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Platform.LaserDisc
        else -> null
    }

    private val ultra = Regex("\\b(4k[ -]*(ultra|uhd|blu)|(ultra ?hd|uhd)[ -]*blu)|\\b4k\\b.*\\bblu[ -]?ray|\\bblu[ -]?ray\\b.*\\b4k\\b", RegexOption.IGNORE_CASE)
    private val bluRay = Regex("\\bblu[ -]?ray\\b", RegexOption.IGNORE_CASE)
    private val dvd = Regex("\\bdvds?\\b", RegexOption.IGNORE_CASE)

    /** Machines, blank discs, and games for a computer. */
    private val notMovies = Regex("\\b(players?|recorders?|tv(?! (series|show|movie|mini|special))|monitor|recordable|burner|writer|drives?|blank|dvd[+-]?rw?|dvd[ -]?rom|bd-re?|lecteur|graveur|television)\\b", RegexOption.IGNORE_CASE)

    private fun withoutBrackets(name: String): String {
        val bare = StringBuilder()
        var depth = 0
        for (char in name) when (char) {
            '(', '[' -> depth++
            ')', ']' -> depth = maxOf(0, depth - 1)
            else -> if (depth == 0) bare.append(char)
        }
        // All of it was in brackets.
        return if (bare.any { it.isLetterOrDigit() }) bare.toString() else name
    }

    private fun withoutShopWords(text: String): String {
        var rest = shopPhrases.replace(text, " ")
        while (true) {
            val shorter = rest.trim { !it.isLetterOrDigit() && it !in "!?.'’" }.replace(shopEnd, "").replace(shopStart, "")
            if (shorter == rest || shorter.none { it.isLetterOrDigit() }) return rest.replace(Regex("\\s+"), " ").trim()
            rest = shorter
        }
    }

    private val shopPhrases = Regex(
        "\\b(4k ultra[ -]?hd|4k uhd|ultra[ -]?hd|blu[ -]?ray( disc)?|hd[ -]dvd|dvds?|vhs|laser ?disc|region [0-9a-c]|(\\d+|one|two|three|four)[ -]?discs?( set)?|" +
            "wide ?screen|full ?screen|steelbook|digital (copy|code|hd)|box set|combo pack|version fran[cç]aise|" +
            "((\\d+(st|nd|rd|th) )?anniversary|special|collector.?s|limited|deluxe|extended|ultimate|unrated|director.?s)( cut)? edition)\\b", RegexOption.IGNORE_CASE,
    )
    private val shopEnd = Regex(" +(4k|uhd|hd|ws|fs|digital|combo|disc|set|new|sealed|canadian|bilingual|import|french|english|ultraviolet|and|with|on)$", RegexOption.IGNORE_CASE)
    private val shopStart = Regex("^(brand )?new +", RegexOption.IGNORE_CASE)
}
