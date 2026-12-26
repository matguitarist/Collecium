package io.github.matguitarist.collecium.catalog

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory

/** A game as LaunchBox describes it. */
data class CatalogGame(
    val id: Long,
    val platform: String,
    val title: String,
    val year: Int?,
    val developer: String?,
    val publisher: String?,
    val genres: String?,
    val summary: String?,
)

/** Where the reader puts what it keeps. */
interface CatalogSink {
    fun game(game: CatalogGame)
    fun name(key: String, platform: String, gameId: Long)
    fun cover(gameId: Long, region: String, file: String)
}

/**
 * Reads LaunchBox's Metadata.xml as it streams past and keeps the games of [platforms] (all of them when null), their
 * names and their front covers. The file is half a gigabyte: only one record is ever in memory. Games come before their other
 * names and pictures, as LaunchBox writes them.
 */
class CatalogReader(private val platforms: Set<String>?, private val sink: CatalogSink) {
    var games = 0
        private set

    /** [onRecord] is called now and then with the number of records read; what it throws stops the reading. */
    fun read(input: InputStream, onRecord: (Int) -> Unit = {}) {
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(InputSource(input), Handler(onRecord))
        } catch (error: SAXException) {
            throw IOException("The catalog isn't readable: ${error.message}", error)
        }
    }

    private inner class Handler(private val onRecord: (Int) -> Unit) : DefaultHandler() {
        /** The platform of each game kept. */
        private val kept = HashMap<Long, String>()
        private val scanned = HashSet<Long>()
        private val spare = HashMap<Long, Spare>()
        private val fields = HashMap<String, String>()
        private val text = StringBuilder()
        private var depth = 0
        private var wanted: Set<String>? = null
        private var field: String? = null
        private var records = 0

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            depth++
            val name = qName.orEmpty().ifEmpty { localName.orEmpty() }
            if (depth == 2) {
                wanted = RECORDS[name]
                fields.clear()
            } else if (depth == 3 && wanted?.contains(name) == true) {
                field = name
                text.setLength(0)
            }
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            if (field != null) text.append(chars, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (depth == 3) {
                field?.let { if (text.isNotEmpty()) fields[it] = text.toString() }
                field = null
            } else if (depth == 2) {
                when {
                    wanted === GAME -> game()
                    wanted === NAME -> alternateName()
                    wanted === IMAGE -> image()
                }
                wanted = null
                if (++records % 2_000 == 0) onRecord(records)
            }
            depth--
        }

        private fun game() {
            val platform = fields["Platform"]?.takeIf { platforms == null || it in platforms } ?: return
            val id = fields["DatabaseID"]?.toLongOrNull() ?: return
            val title = fields["Name"] ?: return
            if (kept.putIfAbsent(id, platform) != null) return
            sink.game(
                CatalogGame(
                    id = id, platform = platform, title = title,
                    year = (fields["ReleaseDate"] ?: fields["ReleaseYear"])?.take(4)?.toIntOrNull(),
                    developer = fields["Developer"], publisher = fields["Publisher"],
                    genres = fields["Genres"], summary = fields["Overview"],
                )
            )
            names(title, platform, id)
            games++
        }

        private fun alternateName() {
            val id = fields["DatabaseID"]?.toLongOrNull() ?: return
            names(fields["AlternateName"] ?: return, kept[id] ?: return, id)
        }

        private fun names(title: String, platform: String, id: Long) {
            setOf(TitleKey.of(title), TitleKey.bare(title)).filter { it.isNotEmpty() }.forEach { sink.name(it, platform, id) }
        }

        private fun image() {
            val rank = FRONTS.indexOf(fields["Type"]).takeIf { it >= 0 } ?: return
            val id = fields["DatabaseID"]?.toLongOrNull()?.takeIf { it in kept } ?: return
            val file = fields["FileName"] ?: return
            if (rank == 0) {
                scanned += id
                spare -= id
                sink.cover(id, fields["Region"].orEmpty(), file)
            } else if (id !in scanned && rank <= (spare[id]?.rank ?: rank)) {
                val others = spare[id]?.takeIf { it.rank == rank }?.covers.orEmpty()
                spare[id] = Spare(rank, others + (fields["Region"].orEmpty() to file))
            }
        }

        /** A game's pictures come in any order, so the others wait until all are read. */
        override fun endDocument() {
            for ((id, others) in spare) for ((region, file) in others.covers) sink.cover(id, region, file)
        }
    }

    /** The best kind of picture found for a game with no scan of its box, by region. */
    private class Spare(val rank: Int, val covers: List<Pair<String, String>>)

    private companion object {
        /** The box's front, then what stands for it. A quarter of LaunchBox's games have no scan; half of those have one of these. */
        val FRONTS = listOf("Box - Front", "Box - Front - Reconstructed", "Fanart - Box - Front", "Poster", "Square", "Box - 3D", "Cart - Front")
        val GAME = setOf("DatabaseID", "Name", "Platform", "ReleaseDate", "ReleaseYear", "Developer", "Publisher", "Genres", "Overview")
        val NAME = setOf("DatabaseID", "AlternateName")
        val IMAGE = setOf("DatabaseID", "Type", "Region", "FileName")
        val RECORDS = mapOf("Game" to GAME, "GameAlternateName" to NAME, "GameImage" to IMAGE)
    }
}
