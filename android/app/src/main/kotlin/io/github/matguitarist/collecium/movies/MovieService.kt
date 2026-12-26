package io.github.matguitarist.collecium.movies

import io.github.matguitarist.collecium.catalog.TitleKey
import io.github.matguitarist.collecium.data.FoundMovie
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Films and series, from Wikipedia: free, without an account. English has the posters, French the films from here. Only the
 * words searched are sent. Everything here throws [IOException] when it can't be reached.
 */
object MovieService {
    /** The film a shop's name is for, or null when none has that very title. */
    fun find(name: MovieName): FoundMovie? {
        for (site in listOf("en", "fr")) {
            for (title in name.titles) {
                val best = best(read(get(searchAddress(site, title)), site), title, name.year, name.isSeries) ?: continue
                val film = completed(site, listOf(best)).first()
                return film.copy(title = name.withSeason(film.title), format = name.format)
            }
        }
        return null
    }

    /** Films by title, in the person's [language] first. */
    fun search(text: String, language: String): List<FoundMovie> {
        for (site in if (language == "fr") listOf("fr", "en") else listOf("en", "fr")) {
            val films = read(get(searchAddress(site, text)), site).sortedBy { TitleKey.of(it.title) != TitleKey.of(text) }
            if (films.isNotEmpty()) return completed(site, films)
        }
        return emptyList()
    }

    /** Where the poster of a film is now, by its page. Null when it has none. */
    fun poster(page: String): String? =
        (pages(get("https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&pageids=$page&prop=pageimages&piprop=original&pilicense=any"))
            .firstOrNull()?.get("original") as? JsonObject)?.text("source")

    internal fun searchAddress(site: String, text: String) =
        "https://$site.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=0&gsrlimit=20&gsrsearch=" +
            "${encoded("$text film")}&$FACTS&lllang=${if (site == "en") "fr" else "en"}&lllimit=50"

    private const val FACTS = "prop=description%7Cpageimages%7Clanglinks&piprop=thumbnail&pithumbsize=600&pilimit=50&pilicense=any"

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    private var last = 0L

    /** Wikipedia refuses many requests at once: one a second, and a wait when it says so. */
    @Synchronized
    private fun get(address: String): String {
        repeat(3) {
            Thread.sleep((last + 1_000 - System.currentTimeMillis()).coerceIn(0, 1_000))
            last = System.currentTimeMillis()
            ask(address)?.let { return it }
        }
        throw IOException("Wikipedia is busy")
    }

    /** Null when it was too much at once, after the wait it asked for. */
    private fun ask(address: String): String? {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "Android")
            if (connection.responseCode == 429) {
                Thread.sleep((connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 10).coerceIn(1, 20) * 1_000)
                return null
            }
            if (connection.responseCode != 200) throw IOException("${connection.url.host} answered ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            connection.disconnect()
        }
    }

    /** A film's page. [english] is the title of the same one in English. */
    internal data class Film(val title: String, val director: String?, val year: Int?, val cover: String?, val english: String?, val isSeries: Boolean = false)

    /** The poster and the facts a French page lacks are on the English one. */
    private fun completed(site: String, films: List<Film>): List<FoundMovie> {
        val names = films.mapNotNull { it.english }
        val english = if (site == "en" || names.isEmpty()) emptyMap() else readEnglish(
            get("https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&titles=${encoded(names.joinToString("|"))}&prop=description%7Cpageimages&piprop=thumbnail&pithumbsize=600&pilimit=50&pilicense=any"),
        )
        return films.map { film ->
            val other = english[film.english]
            FoundMovie(film.title, film.director ?: other?.director, film.year ?: other?.year, film.cover ?: other?.cover)
        }.distinct()
    }

    internal fun best(films: List<Film>, title: String, year: Int?, isSeries: Boolean = false): Film? {
        val same = films.filter { TitleKey.of(it.title) == TitleKey.of(title) }.sortedBy { it.isSeries != isSeries }
        // Shops give the disc's year as often as the film's: it only chooses between two.
        return same.firstOrNull { year != null && it.year == year } ?: same.firstOrNull()
    }

    internal fun read(text: String, site: String): List<Film> =
        pages(text).sortedBy { (it["index"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE }.mapNotNull { film(it, site) }

    internal fun readEnglish(text: String): Map<String, Film> =
        pages(text).mapNotNull { page -> page.text("title")?.let { name -> name to facts(page, name, "en") } }.toMap()

    private fun film(page: JsonObject, site: String): Film? {
        val name = page.text("title") ?: return null
        return if (isFilm(name, page.text("description").orEmpty(), site)) facts(page, name, site) else null
    }

    private fun facts(page: JsonObject, name: String, site: String): Film {
        val about = page.text("description").orEmpty()
        val aside = Regex("\\(([^)]*)\\)").findAll(name).joinToString(" ") { it.groupValues[1] }
        val picture = page["thumbnail"] as? JsonObject
        val (width, height) = listOf("width", "height").map { (picture?.get(it) as? JsonPrimitive)?.intOrNull ?: 0 }
        return Film(
            title = titleIn(name), director = directorIn(about, site),
            year = Regex("(?:18|19|20)\\d\\d").let { it.find(aside) ?: it.find(about) }?.value?.toInt(),
            // French pages show an actor or a logo. A logo is wide.
            cover = (page["pageid"] as? JsonPrimitive)?.contentOrNull?.takeIf { site == "en" && height > 0 && width <= height * 1.5 }?.let { "wikipedia-$it.jpg" },
            english = ((page["langlinks"] as? JsonArray)?.firstOrNull() as? JsonObject)?.text("title"),
            isSeries = Regex("\\b(series|mini-?series|sitcom|season|séries?|saison)\\b", RegexOption.IGNORE_CASE).containsMatchIn("$aside $about"),
        )
    }

    /** "Dune (film, 1984)" is Dune, and "The Office (American TV series) season 3" The Office season 3. */
    internal fun titleIn(name: String): String =
        name.replace(Regex(" \\([^)]*\\b(film|TV|series|miniseries|movie|série|téléfilm|\\d{4})\\b[^)]*\\)"), "").trim()

    internal fun isFilm(name: String, about: String, site: String): Boolean {
        if (name.startsWith("List of") || name.startsWith("Liste ")) return false
        // Up to who made it or what it's from: "film based on a novel" is a film.
        val what = about.split(Regex(if (site == "en") " (by|based|directed|starring|about|from|created) " else " (réalisé|sorti|adapté|basé|avec) ")).first()
        val (isIt, isNot) = if (site == "en") filmWords to otherWords else frenchFilmWords to frenchOtherWords
        val isNamed = Regex("\\((?=[^)]*\\b(film|TV series|miniseries|série télévisée|téléfilm)\\b)").containsMatchIn(name)
        return (isNamed || isIt.containsMatchIn(what)) && !isNot.containsMatchIn(what)
    }

    private val filmWords = Regex("\\b(films?|movie|mini-?series|sitcom|(TV|television|animated|drama|documentary) (series|special|serial)|anime|documentary|telefilm)\\b", RegexOption.IGNORE_CASE)
    private val otherWords = Regex(
        "\\b(actor|actress|director|producer|writer|screenwriter|musician|singer|comedian|critic|composer|characters?|franchise|trilogy|film series|soundtrack|games?|novel|book|comics?|" +
            "company|studio|episodes?|album|song|cancelled|canceled|unproduced|(sub)?genre|toyline|brand|host|award|festival|list)\\b", RegexOption.IGNORE_CASE,
    )
    private val frenchFilmWords = Regex("\\b(film|court métrage|téléfilm|(mini-?)?série|feuilleton|anime|documentaire|saison)\\b", RegexOption.IGNORE_CASE)
    private val frenchOtherWords = Regex(
        "^(acteur|actrice|réalisat|scénariste|product|comédien|chanteu|cinéaste|humoriste|musicien|direct|genre|récompense|roman|manga|personnage|page)|" +
            "homonymie|franchise|séries? (de|cinémato)|saga|bande originale|jeu vidéo|personnages|épisode", RegexOption.IGNORE_CASE,
    )

    internal fun directorIn(about: String, site: String): String? {
        if ("film" !in about.lowercase() || Regex("\\b(based|adapté|basé)\\b").containsMatchIn(about)) return null
        val found = if (site == "en") Regex("\\bby (\\p{Lu}[^,(;]*)").find(about)
        else Regex("(?:\\bpar |\\bde |\\bd['’])(\\p{Lu}[^,(;]*?)(?= et sorti| sorti| en \\d|,|;|\\(|$)").find(about)
        return found?.groupValues?.get(1)?.trim()?.replace(Regex(" (and|et|&) "), ", ")?.ifEmpty { null }
    }

    private fun pages(text: String): List<JsonObject> {
        val json = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw IOException("Wikipedia's answer can't be read")
        // Its search is too busy: that isn't "no film by that title".
        (json["error"] as? JsonObject)?.let { throw IOException("Wikipedia: ${it.text("code")}") }
        return ((json["query"] as? JsonObject)?.get("pages") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    }

    private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }
}
