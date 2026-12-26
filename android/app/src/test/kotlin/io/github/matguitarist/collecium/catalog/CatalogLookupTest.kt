package io.github.matguitarist.collecium.catalog

import io.github.matguitarist.collecium.data.FoundGame
import io.github.matguitarist.collecium.data.Library
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** A small catalog, in Android's own SQLite. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CatalogLookupTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun game(id: Int, title: String, platform: String) = "<Game><Name>$title</Name><Platform>$platform</Platform><DatabaseID>$id</DatabaseID></Game>"
    private fun image(id: Int, file: String) = "<GameImage><DatabaseID>$id</DatabaseID><FileName>$file</FileName><Type>Box - Front</Type></GameImage>"

    private fun catalog(name: String, xml: String): CatalogLookup {
        val file = File(temporary.root, name)
        CatalogDatabase.write(file, null) { sink -> CatalogReader(null, sink).apply { read("<LaunchBox>$xml</LaunchBox>".byteInputStream()) }.games }
        return CatalogLookup.open(file)!!
    }

    private val today = game(1, "Tin Whistle", "Nintendo Switch") + image(1, "switch.jpg") + game(2, "Tin Whistle", "Windows") + image(2, "windows.jpg") + game(3, "Paper Harbor", "Windows") + image(3, "harbor.jpg")

    @Test
    fun aNewConsolesGameBorrowsTheCoverOfTheOneBefore() = catalog("today.db", today).use { catalog ->
        assertEquals("switch.jpg", catalog.borrowedCover("Tin Whistle", "Nintendo Switch 2", "Canada"))
        assertNull("another platform's box is another picture", catalog.borrowedCover("Paper Harbor", "Nintendo Switch 2", null))
        assertNull(catalog.borrowedCover("Tin Whistle", "Nintendo Game Boy", null))
    }

    @Test
    fun itsOwnCoverComesOnceTheCatalogHasIt() {
        val library = Library.open(RuntimeEnvironment.getApplication(), "${temporary.root.name}.db")
        fun cover() = library.shelf().single().cover
        catalog("today.db", today).use { catalog ->
            library.add(FoundGame(catalog.get(1)!!, "Nintendo Switch 2", null, isElsewhere = true))
            assertNull(cover())
            val item = library.unmatched(withoutCover = true).single()
            library.setCovers(mapOf(item.id to catalog.borrowedCover(item.title, item.platform, item.country)))
            assertEquals("switch.jpg", cover())
            assertTrue(library.unmatched(withoutCover = true).isEmpty())
        }
        catalog("later.db", today + game(4, "Tin Whistle", "Nintendo Switch 2") + image(4, "switch2.jpg")).use { catalog ->
            library.match(library.unmatched().map { it to catalog.find(it.title, it.platform)!! })
            assertEquals("switch2.jpg", cover())
        }
        val item = library.shelf().single().itemId
        library.setCovers(mapOf(item to null))
        assertEquals(4L, library.withoutCover().single().catalogId)
    }
}
