package io.github.matguitarist.collecium.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException

class CatalogReaderTest {
    private class Kept : CatalogSink {
        val games = mutableListOf<CatalogGame>()
        val names = mutableListOf<Pair<String, Long>>()
        val covers = mutableListOf<Triple<Long, String, String>>()
        override fun game(game: CatalogGame) { games += game }
        override fun name(key: String, platform: String, gameId: Long) { names += key to gameId }
        override fun cover(gameId: Long, region: String, file: String) { covers += Triple(gameId, region, file) }
    }

    private val sample = """<?xml version="1.0" standalone="yes"?>
        <LaunchBox>
          <Game><Name>The Tin &amp; Lantern [Gold Edition]</Name><ReleaseDate>2004-03-02T00:00:00-08:00</ReleaseDate>
            <Platform>Nintendo GameCube</Platform><DatabaseID>7</DatabaseID><Overview>Line one.
        Line two.</Overview><Genres>Puzzle; Action</Genres></Game>
          <Game><Name>Paper Harbor</Name><ReleaseYear>1991</ReleaseYear><Platform>Sega Pico</Platform><DatabaseID>8</DatabaseID></Game>
          <Game><Name>No Number</Name><Platform>Nintendo GameCube</Platform></Game>
          <Platform><Name>Nintendo GameCube</Name></Platform>
          <GameAlternateName><AlternateName>Lanterne d'étain</AlternateName><DatabaseID>7</DatabaseID></GameAlternateName>
          <GameAlternateName><AlternateName>Port de papier</AlternateName><DatabaseID>8</DatabaseID></GameAlternateName>
          <GameImage><DatabaseID>7</DatabaseID><FileName>a.jpg</FileName><Type>Box - Front</Type><Region>North America</Region></GameImage>
          <GameImage><DatabaseID>7</DatabaseID><FileName>b.jpg</FileName><Type>Box - Front</Type></GameImage>
          <GameImage><DatabaseID>7</DatabaseID><FileName>c.jpg</FileName><Type>Box - Back</Type></GameImage>
          <GameImage><DatabaseID>8</DatabaseID><FileName>d.jpg</FileName><Type>Box - Front</Type></GameImage>
        </LaunchBox>"""

    @Test
    fun keepsOnlyTheChosenPlatforms() {
        val kept = Kept()
        val reader = CatalogReader(setOf("Nintendo GameCube"), kept)
        reader.read(sample.byteInputStream())
        assertEquals(1, reader.games)
        val game = kept.games.single()
        assertEquals("The Tin & Lantern [Gold Edition]", game.title)
        assertEquals(2004, game.year)
        assertEquals("Puzzle; Action", game.genres)
        assertTrue(game.summary!!.startsWith("Line one."))
        assertNull(game.developer)
        assertEquals(listOf("tinandlanterngoldedition", "tinandlantern", "lanternedetain"), kept.names.map { it.first })
        assertEquals(listOf(Triple(7L, "North America", "a.jpg"), Triple(7L, "", "b.jpg")), kept.covers)
    }

    @Test
    fun keepsEveryPlatformWhenNoneIsNamed() {
        val kept = Kept()
        CatalogReader(null, kept).read(sample.byteInputStream())
        assertEquals(listOf(7L, 8L), kept.games.map { it.id })
        assertEquals(3, kept.covers.size)
    }

    @Test
    fun aGameWithoutAScanOfItsBoxGetsTheNextBestPicture() {
        fun image(game: Int, file: String, type: String) = "<GameImage><DatabaseID>$game</DatabaseID><FileName>$file</FileName><Type>$type</Type></GameImage>"
        val kept = Kept()
        val games = (1..4).joinToString("") { "<Game><Name>Game $it</Name><Platform>P</Platform><DatabaseID>$it</DatabaseID></Game>" }
        val images = image(1, "3d.jpg", "Box - 3D") + image(1, "fan.jpg", "Fanart - Box - Front") + image(1, "fan2.jpg", "Fanart - Box - Front") + image(1, "cart.jpg", "Cart - Front") +
            image(2, "fan.jpg", "Fanart - Box - Front") + image(2, "scan.jpg", "Box - Front") + image(2, "made.jpg", "Box - Front - Reconstructed") +
            image(3, "play.jpg", "Screenshot - Gameplay") + image(9, "gone.jpg", "Box - 3D")
        CatalogReader(null, kept).read("<LaunchBox>$games$images</LaunchBox>".byteInputStream())
        assertEquals(listOf("fan.jpg", "fan2.jpg"), kept.covers.filter { it.first == 1L }.map { it.third })
        assertEquals("a scan is enough", listOf("scan.jpg"), kept.covers.filter { it.first == 2L }.map { it.third })
        assertEquals(setOf(1L, 2L), kept.covers.map { it.first }.toSet())
    }

    /** Makes its games as they're read, and counts them. */
    private class Endless(private val games: Int) : InputStream() {
        var made = 0
        private var chunk = "<LaunchBox>".byteInputStream()
        private var ended = false
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            while (true) {
                val read = chunk.read(buffer, offset, length)
                if (read > 0) return read
                if (ended) return -1
                chunk = if (made < games) {
                    made++
                    "<Game><Name>Game $made</Name><Platform>P</Platform><DatabaseID>$made</DatabaseID></Game>".byteInputStream()
                } else {
                    ended = true
                    "</LaunchBox>".byteInputStream()
                }
            }
        }
    }

    @Test
    fun handsOverEachGameAsItStreamsPast() {
        val input = Endless(50_000)
        var widest = 0
        var seen = 0
        val reader = CatalogReader(setOf("P"), object : CatalogSink {
            override fun game(game: CatalogGame) { seen++; widest = maxOf(widest, input.made - seen) }
            override fun name(key: String, platform: String, gameId: Long) {}
            override fun cover(gameId: Long, region: String, file: String) {}
        })
        reader.read(input)
        assertEquals(50_000, seen)
        assertTrue("$widest games waited", widest < 1_000)
    }

    @Test
    fun stopsWhenTold() {
        val input = Endless(50_000)
        assertThrows(CancellationException::class.java) {
            CatalogReader(setOf("P"), Kept()).read(input) { throw CancellationException() }
        }
        assertTrue(input.made < 5_000)
    }

    @Test
    fun aCutFileIsAnError() {
        assertThrows(IOException::class.java) {
            CatalogReader(setOf("Nintendo GameCube"), Kept()).read(sample.take(700).byteInputStream())
        }
    }
}
