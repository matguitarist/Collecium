package io.github.matguitarist.collecium.catalog

import android.database.sqlite.SQLiteDatabase
import io.github.matguitarist.collecium.scanning.ProductTitle
import java.io.File
import java.util.zip.InflaterInputStream

/** A game found in the catalog, with each front cover's region and file. */
data class CatalogMatch(
    val id: Long, val title: String, val year: Int?, val developer: String?, val publisher: String?, val genres: String?,
    val covers: List<Cover>,
) {
    data class Cover(val region: String, val file: String)

    /** The box sold in [country] if there is one, else the nearest. */
    fun cover(country: String?): String? {
        val home = when (country) {
            "Japan" -> listOf("Japan", "Asia")
            "United Kingdom" -> listOf("United Kingdom", "Europe")
            "France", "Germany", "Spain", "Italy", "Europe", "Australia" -> listOf(country, "Europe")
            else -> emptyList()
        }
        val order = home + listOf("North America", "United States", "Canada", "World", "")
        return order.firstNotNullOfOrNull { region -> covers.firstOrNull { it.region == region } }?.file ?: covers.firstOrNull()?.file
    }

    companion object {
        /** Two games can share a key: the one whose own name it is comes first, then the older record. */
        fun best(key: String, found: List<CatalogMatch>): CatalogMatch? =
            found.minWithOrNull(compareBy({ TitleKey.of(it.title) != key }, { it.id }))
    }
}

/** A game among search results. */
data class CatalogHit(val id: Long, val title: String, val platform: String, val year: Int?)

/** Finds games by title in the catalog on this phone. Open for one batch: the file is replaced when the catalog is. */
class CatalogLookup private constructor(private val database: SQLiteDatabase) : AutoCloseable {
    /** By the whole title, then without what's in brackets. */
    fun find(title: String, platform: String): CatalogMatch? =
        listOf(TitleKey.of(title), TitleKey.bare(title)).distinct().filter { it.isNotEmpty() }
            .firstNotNullOfOrNull { key -> CatalogMatch.best(key, named(key, platform)) }
            ?.let { it.copy(covers = covers(it.id)) }

    /** Games whose title, or another of their names, starts with [text]. The closest first. */
    fun search(text: String, limit: Int = 40): List<CatalogHit> {
        val key = TitleKey.of(text)
        if (key.length < 2) return emptyList()
        // Whatever follows the key sorts before this last character.
        val after = key + 0xFFFF.toChar()
        return database.rawQuery(
            """SELECT game.id, game.title, platform.name, game.year, MIN(LENGTH(name.key)) AS size FROM name
               JOIN game ON game.id = name.game JOIN platform ON platform.id = game.platform
               WHERE name.key >= ? AND name.key < ? GROUP BY game.id ORDER BY size, game.title, platform.name LIMIT $limit""",
            arrayOf(key, after),
        ).use { row ->
            buildList {
                while (row.moveToNext()) add(CatalogHit(row.getLong(0), row.getString(1), row.getString(2), if (row.isNull(3)) null else row.getInt(3)))
            }
        }
    }

    fun get(id: Long): CatalogMatch? = matches("SELECT id, title, year, developer, publisher, genres FROM game WHERE id = ?", arrayOf("$id"))
        .firstOrNull()?.let { it.copy(covers = covers(it.id)) }

    fun summary(id: Long): String? = database.rawQuery("SELECT summary FROM game WHERE id = ?", arrayOf("$id")).use { row ->
        if (row.moveToFirst() && !row.isNull(0)) InflaterInputStream(row.getBlob(0).inputStream()).use { it.readBytes().decodeToString() } else null
    }

    /** The game a shop's name for a product is, with its platform. */
    fun product(name: String): Pair<CatalogMatch, String>? =
        ProductTitle.guesses(name).firstNotNullOfOrNull { guess ->
            find(guess.title, guess.platform.catalogName)?.let { it to guess.platform.catalogName }
        }

    private fun named(key: String, platform: String): List<CatalogMatch> = matches(
        """SELECT game.id, title, year, developer, publisher, genres FROM name
           JOIN platform ON platform.id = name.platform JOIN game ON game.id = name.game
           WHERE name.key = ? AND platform.name = ?""",
        arrayOf(key, platform),
    )

    private fun matches(sql: String, arguments: Array<String>): List<CatalogMatch> = database.rawQuery(sql, arguments).use { row ->
        buildList {
            while (row.moveToNext()) add(
                CatalogMatch(
                    id = row.getLong(0), title = row.getString(1), year = if (row.isNull(2)) null else row.getInt(2),
                    developer = row.getString(3), publisher = row.getString(4), genres = row.getString(5), covers = emptyList(),
                )
            )
        }
    }

    private fun covers(game: Long): List<CatalogMatch.Cover> = database.rawQuery(
        "SELECT region.name, file FROM cover JOIN region ON region.id = cover.region WHERE game = ? ORDER BY file", arrayOf("$game"),
    ).use { row -> buildList { while (row.moveToNext()) add(CatalogMatch.Cover(row.getString(0), row.getString(1))) } }

    override fun close() = database.close()

    companion object {
        /** Null when there's no catalog yet. */
        fun open(file: File): CatalogLookup? =
            if (CatalogDatabase.info(file) == null) null
            else CatalogLookup(SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY))
    }
}
