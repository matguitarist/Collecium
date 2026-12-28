package io.github.matguitarist.collecium.data

import android.content.Context
import io.github.matguitarist.collecium.books.BookFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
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
