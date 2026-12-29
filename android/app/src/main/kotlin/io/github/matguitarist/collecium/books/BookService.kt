package io.github.matguitarist.collecium.books

import io.github.matguitarist.collecium.data.FoundBook
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/**
 * Google Books (optional free API key), Open Library, and the Bibliothèque nationale de France for what they don't have.
 * Only the number or the words searched are sent. Everything here throws [IOException] when it can't be reached.
 */
object BookService {
    /** Null when none of them knows it. */
    fun find(isbn: String, googleBooksKey: String? = null): FoundBook? {
        googleBooksKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            try {
                readGoogle(get(googleIsbnAddress(isbn, key))).firstOrNull()?.let { return it }
            } catch (_: IOException) {
                // Bad key, quota or transient error: fall back to Open Library and the BnF.
            }
        }
        val data = get(address(isbn, "data"))
        return readOpenLibrary(isbn, data, if (isbn in data) get(address(isbn, "details")) else "{}") ?: readNational(get(nationalAddress(isbn)))
    }

    /** Books by title, author or both, combining Google Books (when configured), Apple Books and Open Library. */
    fun search(text: String, language: String, googleBooksKey: String? = null): List<FoundBook> {
        val results = ArrayList<FoundBook>()
        var anySucceeded = false
        var lastError: IOException? = null
        googleBooksKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            try {
                results += readGoogle(get(googleSearchAddress(text, language, key)))
                anySucceeded = true
            } catch (error: IOException) {
                lastError = error
            }
        }
        try {
            results += readApple(get(appleSearchAddress(text)))
            anySucceeded = true
        } catch (error: IOException) {
            lastError = error
        }
        try {
            results += readSearch(get(searchAddress(text, language)), text)
            anySucceeded = true
        } catch (error: IOException) {
            lastError = error
        }
        if (!anySucceeded && lastError != null) throw lastError
        return results.distinct()
    }

    internal fun address(isbn: String, what: String) = "https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=$what"

    internal fun googleIsbnAddress(isbn: String, key: String) =
        "https://www.googleapis.com/books/v1/volumes?q=isbn:${encoded(isbn)}&maxResults=5&key=${encoded(key)}"

    internal fun googleSearchAddress(text: String, language: String, key: String) =
        "https://www.googleapis.com/books/v1/volumes?q=${encoded(text)}&langRestrict=${encoded(language)}&maxResults=15&key=${encoded(key)}"

    internal fun appleSearchAddress(text: String) =
        "https://itunes.apple.com/search?term=${encoded(text)}&country=CA&media=ebook&limit=10"

    internal fun nationalAddress(isbn: String) =
        "https://catalogue.bnf.fr/api/SRU?version=1.2&operation=searchRetrieve&recordSchema=dublincore&maximumRecords=1&query=" + encoded("bib.isbn adj \"$isbn\"")

    /** High-res cover URL for an Apple Books trackId. */
    fun appleArtwork(id: String): String? = parseAppleArtwork(get("https://itunes.apple.com/lookup?id=${encoded(id)}&country=CA"))

    internal fun parseAppleArtwork(answer: String): String? {
        val first = json(answer).list("results").firstOrNull() as? JsonObject ?: return null
        val raw = first.text("artworkUrl100") ?: first.text("artworkUrl60") ?: return null
        return raw.replace(Regex("\\d+x\\d+bb"), "600x600bb")
    }

    /** Without "key", the editions come back empty. */
    internal fun searchAddress(text: String, language: String) =
        "https://openlibrary.org/search.json?q=${encoded(text)}&lang=$language&limit=20&fields=key,title,author_name,first_publish_year,cover_i," +
            "editions,editions.title,editions.cover_i,editions.publish_date,editions.publisher"

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun get(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "Android")
            if (connection.responseCode != 200) throw IOException("${connection.url.host} answered ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            connection.disconnect()
        }
    }

    // Open Library: "data" has the authors of every edition, "details" its series and its own cover.

    internal fun readOpenLibrary(isbn: String, data: String, details: String): FoundBook? {
        val book = json(data)["ISBN:$isbn"] as? JsonObject ?: return null
        val edition = (json(details)["ISBN:$isbn"] as? JsonObject)?.get("details") as? JsonObject
        val title = book.text("title") ?: return null
        return FoundBook(
            title = title,
            author = book.list("authors").mapNotNull { (it as? JsonObject)?.text("name") }.joined(),
            series = edition?.list("series")?.firstNotNullOfOrNull { it.text() }?.let(::seriesIn)?.takeIf { it.any(Char::isLetter) },
            publisher = book.list("publishers").firstNotNullOfOrNull { (it as? JsonObject)?.text("name") },
            year = yearIn(book.text("publish_date")),
            cover = edition?.list("covers")?.firstNotNullOfOrNull(::cover),
        )
    }

    internal fun readSearch(text: String, typed: String): List<FoundBook> {
        val asked = words(typed)
        return json(text).list("docs").mapNotNull { it as? JsonObject }.mapNotNull { work ->
            val edition = (work["editions"] as? JsonObject)?.list("docs")?.firstOrNull() as? JsonObject
            val title = work.text("title")
            val local = edition?.text("title")
            // The edition is the one in the person's language, unless the words typed are in the first title.
            val isEdition = local != null && (title == null || words(local).count { it in asked } >= words(title).count { it in asked })
            FoundBook(
                title = (if (isEdition) local else title) ?: return@mapNotNull null,
                author = work.list("author_name").mapNotNull { it.text() }.take(3).joined(),
                publisher = if (isEdition) edition.list("publisher").firstNotNullOfOrNull { it.text() } else null,
                year = if (isEdition) yearIn(edition.list("publish_date").firstNotNullOfOrNull { it.text() }) else (work["first_publish_year"] as? JsonPrimitive)?.longOrNull?.toInt(),
                cover = (if (isEdition) edition else work)["cover_i"]?.let(::cover),
            )
        }.distinct()
    }

    internal fun readGoogle(text: String): List<FoundBook> = json(text).list("items").mapNotNull { it as? JsonObject }.mapNotNull { item ->
        val info = item["volumeInfo"] as? JsonObject ?: return@mapNotNull null
        val title = info.text("title") ?: return@mapNotNull null
        val images = info["imageLinks"] as? JsonObject
        val cover = if (!images.isNullOrEmpty()) item.text("id")?.takeIf { googleId.matches(it) }?.let { "googlebooks-$it.jpg" } else null
        FoundBook(
            title = title,
            author = info.list("authors").mapNotNull { it.text() }.take(3).joined(),
            publisher = info.text("publisher"),
            year = yearIn(info.text("publishedDate")),
            cover = cover,
        )
    }.distinct()

    internal fun readApple(text: String): List<FoundBook> = json(text).list("results").mapNotNull { it as? JsonObject }.mapNotNull { result ->
        val title = result.text("trackName") ?: return@mapNotNull null
        val hasArt = result.text("artworkUrl100") != null || result.text("artworkUrl60") != null
        val cover = if (hasArt) (result["trackId"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }?.let { "applebooks-$it.jpg" } else null
        FoundBook(
            title = title,
            author = result.text("artistName")?.let { listOf(it).joined() },
            publisher = null,
            year = yearIn(result.text("releaseDate")),
            cover = cover,
        )
    }.distinct()

    private val googleId = Regex("^[A-Za-z0-9_-]+$")

    private fun json(text: String): JsonObject = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    } ?: throw IOException("Open Library's answer can't be read")

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.contentOrNull?.let(::tidy)?.ifEmpty { null }
    private fun JsonObject.text(name: String): String? = get(name)?.text()
    private fun JsonObject.list(name: String): List<JsonElement> = (get(name) as? JsonArray).orEmpty()
    private fun cover(id: JsonElement): String? = (id as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }?.let { "openlibrary-$it.jpg" }

    // The BnF: Dublin Core, a line for each fact.

    internal fun readNational(xml: String): FoundBook? {
        fun all(name: String) = Regex("<dc:$name[^>]*>(.*?)</dc:$name>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { tidy(plain(it.groupValues[1])) }.toList()
        // "Title / who made it", or "Title ([Edition 20]) who made it".
        val title = all("title").firstOrNull()?.substringBefore(" / ")?.substringBefore(" ([")?.trim()?.ifEmpty { null } ?: return null
        return FoundBook(
            title = title,
            // "Rowling, J. K. (1965-....). Auteur du texte"
            author = all("creator").map { it.substringBefore(" (").substringBefore(". ") }.joined(),
            publisher = all("publisher").firstOrNull()?.substringBefore(" ("),
            year = yearIn(all("date").firstOrNull()),
        )
    }

    private fun plain(xml: String) = xml.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&")

    // Both

    /** Accents as one character, and without the marks libraries put around "Le" to sort titles. */
    private fun tidy(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).filter { it.code !in 0x80..0x9F }.replace(Regex("\\s+"), " ").trim()

    private fun words(text: String) =
        Normalizer.normalize(text, Normalizer.Form.NFD).lowercase().split(Regex("[^\\p{L}\\p{N}\\p{Mn}]+")).map { word -> word.filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }.toSet()

    private fun yearIn(date: String?): Int? = date?.let { Regex("(?<!\\d)(1[4-9]|20)\\d\\d(?!\\d)").find(it) }?.value?.toInt()

    /** "Tintin (2)" and "Astérix -- 1." are Tintin 2 and Astérix 1. */
    internal fun seriesIn(text: String): String {
        val (name, number) = Regex("(.*?)[\\s,;:(#-]*(\\d*)[\\s.)]*").matchEntire(text)?.destructured ?: return text
        return "$name $number".trim().ifEmpty { text }
    }

    /** "Tremblay, Michel" is Michel Tremblay. */
    private fun List<String>.joined(): String? = map { name ->
        val parts = name.split(',').map(String::trim)
        if (parts.size == 2 && parts.none(String::isEmpty) && parts[1].trimEnd('.') !in setOf("Jr", "Sr", "II", "III")) "${parts[1]} ${parts[0]}" else name
    }.distinct().joinToString(", ").ifEmpty { null }
}
