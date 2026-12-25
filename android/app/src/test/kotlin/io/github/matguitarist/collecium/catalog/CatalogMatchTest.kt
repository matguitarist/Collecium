package io.github.matguitarist.collecium.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogMatchTest {
    private fun game(id: Long, title: String, vararg covers: Pair<String, String>) =
        CatalogMatch(id, title, null, null, null, null, covers.map { CatalogMatch.Cover(it.first, it.second) })

    @Test
    fun theGameNamedSoComesBeforeOneAlsoCalledSo() {
        val found = listOf(game(1, "Harbor Tales"), game(9, "The Paper Harbor"), game(12, "Paper Harbor"))
        assertEquals(9L, CatalogMatch.best("paperharbor", found)!!.id)
        assertEquals(1L, CatalogMatch.best("portdepapier", found)!!.id)
        assertNull(CatalogMatch.best("paperharbor", emptyList()))
    }

    @Test
    fun theCoverIsTheOneSoldThere() {
        val game = game(1, "Paper Harbor", "Europe" to "eu.jpg", "Japan" to "jp.jpg", "North America" to "na.jpg", "" to "any.jpg")
        assertEquals("na.jpg", game.cover("Canada"))
        assertEquals("na.jpg", game.cover(null))
        assertEquals("jp.jpg", game.cover("Japan"))
        assertEquals("eu.jpg", game.cover("United Kingdom"))
        assertEquals("br.jpg", game(2, "Paper Harbor", "Brazil" to "br.jpg").cover("Canada"))
        assertNull(game(3, "Paper Harbor").cover("Canada"))
    }
}
