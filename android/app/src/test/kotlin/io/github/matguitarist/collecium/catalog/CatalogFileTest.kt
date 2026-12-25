package io.github.matguitarist.collecium.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException

class CatalogFileTest {
    @get:Rule val folder = TemporaryFolder()

    private fun catalog() = CatalogFile(File(folder.root, "catalog/games.db"))

    @Test
    fun aWholeBuildTakesThePlace() {
        val catalog = catalog()
        catalog.replace { it.writeText("old") }
        catalog.replace { it.writeText("new") }
        assertEquals("new", catalog.file.readText())
        assertFalse(catalog.partial.exists())
    }

    @Test
    fun aFailedOrStoppedBuildLeavesTheOneBefore() {
        val catalog = catalog()
        catalog.replace { it.writeText("old") }
        assertThrows(IOException::class.java) { catalog.replace<Unit> { it.writeText("half"); throw IOException("cut") } }
        assertThrows(CancellationException::class.java) { catalog.replace<Unit> { it.writeText("half"); throw CancellationException() } }
        assertEquals("old", catalog.file.readText())
        assertFalse(catalog.partial.exists())
    }

    @Test
    fun whatAKilledBuildLeftIsClearedFirst() {
        val catalog = catalog()
        catalog.partial.parentFile!!.mkdirs()
        catalog.partial.writeText("left behind")
        catalog.replace { assertFalse(it.exists()); it.writeText("new") }
        assertEquals("new", catalog.file.readText())
    }
}
