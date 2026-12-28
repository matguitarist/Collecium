package io.github.matguitarist.collecium.data

import android.content.Context
import io.github.matguitarist.collecium.books.BookFacts
import io.github.matguitarist.collecium.books.BooksWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BookFactsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val library by lazy { Library.open(context, "facts-${UUID.randomUUID()}.db") }
    private val facts = BookFacts(pages = 212, genres = "Fantasy", summary = "A keeper finds a map.", cover = "openlibrary-5.jpg")

    private fun waiting(ago: Duration = Duration.ofDays(30)) = library.booksToComplete(Instant.now().minus(ago))
    private fun byHand(title: String, author: String?, cover: String? = null) = library.addByHand(ItemEdit(title, ItemKind.Book, null, cover, author), "Canada")

    @Test
    fun whatsMissingIsFilledAndNothingElse() {
        val id = byHand("Zinc Tides", "Ana Blé", "photo-1.webp")
        val before = library.changes.value
        library.complete(waiting().single(), facts)
        val book = library.item(id)!!
        assertEquals(listOf(212, "Fantasy", "A keeper finds a map.", "photo-1.webp"), listOf(book.pages, book.genres, book.summary, book.cover))
        assertEquals(before + 1, library.changes.value)
    }

    @Test
    fun aBookNobodyKnowsIsAskedAgainLaterOnly() {
        byHand("Zinc Tides", "Ana Blé")
        val before = library.changes.value
        library.complete(waiting().single(), BookFacts())
        assertEquals("nothing to read again, or to sync", before, library.changes.value)
        assertEquals(0, waiting().size)
        assertEquals(1, waiting(Duration.ofSeconds(-60)).size)
    }

    @Test
    fun aGameOrABookWithoutAnAuthorOrANumberIsntAskedAbout() {
        library.addByHand(ItemEdit("Tin Keeper", ItemKind.Game, "NES", null, "Ana Blé"), "Canada")
        byHand("Seul", null)
        assertEquals(0, waiting().size)
        library.answer("9780000000002", "Marées", FoundBook("Marées"))
        library.scan("9780000000002")
        assertEquals(listOf("9780000000002"), waiting().map { it.isbn })
    }

    @Test
    fun underAnotherNameItsAnotherBook() {
        val id = byHand("Zinc Tide", "Ana Blé")
        val old = waiting().single()
        library.complete(old, facts)
        library.editItem(id, ItemEdit("Zinc Tide", ItemKind.Book, null, "openlibrary-5.jpg", "Ana Blé", "Tides 2"))
        assertEquals("only its series changed", 212, library.item(id)?.pages)
        library.editItem(id, ItemEdit("Zinc Tides", ItemKind.Book, null, null, "Ana Blé", "Tides 2"))
        assertNull(library.item(id)?.summary)
        // An answer about the first name comes too late.
        library.complete(old, facts)
        assertNull(library.item(id)?.summary)
        assertEquals(listOf("Zinc Tides"), waiting().map { it.title })
    }

    @Test
    fun lookedUpAgainItIsReplacedButNotItsCover() {
        val id = byHand("Zinc Tides", "Ana Blé", "photo-1.webp")
        val book = library.book(id)!!
        library.complete(book, facts)
        assertNull("the same again", library.refresh(book, facts))
        val before = library.refresh(book, BookFacts(genres = "Mystery", summary = "Une gardienne trouve une carte.", cover = "openlibrary-9.jpg"))!!
        fun known() = library.item(id)!!.let { listOf(it.pages, it.genres, it.summary, it.cover) }
        assertEquals("what wasn't found stays", listOf(212, "Mystery", "Une gardienne trouve une carte.", "photo-1.webp"), known())
        library.putBack(before)
        assertEquals(listOf(212, "Fantasy", "A keeper finds a map.", "photo-1.webp"), known())
    }

    @Test
    fun allTheBooksAreLookedUpOnceEachAndOneThatCantBeReadIsLeft() = runBlocking {
        val ids = listOf("Zinc Tides", "Broken Tides", "Willow Tides").associateWith { byHand(it, "Ana Blé") }
        for (id in ids.values) library.complete(library.book(id)!!, facts)
        byHand("Seul", null)
        var asked: Instant? = Instant.now()
        assertEquals(BookDetails(all = 4, findable = 3, left = 3, without = listOf(library.bookDetails(null).without.single())), library.bookDetails(asked))
        val found = mutableListOf<String>()
        suspend fun run(isLastTry: Boolean) = BooksWorker.run(library, { asked }, { asked = null }, isLastTry) { book ->
            if (book.title == "Broken Tides") throw IOException("unreadable")
            found += book.title
            BookFacts(summary = "About ${book.title}.")
        }
        run(isLastTry = false)
        assertEquals(setOf("Zinc Tides", "Willow Tides"), found.toSet())
        assertEquals("each once", 2, found.size)
        assertEquals("About Zinc Tides.", library.item(ids.getValue("Zinc Tides"))?.summary)
        assertEquals("the one that failed keeps what it had", "A keeper finds a map.", library.item(ids.getValue("Broken Tides"))?.summary)
        run(isLastTry = true)
        assertNull("it isn't waited for forever", asked)
        assertEquals(2, found.size)
    }

    @Test
    fun withoutAConnectionAllTheBooksStillWait() = runBlocking {
        repeat(4) { library.complete(library.book(byHand("Tides $it", "Ana Blé"))!!, facts) }
        var asked: Instant? = Instant.now()
        var tries = 0
        assertEquals(false, BooksWorker.run(library, { asked }, { asked = null }, isLastTry = true) { tries++; throw IOException("offline") })
        assertEquals(3, tries)
        assertEquals(4, library.bookDetails(asked).left)
    }

    @Test
    fun aCoverTakenOffComesBackFromOpenLibrary() {
        val id = byHand("Zinc Tides", "Ana Blé", "photo-1.webp")
        library.complete(waiting().single(), facts)
        library.setCovers(mapOf(id to null))
        library.complete(waiting().single(), facts)
        assertEquals("openlibrary-5.jpg", library.item(id)?.cover)
    }

    @Test
    fun aBackupHoldsThemAndAnOlderLibraryGetsRoomForThem() {
        byHand("Zinc Tides", "Ana Blé")
        library.complete(waiting().single(), facts)
        val backup = library.backup()
        val old = "old-${UUID.randomUUID()}.db"
        context.getDatabasePath(old).also { it.parentFile?.mkdirs() }.let { File(System.getProperty("shared")!!, "library/android.db").copyTo(it) }
        val other = Library.open(context, old)
        assertEquals(true, other.shelf().isNotEmpty())
        other.restore(backup)
        val book = other.item(other.shelf().single().itemId)!!
        assertEquals(listOf(212, "A keeper finds a map."), listOf(book.pages, book.summary))
        assertEquals("what was asked about was the other collection's", 0, other.booksToComplete(Instant.EPOCH).size)
    }
}
