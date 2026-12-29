package io.github.matguitarist.collecium.books

import io.github.matguitarist.collecium.catalog.TitleKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** What's known of a book besides its name. [summary] can end with the page it's from: see [BookFacts.parts]. */
data class BookFacts(val pages: Int? = null, val genres: String? = null, val summary: String? = null, val cover: String? = null) {
    val isComplete: Boolean get() = pages != null && genres != null && summary != null && cover != null

    fun merging(other: BookFacts) = BookFacts(pages ?: other.pages, genres ?: other.genres, summary ?: other.summary, cover ?: other.cover)

    /** A summary's text, and the Wikipedia page to name under it when it's from there. */
    data class Parts(val text: String, val page: String?)

    companion object {
        fun parts(summary: String): Parts {
            val last = summary.substringAfterLast("\n\n", "")
            return if (Regex("https://[a-z]+\\.wikipedia\\.org/\\S+").matches(last)) Parts(summary.substringBeforeLast("\n\n"), last) else Parts(summary, null)
        }
    }
}

/** One matching edition or cover from an online source, so the person can pick the one they own. */
data class BookCandidate(
    val id: String,
    val title: String,
    val author: String? = null,
    val publisher: String? = null,
    val year: Int? = null,
    val pages: Int? = null,
    val genres: String? = null,
    val summary: String? = null,
    val cover: String? = null,
    val source: String,
) {
    val facts: BookFacts get() = BookFacts(pages = pages, genres = genres, summary = summary, cover = cover)
}

/**
 * A book's description, page count, genres and a cover: Open Library's, then Wikipedia's description when that one isn't in
 * the person's language. Only the book's number, or its title and author, are sent. Throws [IOException] when a service
 * can't be reached. The Mac's BookFacts.swift reads the answers the same way: shared/online.json holds both to it.
 */
object BookFactsService {
    suspend fun find(isbn: String?, title: String, author: String?, language: String, googleBooksKey: String? = null): BookFacts {
        var facts = BookFacts()
        googleBooksKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            googleAddress(isbn, title, author, language, key)?.let { address ->
                try {
                    get(address)?.let { facts = facts.merging(readGoogle(it, title, author, isbn != null, language)) }
                } catch (_: IOException) {
                    // Bad key, quota or transient error: fall back to Open Library, Apple Books and Wikipedia.
                }
            }
        }
        if (!facts.isComplete) {
            val edition = isbn?.let { get("$LIBRARY/isbn/$it.json") }?.let(::json)
            // Without a number, the title and the author have to be the book's.
            val key = edition?.let(::workOf) ?: author?.let { get(searchAddress(title, it)) }?.let { workIn(it, title, author) }
            var work = key?.let { get("$LIBRARY$it.json") }?.let(::json)
            // Two works that were made one.
            work?.text("location")?.takeIf { it.startsWith("/works/") }?.let { moved -> work = get("$LIBRARY$moved.json")?.let(::json) }
            facts = facts.merging(read(edition, work, language))
        }
        if (facts.summary == null || facts.cover == null || facts.genres == null) {
            if (isbn != null) {
                try {
                    get(appleIsbnAddress(isbn))?.let { facts = facts.merging(readApple(it, title, author, true, language)) }
                } catch (_: IOException) {}
            }
            if ((facts.summary == null || facts.cover == null || facts.genres == null) && author != null) {
                try {
                    get(appleSearchAddress(title, author))?.let { facts = facts.merging(readApple(it, title, author, false, language)) }
                } catch (_: IOException) {}
            }
        }
        if (facts.summary != null || author == null) return facts
        return facts.copy(summary = get(articleAddress(title, author, language))?.let { articleIn(it, title, author, language) })
    }

    /** Matching editions and covers across Google Books, Apple Books and Open Library, for the person to pick from. */
    suspend fun candidates(isbn: String?, title: String, author: String?, language: String, googleBooksKey: String? = null): List<BookCandidate> {
        val found = ArrayList<BookCandidate>()
        var anySucceeded = false
        var lastError: IOException? = null

        googleBooksKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            googleAddress(isbn, title, author, language, key)?.let { address ->
                try {
                    get(address)?.let {
                        found += googleCandidates(it, language)
                        anySucceeded = true
                    }
                } catch (error: IOException) {
                    lastError = error
                }
            }
        }
        if (isbn != null) {
            try {
                get(appleIsbnAddress(isbn))?.let {
                    found += appleCandidates(it, language)
                    anySucceeded = true
                }
            } catch (error: IOException) {
                lastError = error
            }
        }
        if (author != null) {
            try {
                get(appleSearchAddress(title, author))?.let {
                    found += appleCandidates(it, language)
                    anySucceeded = true
                }
            } catch (error: IOException) {
                lastError = error
            }
        } else if (isbn == null) {
            try {
                get(BookService.appleSearchAddress(title))?.let {
                    found += appleCandidates(it, language)
                    anySucceeded = true
                }
            } catch (error: IOException) {
                lastError = error
            }
        }
        try {
            val query = isbn ?: listOfNotNull(title, author?.let(::firstOf)).joinToString(" ")
            get(BookService.searchAddress(query, language))?.let {
                found += openLibraryCandidates(it, title)
                anySucceeded = true
            }
        } catch (error: IOException) {
            lastError = error
        }
        if (!anySucceeded && lastError != null) throw lastError
        return found.distinctBy { it.id }
    }

    private const val LIBRARY = "https://openlibrary.org"

    internal fun googleAddress(isbn: String?, title: String, author: String?, language: String, key: String): String? = when {
        isbn != null -> "https://www.googleapis.com/books/v1/volumes?q=isbn:${encoded(isbn)}&maxResults=5&key=${encoded(key)}"
        author != null -> "https://www.googleapis.com/books/v1/volumes?q=${encoded("intitle:$title inauthor:${firstOf(author)}")}&langRestrict=${site(language)}&maxResults=5&key=${encoded(key)}"
        else -> null
    }

    internal fun appleIsbnAddress(isbn: String) = "https://itunes.apple.com/lookup?isbn=${encoded(isbn)}&country=CA"

    internal fun appleSearchAddress(title: String, author: String) =
        "https://itunes.apple.com/search?term=${encoded("$title ${firstOf(author)}")}&country=CA&media=ebook&limit=5"

    private fun searchAddress(title: String, author: String) =
        "$LIBRARY/search.json?title=${encoded(title)}&author=${encoded(firstOf(author))}&limit=5&fields=key,title,author_name,editions,editions.title"

    private fun articleAddress(title: String, author: String, language: String) =
        "https://${site(language)}.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=0&gsrlimit=20" +
            "&gsrsearch=${encoded("intitle:\"${title.replace('"', ' ')}\" ${firstOf(author)}")}&prop=extracts%7Cdescription%7Cinfo&exintro=1&explaintext=1&exlimit=20&inprop=url"

    private fun site(language: String) = if (language == "fr") "fr" else "en"
    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")
    private fun firstOf(author: String) = author.substringBefore(',').trim()

    private val turn = Mutex()
    private var last = 0L

    /** Null when there's nothing at that address. One request a second: these services are free, and ask for it. */
    private suspend fun get(address: String): String? {
        repeat(3) {
            // One book asked about now, and the others in the background, take turns.
            turn.withLock {
                delay((last + 1_000 - System.currentTimeMillis()).coerceIn(0, 1_000))
                last = System.currentTimeMillis()
            }
            val connection = URL(address).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("User-Agent", "Android")
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use { it.readBytes().decodeToString() }
                    404 -> return null
                    429 -> delay((connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 10).coerceIn(1, 20) * 1_000)
                    else -> throw IOException("${connection.url.host} answered ${connection.responseCode}")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too much was asked at once")
    }

    // Reading the answers

    internal fun workOf(edition: JsonObject): String? =
        (edition.list("works").firstOrNull() as? JsonObject)?.text("key")?.takeIf { it.startsWith("/works/") }

    /** The work of that title, by that author. */
    internal fun workIn(search: String, title: String, author: String): String? = json(search).list("docs").mapNotNull { it as? JsonObject }.firstOrNull { work ->
        val titles = listOf(work.text("title")) + (work["editions"] as? JsonObject)?.list("docs").orEmpty().map { (it as? JsonObject)?.text("title") }
        titles.any { it != null && TitleKey.of(it) == TitleKey.of(title) } && work.list("author_name").any { isNamed(author, it.text().orEmpty()) }
    }?.text("key")?.takeIf { it.startsWith("/works/") }

    /** The edition's own before the work's, which every edition shares. */
    internal fun read(edition: JsonObject?, work: JsonObject?, language: String): BookFacts {
        val both = listOfNotNull(edition, work)
        return BookFacts(
            pages = (edition?.get("number_of_pages") as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..20_000 },
            genres = genresIn(both.flatMap { it.list("subjects") }.mapNotNull { it.text() }),
            summary = both.mapNotNull { book -> book["description"]?.let { it.text() ?: (it as? JsonObject)?.text("value") }?.let(::clean) }.firstOrNull { languageOf(it) == site(language) },
            cover = both.firstNotNullOfOrNull { book -> book.list("covers").firstNotNullOfOrNull { (it as? JsonPrimitive)?.longOrNull?.takeIf { id -> id > 0 } } }?.let { "openlibrary-$it.jpg" },
        )
    }

    internal fun readGoogle(answer: String, title: String, author: String?, byIsbn: Boolean, language: String): BookFacts {
        val matched = json(answer).list("items").mapNotNull { it as? JsonObject }.filter { candidate ->
            val info = candidate["volumeInfo"] as? JsonObject ?: return@filter false
            if (byIsbn) return@filter true
            val name = info.text("title") ?: return@filter false
            if (!matchesTitle(name, title)) return@filter false
            val authors = info.list("authors").mapNotNull { it.text() }.joinToString(" ")
            author == null || isNamed(author, authors)
        }
        return matched.fold(BookFacts()) { facts, item ->
            val info = item["volumeInfo"] as? JsonObject ?: return@fold facts
            val categories = info.list("categories").mapNotNull { it.text() }
            val summary = info.text("description")?.let(::clean)?.takeIf { languageOf(it) == site(language) }
            val images = info["imageLinks"] as? JsonObject
            val cover = if (!images.isNullOrEmpty()) item.text("id")?.takeIf { googleId.matches(it) }?.let { "googlebooks-$it.jpg" } else null
            facts.merging(BookFacts(
                pages = (info["pageCount"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..20_000 },
                genres = genresIn(categories),
                summary = summary,
                cover = cover,
            ))
        }
    }

    internal fun readApple(answer: String, title: String, author: String?, byIsbn: Boolean, language: String): BookFacts {
        val matched = json(answer).list("results").mapNotNull { it as? JsonObject }.filter { candidate ->
            if (byIsbn) return@filter true
            val name = candidate.text("trackName") ?: return@filter false
            if (!matchesTitle(name, title)) return@filter false
            author == null || isNamed(author, candidate.text("artistName").orEmpty())
        }
        return matched.fold(BookFacts()) { facts, result ->
            val categories = result.list("genres").mapNotNull { it.text() }
            val summary = result.text("description")?.let(::clean)?.takeIf { languageOf(it) == site(language) }
            val hasArt = result.text("artworkUrl100") != null || result.text("artworkUrl60") != null
            val cover = if (hasArt) (result["trackId"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }?.let { "applebooks-$it.jpg" } else null
            facts.merging(BookFacts(pages = null, genres = genresIn(categories), summary = summary, cover = cover))
        }
    }

    internal fun googleCandidates(answer: String, language: String): List<BookCandidate> =
        json(answer).list("items").mapNotNull { it as? JsonObject }.mapNotNull { item ->
            val info = item["volumeInfo"] as? JsonObject ?: return@mapNotNull null
            val title = info.text("title") ?: return@mapNotNull null
            val categories = info.list("categories").mapNotNull { it.text() }
            val summary = info.text("description")?.let(::clean)?.takeIf { languageOf(it) == site(language) }
            val images = info["imageLinks"] as? JsonObject
            val id = item.text("id") ?: title
            val cover = if (!images.isNullOrEmpty() && googleId.matches(id)) "googlebooks-$id.jpg" else null
            val authors = info.list("authors").mapNotNull { it.text() }.take(3).joinToString(", ").ifEmpty { null }
            val year = info.text("publishedDate")?.let { Regex("(?<!\\d)(1[4-9]|20)\\d\\d(?!\\d)").find(it) }?.value?.toInt()
            BookCandidate(
                id = "google-$id", title = title, author = authors, publisher = info.text("publisher"), year = year,
                pages = (info["pageCount"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..20_000 }, genres = genresIn(categories),
                summary = summary, cover = cover, source = "Google Books",
            )
        }

    internal fun appleCandidates(answer: String, language: String): List<BookCandidate> =
        json(answer).list("results").mapNotNull { it as? JsonObject }.mapNotNull { result ->
            val title = result.text("trackName") ?: return@mapNotNull null
            val categories = result.list("genres").mapNotNull { it.text() }
            val summary = result.text("description")?.let(::clean)?.takeIf { languageOf(it) == site(language) }
            val hasArt = result.text("artworkUrl100") != null || result.text("artworkUrl60") != null
            val trackId = (result["trackId"] as? JsonPrimitive)?.longOrNull ?: 0L
            val cover = if (hasArt && trackId > 0) "applebooks-$trackId.jpg" else null
            val year = result.text("releaseDate")?.let { Regex("(?<!\\d)(1[4-9]|20)\\d\\d(?!\\d)").find(it) }?.value?.toInt()
            BookCandidate(
                id = "apple-${if (trackId > 0) trackId.toString() else title}", title = title, author = result.text("artistName"),
                publisher = null, year = year, pages = null, genres = genresIn(categories), summary = summary, cover = cover, source = "Apple Books",
            )
        }

    internal fun openLibraryCandidates(answer: String, typed: String): List<BookCandidate> =
        BookService.readSearch(answer, typed).take(8).mapIndexed { index, item ->
            BookCandidate(
                id = "ol-${item.cover ?: "$index-${item.title}"}", title = item.title, author = item.author,
                publisher = item.publisher, year = item.year, pages = null, genres = null, summary = null, cover = item.cover, source = "Open Library",
            )
        }

    private fun matchesTitle(candidate: String, expected: String): Boolean {
        val key = TitleKey.of(expected)
        if (TitleKey.of(candidate) == key) return true
        val colon = candidate.indexOf(':')
        return colon > 0 && TitleKey.of(candidate.substring(0, colon)) == key
    }

    /** The article about the book itself, not its film or its author, with its address as the last line. */
    internal fun articleIn(answer: String, title: String, author: String, language: String): String? {
        val pages = (json(answer)["query"] as? JsonObject)?.list("pages").orEmpty().mapNotNull { it as? JsonObject }
        for (page in pages.sortedBy { (it["index"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE }) {
            val name = page.text("title")?.replace(Regex(" \\([^)]*\\)$"), "") ?: continue
            val text = page.text("extract") ?: continue
            val address = page.text("fullurl") ?: continue
            if (TitleKey.of(name) != TitleKey.of(title) || !isNamed(author, "${page.text("description").orEmpty()} $text")) continue
            if (list.containsMatchIn(text)) continue
            // What it's said to be, up to what it's from: "a film based on the novel" is a film, and "a series after the novels" isn't a book.
            val what = (page.text("description") ?: isA.find(text.take(400))?.groupValues?.get(1) ?: continue).split(from).first()
            val (isBook, isNot) = if (site(language) == "fr") frenchBookWords to frenchOtherWords else bookWords to otherWords
            if (!isBook.containsMatchIn(what) || isNot.containsMatchIn(what)) continue
            return opening(text)?.let { "$it\n\n$address" }
        }
        return null
    }

    /** Its first paragraphs, enough to say what the book is. */
    private fun opening(text: String): String? {
        val kept = ArrayList<String>()
        for (paragraph in text.lines().map { it.replace(spaces, " ").trim() }.filter { it.isNotEmpty() }) {
            if (kept.sumOf { it.length } >= 300) break
            kept += paragraph
        }
        return kept.joinToString("\n\n").takeIf { it.length >= SHORTEST }
    }

    /** Open Library's are typed by its readers, with links, stars and lists of other editions. Null when little is left. */
    internal fun clean(text: String): String? {
        var rest = text.replace("\r\n", "\n").replace('\r', '\n')
        ending.find(rest)?.let { rest = rest.substring(0, it.range.first) }
        rest = breaks.replace(rest, " ")
        for ((mark, plain) in marks) rest = mark.replace(rest, plain)
        rest = rest.replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        return rest.split(Regex("\n\\s*\n")).map { it.replace(spaces, " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n\n").takeIf { it.length >= SHORTEST }
    }

    /** By its smallest words. Null when it can't be told. */
    internal fun languageOf(text: String): String? {
        val words = text.lowercase().split(Regex("[^\\p{L}]+"))
        val counts = smallWords.map { (language, small) -> language to words.count { it in small } }.sortedByDescending { it.second }
        return counts.first().takeIf { it.second >= 3 && it.second > counts[1].second }?.first
    }

    /** Up to three, the most said first, in the words the app can translate. Readers file a book under dozens of subjects. */
    internal fun genresIn(subjects: List<String>): String? {
        val plain = subjects.map { it.lowercase() }.filterNot(notGenres::containsMatchIn)
        val counts = genres.map { (name, words) -> name to plain.count(words::containsMatchIn) }.filter { it.second > 0 }.sortedByDescending { it.second }
        // One reader's word among dozens says little, and a novel is also filed under the comics made from it.
        val top = counts.firstOrNull()?.second?.takeIf { it > 1 || subjects.size <= 20 } ?: return null
        return counts.filter { (name, count) -> count * 2 >= top && (name != "Comics" || count == top) }.take(3).joinToString("; ") { it.first }
    }

    /** True when the last name of [author]'s first one is in [text]. */
    private fun isNamed(author: String, text: String): Boolean = firstOf(author).split(' ').last().let { name -> name.isNotBlank() && plain(name) in plain(text) }

    private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).lowercase().filter { it.isLetterOrDigit() }

    private fun json(text: String): JsonObject = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    } ?: throw IOException("The answer can't be read")

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
    private fun JsonObject.text(name: String): String? = get(name)?.text()
    private fun JsonObject.list(name: String): List<JsonElement> = (get(name) as? JsonArray).orEmpty()

    private const val SHORTEST = 40
    private val googleId = Regex("^[A-Za-z0-9_-]+$")
    private val breaks = Regex("<br\\s*/?>|</p>", RegexOption.IGNORE_CASE)
    private val list = Regex("may (also )?refer to|peut (aussi )?(désigner|faire référence)", RegexOption.IGNORE_CASE)
    /** The first sentence says it: "Zinc Tides is a 2007 novel". */
    private val isA = Regex("\\b(?:is|was|est|était) (?:an?|the|une?|le|la|l['’]) ?(.{1,90})", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val spaces = Regex("\\s+")
    private val from = Regex(" (by|based|directed|adapted|d'après|adapté|basé|réalisé) ", RegexOption.IGNORE_CASE)
    private val ending = Regex("(^|\n)\\s*(-{3,}|_{3,}|\\*{3,}|\\[\\d+]:|\\(?\\[source]|(also )?contain(s|ed) in|contains:|see also)", RegexOption.IGNORE_CASE)
    private val marks = listOf(
        Regex("\\(\\[source][^)\n]*\\)?\\)", RegexOption.IGNORE_CASE) to "", Regex("\\[([^\\]\n]+)]\\([^)\n]*\\)") to "$1", Regex("\\[([^\\]\n]+)]\\[\\d+]") to "$1",
        Regex("<[^>\n]+>") to "", Regex("\\*+") to "", Regex("(?<![\\p{L}\\p{N}])_+|_+(?![\\p{L}\\p{N}])") to "", Regex("(^|\n)#+ ") to "$1",
        Regex("[\\s(—–-]*back cover\\)?[\\s.]*$", RegexOption.IGNORE_CASE) to "", Regex("[\\s—–-]+$") to "",
    )
    private val bookWords = Regex("\\b(novels?|novella|book|volume|memoirs?|comics?|manga|poems?|poetry|play|short stor(y|ies)|anthology|(auto)?biography|essays?|treatise|fable|fairy tale)\\b", RegexOption.IGNORE_CASE)
    private val otherWords = Regex("\\b(films?|movie|television|TV|video game|miniseries|album|musical|song)\\b", RegexOption.IGNORE_CASE)
    private val frenchBookWords = Regex("\\b(romans?|livre|tome|volume|bande dessinée|nouvelles?|recueil|essai|conte|pièce de théâtre|manga|récit|poèmes?|(auto)?biographie|mémoires|album)\\b", RegexOption.IGNORE_CASE)
    private val frenchOtherWords = Regex("\\b(film|téléfilm|série télévisée|jeu vidéo|chanson|comédie musicale)\\b", RegexOption.IGNORE_CASE)
    private val notGenres = Regex("criticism|in literature|in motion pictures|adaptations|readers|accessible book|large type|award|nyt:|reviewed")

    private fun words(text: String) = text.split(' ').toSet()
    private val smallWords = listOf(
        "en" to words("the and of to is with his her that from by as it for was are they who this"),
        "fr" to words("le la les des du et est une dans qui que pour sur il elle au aux avec son sa ses ce cette par d l qu"),
        "es" to words("el la los las del y una que en por con su sus para se es al lo como más"),
        "de" to words("der die das und ist ein eine mit den von zu dem sich auf im nicht wird er sie"),
        "it" to words("il la di che è della gli un per una nel con sono del e i le si da l"),
        "pt" to words("o a os as uma não em com para do da que seu sua e um no na dos"),
        "nl" to words("de het een van en dat met zijn in op is te voor die niet"),
    )
    private val genres = listOf(
        "Fantasy" to "\\bfantasy\\b|fantastique", "Science Fiction" to "science[- ]fiction", "Mystery" to "\\b(mystery|detective)\\b", "Thriller" to "\\b(thrillers?|suspense)\\b",
        "Horror" to "\\bhorror\\b", "Romance" to "\\bromance\\b(?! (literature|languages?))|\\blove stories\\b", "Historical Fiction" to "historical fiction|fiction, historical",
        "Comics" to "\\b(comics|comic books|graphic novels|manga|bandes dessinées)\\b", "Children’s Books" to "\\bjuvenile\\b|children's (fiction|stories|literature|books)",
        "Short Stories" to "short stories", "Poetry" to "\\bpoetry\\b", "Theater" to "^drama$|\\bplays\\b", "Humor" to "\\bhumou?r(ous)?\\b",
        "Biography" to "\\b(auto)?biograph(y|ies)\\b|\\bmemoirs?\\b", "History" to "^(world )?history\\b(?! and)|^civilization\\b", "Science" to "^(science|physics|astronomy|biology|mathematics)\\b(?![- ]fiction)",
        "Philosophy" to "^philosophy\\b", "Psychology" to "^psychology\\b", "Religion" to "^(religion|spirituality)\\b", "Art" to "^art\\b|\\bphotography\\b", "Cooking" to "\\b(cooking|cookery|cookbooks?)\\b",
        "Travel" to "^travel\\b", "Business" to "^(business|economics)\\b", "Self-Help" to "self-help", "Computers" to "^computers?\\b|\\bprogramming\\b",
    ).map { (name, words) -> name to Regex(words) }
}
