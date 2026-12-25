package io.github.matguitarist.collecium.catalog

import android.database.sqlite.SQLiteDatabase
import java.io.File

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

/** Finds games by title in the catalog on this phone. Open for one batch: the file is replaced when the catalog is. */
class CatalogLookup private constructor(private val database: SQLiteDatabase) : AutoCloseable {
    /** By the whole title, then without what's in brackets. */
    fun find(title: String, platform: String): CatalogMatch? =
        listOf(TitleKey.of(title), TitleKey.bare(title)).distinct().filter { it.isNotEmpty() }
            .firstNotNullOfOrNull { key -> CatalogMatch.best(key, named(key, platform)) }
            ?.let { it.copy(covers = covers(it.id)) }

    private fun named(key: String, platform: String): List<CatalogMatch> = database.rawQuery(
        """SELECT game.id, title, year, developer, publisher, genres FROM name
           JOIN platform ON platform.id = name.platform JOIN game ON game.id = name.game
           WHERE name.key = ? AND platform.name = ?""",
        arrayOf(key, platform),
    ).use { row ->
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
