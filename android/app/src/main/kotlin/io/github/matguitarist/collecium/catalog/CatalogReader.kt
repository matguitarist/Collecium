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
            if (fields["Type"] != "Box - Front") return
            val id = fields["DatabaseID"]?.toLongOrNull()?.takeIf { it in kept } ?: return
            sink.cover(id, fields["Region"].orEmpty(), fields["FileName"] ?: return)
        }
    }

    private companion object {
        val GAME = setOf("DatabaseID", "Name", "Platform", "ReleaseDate", "ReleaseYear", "Developer", "Publisher", "Genres", "Overview")
        val NAME = setOf("DatabaseID", "AlternateName")
        val IMAGE = setOf("DatabaseID", "Type", "Region", "FileName")
        val RECORDS = mapOf("Game" to GAME, "GameAlternateName" to NAME, "GameImage" to IMAGE)
    }
}
