package io.github.matguitarist.collecium.data

import io.github.matguitarist.collecium.books.Isbn
import io.github.matguitarist.collecium.catalog.CatalogMatch
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.movies.MovieTitle
import io.github.matguitarist.collecium.scanning.ProductTitle
import java.time.LocalDate

/** What the app can hold, each with its own pages, catalog and imports. A type that isn't ready is shown, not offered. */
enum class CollectionType(val isReady: Boolean) { Games(true), Books(true), Movies(true), Coins(false);

    /** What a search by title looks for first. Coins have none yet. */
    val mainKind: ItemKind get() = when (this) {
        Books -> ItemKind.Book
        Movies -> ItemKind.Movie
        Games, Coins -> ItemKind.Game
    }
}

/** [id] is what the database keeps: it never changes. */
enum class ItemKind(val id: String) { Game("game"), Console("console"), Accessory("accessory"), Book("book"), Movie("movie");

    /** Consoles and accessories are games' own: a game is never another version of a movie. */
    val type: CollectionType get() = when (this) {
        Book -> CollectionType.Books
        Movie -> CollectionType.Movies
        else -> CollectionType.Games
    }

    companion object {
        /** By its number, then by what a shop calls it. */
        fun of(code: String, name: String?): ItemKind = when {
            Isbn.isBook(code) -> Book
            name != null && ProductTitle.guesses(name).isEmpty() && MovieTitle.read(name) != null -> Movie
            else -> Game
        }
    }
}

enum class CopyStatus(val id: String) {
    Owned("owned"), Wanted("wanted"),

    /** Was yours: out of the collection and its value, still on its item's page. */
    Sold("sold");

    companion object {
        /** A word a later version adds is read as the plainest one, as on the Mac. */
        fun of(id: String): CopyStatus = entries.firstOrNull { it.id == id } ?: Owned
    }
}

/** What came with the copy. */
enum class Completeness(val id: String) {
    Loose("loose"), Complete("complete"), New("new"), Digital("digital");

    companion object {
        /** A book has no box to be without: it's new, used, or an e-book. */
        fun of(kind: ItemKind): List<Completeness> = if (kind == ItemKind.Book) listOf(New, Complete, Digital) else entries
    }
}

/** Never opened, in its plastic. A new book has none. */
fun Completeness?.isSealed(kind: ItemKind): Boolean = this == Completeness.New && kind != ItemKind.Book

/** How worn each part is, from 1 to 5. Null is not known. */
data class Conditions(val item: Int? = null, val box: Int? = null, val manual: Int? = null, val other: Int? = null) {
    operator fun get(part: Part): Int? = when (part) {
        Part.Item -> item
        Part.Box -> box
        Part.Manual -> manual
        Part.Other -> other
    }

    fun with(part: Part, grade: Int?): Conditions = when (part) {
        Part.Item -> copy(item = grade)
        Part.Box -> copy(box = grade)
        Part.Manual -> copy(manual = grade)
        Part.Other -> copy(other = grade)
    }

    fun only(parts: Set<Part>): Conditions = Part.entries.filter { it !in parts }.fold(this) { all, part -> all.with(part, null) }
}

/** What a condition is given to. */
enum class Part {
    Item, Box, Manual, Other;

    companion object {
        /** What comes with a copy: a new one is judged by its box, a digital one has nothing to wear out. */
        fun of(completeness: Completeness?, kind: ItemKind = ItemKind.Game): Set<Part> = if (kind == ItemKind.Book && completeness != Completeness.Digital) setOf(Item) else when (completeness) {
            Completeness.Complete -> if (kind == ItemKind.Movie) setOf(Item, Box, Other) else entries.toSet()
            Completeness.New -> setOf(Box)
            Completeness.Digital -> emptySet()
            Completeness.Loose, null -> setOf(Item)
        }
    }
}

/** One copy as the collection shows it, with its item's facts. */
data class ShelfCopy(
    val id: String,
    val itemId: String,
    val kind: ItemKind,
    val title: String,
    val platform: String?,
    val status: CopyStatus,
    val cover: String?,
    val isMatched: Boolean,
    val completeness: Completeness? = null,
    val addedOn: LocalDate? = null,
    val paid: Money? = null,
    /** The last one known for a copy as complete as this one. */
    val value: Money? = null,
    val tags: String? = null,
    val place: String? = null,
    val codes: List<String> = emptyList(),
    /** The person said the catalog doesn't have it: it's still tried with each new one, and no longer to review. */
    val isLeft: Boolean = false,
    /** Who wrote a book, or directed a movie. */
    val author: String? = null,
)

/** Whole cents, and an ISO 4217 currency. */
data class Money(val cents: Long, val currency: String)

data class ItemValue(val money: Money, val isImported: Boolean, val asOf: LocalDate)

data class CopyDetail(
    val id: String, val status: CopyStatus, val completeness: Completeness?, val conditions: Conditions, val paid: Money?,
    val addedOn: LocalDate?, val place: String?, val tags: String?, val notes: String?,
    /** What it was sold for, in the currency of [paid]. */
    val sold: Money? = null,
)

/** What the person can change of a copy. */
data class CopyEdit(
    val completeness: Completeness?, val conditions: Conditions, val paid: Money?, val addedOn: LocalDate?,
    val place: String, val tags: String, val notes: String,
    /** Only written when [isSold]. In the currency of [paid]: a copy has one. */
    val sold: Money? = null, val isSold: Boolean = false,
)

/** An item's page. */
data class ItemDetail(
    val id: String, val kind: ItemKind, val title: String, val platform: String?, val cover: String?, val year: Int?,
    val developer: String?, val publisher: String?, val genres: String?, val catalogId: Long?,
    val copies: List<CopyDetail>, val values: Map<Completeness, ItemValue>, val author: String? = null, val series: String? = null,
    /** A book's, from Open Library or Wikipedia: see BookFacts. A game's summary is the catalog's. */
    val pages: Int? = null, val summary: String? = null,
)

/**
 * A catalog's game on its platform, as sold in [country]. [isElsewhere]: the catalog only has it on others, so its cover
 * and year aren't this one's. Its item is matched by itself once a newer catalog has it.
 */
data class FoundGame(val match: CatalogMatch, val platform: String, val country: String?, val isElsewhere: Boolean = false)

/** What's found online rather than in the games' catalog. */
sealed interface Found {
    val title: String
    val type: CollectionType get() = when (this) {
        is FoundBook -> CollectionType.Books
        is FoundMovie -> CollectionType.Movies
    }
}

/** A book as a library knows it. Its cover is Open Library's. */
data class FoundBook(
    override val title: String, val author: String? = null, val series: String? = null, val publisher: String? = null, val year: Int? = null, val cover: String? = null,
) : Found

/** A movie or a series, as Wikipedia knows it. [format] is the disc's or the tape's, which only the box or the person tells. */
data class FoundMovie(
    override val title: String, val director: String? = null, val year: Int? = null, val cover: String? = null, val format: Platform = Platform.Dvd,
) : Found

/** What became of a scan. [id] is what the database keeps. */
enum class ScanState(val id: String) {
    /** For its lookup. */
    Waiting("waiting"),
    Added("added"),

    /** Already in the collection: nothing was added. */
    Owned("owned"),
    Wanted("wanted"),

    /** Moved from the wishlist to the collection. */
    Bought("bought"),

    /** Nobody knows it, or the catalog doesn't: the person picks. */
    Review("review"),
}

data class Scan(
    val id: String, val code: String, val state: ScanState, val itemId: String?, val title: String?, val platform: String?, val cover: String?,
    val kind: ItemKind? = null, val author: String? = null,
) {
    /** What it is, or looks like until it's found. */
    val type: ItemKind get() = kind ?: ItemKind.of(code, title)
}

data class KnownCode(val name: String?, val itemId: String?, val isRefused: Boolean)

/** What the person says of an item the catalog doesn't have. [cover]: a photo of theirs. */
data class ItemEdit(val title: String, val kind: ItemKind, val platform: String?, val cover: String?, val author: String? = null, val series: String? = null)
