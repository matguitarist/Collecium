package io.github.matguitarist.collecium.catalog

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteStatement
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/** What the catalog on this phone holds. */
data class CatalogInfo(val games: Int, val scope: CatalogScope, val built: Instant, val bytes: Long)

/** The catalog as a small SQLite file. It holds nothing of the person's, and can always be built again. */
object CatalogDatabase {
    private const val VERSION = 1
    private const val EVERYTHING = "*"

    /** Nothing here is worth a journal: a failed file is thrown away. */
    fun write(file: File, platforms: Set<String>?, fill: (CatalogSink) -> Int): Int {
        val database = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            database.rawQuery("PRAGMA journal_mode = OFF", null).use { it.moveToFirst() }
            database.execSQL("PRAGMA synchronous = OFF")
            SCHEMA.forEach(database::execSQL)
            database.beginTransaction()
            val games = Writer(database).use(fill)
            mapOf(
                "games" to "$games",
                "platforms" to (platforms ?: setOf(EVERYTHING)).joinToString("\n"),
                "built" to Instant.now().toString(),
            ).forEach { (key, value) -> database.execSQL("INSERT INTO meta VALUES (?, ?)", arrayOf(key, value)) }
            commit(database)
            database.version = VERSION
            return games
        } finally {
            database.close()
        }
    }

    private fun commit(database: SQLiteDatabase) {
        database.setTransactionSuccessful()
        database.endTransaction()
    }

    /** Null when there's no catalog, or one this version can't read. */
    fun info(file: File): CatalogInfo? {
        if (!file.isFile) return null
        return try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
                if (database.version != VERSION) return null
                val meta = database.rawQuery("SELECT key, value FROM meta", null).use { rows ->
                    buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
                }
                CatalogInfo(
                    games = meta["games"]?.toIntOrNull() ?: return null,
                    scope = meta["platforms"].orEmpty().split("\n").let { names ->
                        if (EVERYTHING in names) CatalogScope.Everything else CatalogScope.Only(names.mapNotNull(Platform::named).toSet())
                    },
                    built = Instant.parse(meta["built"] ?: return null),
                    bytes = file.length(),
                )
            }
        } catch (_: SQLiteException) {
            null
        }
    }

    private val SCHEMA = listOf(
        "CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)",
        "CREATE TABLE platform(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE)",
        "CREATE TABLE region(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE)",
        """CREATE TABLE game(id INTEGER PRIMARY KEY, platform INTEGER NOT NULL, title TEXT NOT NULL, year INTEGER,
            developer TEXT, publisher TEXT, genres TEXT, summary BLOB)""",
        "CREATE TABLE name(key TEXT NOT NULL, platform INTEGER NOT NULL, game INTEGER NOT NULL, PRIMARY KEY(key, platform, game)) WITHOUT ROWID",
        "CREATE TABLE cover(game INTEGER NOT NULL, region INTEGER NOT NULL, file TEXT NOT NULL, PRIMARY KEY(game, region, file)) WITHOUT ROWID",
    )

    private class Writer(private val database: SQLiteDatabase) : CatalogSink, AutoCloseable {
        private val games = database.compileStatement("INSERT OR IGNORE INTO game VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
        private val names = database.compileStatement("INSERT OR IGNORE INTO name VALUES (?, ?, ?)")
        private val covers = database.compileStatement("INSERT OR IGNORE INTO cover VALUES (?, ?, ?)")
        private val ids = HashMap<Pair<String, String>, Long>()
        private var rows = 0

        /** One for all: each holds a quarter of a megabyte outside the heap. */
        private val deflater = Deflater()

        /** In slices, so SQLite never holds more than a few megabytes of changes. */
        private fun SQLiteStatement.insert() {
            executeInsert()
            if (++rows % 20_000 == 0) {
                commit(database)
                database.beginTransaction()
            }
        }

        override fun game(game: CatalogGame) = with(games) {
            clearBindings()
            bindLong(1, game.id)
            bindLong(2, id("platform", game.platform))
            bindString(3, game.title)
            game.year?.let { bindLong(4, it.toLong()) }
            text(5, game.developer)
            text(6, game.publisher)
            text(7, game.genres)
            game.summary?.let { bindBlob(8, deflated(it)) }
            insert()
        }

        override fun name(key: String, platform: String, gameId: Long) = with(names) {
            bindString(1, key)
            bindLong(2, id("platform", platform))
            bindLong(3, gameId)
            insert()
        }

        override fun cover(gameId: Long, region: String, file: String) = with(covers) {
            bindLong(1, gameId)
            bindLong(2, id("region", region))
            bindString(3, file)
            insert()
        }

        override fun close() {
            games.close()
            names.close()
            covers.close()
            deflater.end()
        }

        private fun id(table: String, name: String): Long = ids.getOrPut(table to name) {
            database.compileStatement("INSERT INTO $table(name) VALUES (?)").use {
                it.bindString(1, name)
                it.executeInsert()
            }
        }

        private fun SQLiteStatement.text(index: Int, value: String?) {
            if (value != null) bindString(index, value)
        }

        private fun deflated(text: String): ByteArray {
            deflater.reset()
            return ByteArrayOutputStream().also { out ->
                DeflaterOutputStream(out, deflater).use { it.write(text.toByteArray()) }
            }.toByteArray()
        }
    }
}
