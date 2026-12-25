package io.github.matguitarist.collecium.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.matguitarist.collecium.catalog.CatalogMatch
import io.github.matguitarist.collecium.importing.GameyeExport
import io.github.matguitarist.collecium.importing.ImportedCopy
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** An import that was done: [batch] undoes it, [already] were in the collection before. */
data class ImportResult(val batch: String, val added: Int, val already: Int)

/** A game the catalog hasn't been asked about, or didn't know. */
data class UnmatchedItem(val id: String, val title: String, val platform: String, val country: String?)

/** The person's collection. docs/SCHEMA.md says what each column holds; a change here is a change there. */
class Library(context: Context, name: String = "library.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onConfigure(database: SQLiteDatabase) = database.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(database: SQLiteDatabase) = SCHEMA.forEach(database::execSQL)

    override fun onUpgrade(database: SQLiteDatabase, from: Int, to: Int) = Unit

    /** Every copy, by title. */
    fun shelf(): List<ShelfCopy> = readableDatabase.rawQuery(
        """SELECT copy.id, item.id, item.kind, item.title, item.platform, copy.status, item.cover, item.catalogId
           FROM copy JOIN item ON item.id = copy.itemId WHERE copy.deletedAt IS NULL AND item.deletedAt IS NULL
           ORDER BY item.title COLLATE LOCALIZED, item.id, copy.createdAt""", null,
    ).map { row ->
        ShelfCopy(
            id = row.getString(0), itemId = row.getString(1),
            kind = ItemKind.entries.firstOrNull { it.id == row.getString(2) } ?: ItemKind.Accessory,
            title = row.getString(3), platform = row.getString(4),
            status = if (row.getString(5) == CopyStatus.Wanted.id) CopyStatus.Wanted else CopyStatus.Owned,
            cover = row.getString(6), isMatched = !row.isNull(7),
        )
    }

    fun unmatched(): List<UnmatchedItem> = readableDatabase.rawQuery(
        """SELECT id, title, platform, country FROM item
           WHERE kind = 'game' AND catalogId IS NULL AND platform IS NOT NULL AND deletedAt IS NULL""", null,
    ).map { UnmatchedItem(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) }

    /** What the catalog knows fills what the item doesn't: a title or a publisher already there stays. */
    fun match(found: List<Pair<UnmatchedItem, CatalogMatch>>) = writing { database ->
        for ((item, match) in found) database.execSQL(
            """UPDATE item SET catalogId = ?, cover = ?, year = COALESCE(year, ?), developer = COALESCE(developer, ?),
               publisher = COALESCE(publisher, ?), genres = COALESCE(genres, ?), updatedAt = ? WHERE id = ?""",
            arrayOf<Any?>(match.id, match.cover(item.country), match.year, match.developer, match.publisher, match.genres, now(), item.id),
        )
    }

    /** All of it or nothing. A row already imported is left as it is. */
    fun add(export: GameyeExport, currency: String, valuesAsOf: LocalDate): ImportResult = writing { database ->
        val batch = UUID.randomUUID().toString()
        val known = database.rawQuery("SELECT importKey FROM copy WHERE importKey IS NOT NULL", null).map { it.getString(0) }.toSet()
        val fresh = export.copies.filter { it.key !in known }
        for (copy in fresh) {
            val item = itemFor(database, copy, batch)
            database.insertOrThrow("copy", null, record(batch).apply {
                put("itemId", item)
                put("status", copy.status.id)
                put("completeness", copy.completeness?.id)
                put("conditionItem", copy.conditions.item)
                put("conditionBox", copy.conditions.box)
                put("conditionManual", copy.conditions.manual)
                put("conditionOther", copy.conditions.other)
                put("paidCents", copy.paidCents)
                put("soldCents", copy.soldCents)
                put("currency", currency)
                put("addedOn", copy.addedOn?.toString())
                put("notes", copy.notes)
                put("tags", copy.tags)
                put("importKey", copy.key)
            })
        }
        for ((item, values) in fresh.map { itemFor(database, it, batch) to it.values }.distinctBy { it.first }) {
            for ((completeness, cents) in values) database.insertOrThrow("value", null, record(batch).apply {
                put("itemId", item)
                put("completeness", completeness.id)
                put("cents", cents)
                put("currency", currency)
                put("source", "import")
                put("asOf", valuesAsOf.toString())
            })
        }
        ImportResult(batch, fresh.size, export.copies.size - fresh.size)
    }

    /** Takes back everything one import added, and nothing else. */
    fun undo(batch: String) = writing { database ->
        val only = arrayOf(batch)
        database.delete("copy", "importBatch = ?", only)
        database.delete("value", "importBatch = ?", only)
        database.delete("item", "importBatch = ? AND id NOT IN (SELECT itemId FROM copy)", only)
        Unit
    }

    /** Two copies of one game on one platform, sold in one country, share their item. */
    private fun itemFor(database: SQLiteDatabase, copy: ImportedCopy, batch: String): String {
        val known = database.rawQuery(
            "SELECT id FROM item WHERE kind = ? AND title = ? AND IFNULL(platform, '') = ? AND IFNULL(country, '') = ? AND deletedAt IS NULL",
            arrayOf(copy.kind.id, copy.title, copy.platform.orEmpty(), copy.country.orEmpty()),
        ).map { it.getString(0) }.firstOrNull()
        if (known != null) return known
        val record = record(batch).apply {
            put("kind", copy.kind.id)
            put("title", copy.title)
            put("platform", copy.platform)
            put("country", copy.country)
            put("publisher", copy.publisher)
            put("developer", copy.developer)
            put("genres", copy.genres)
        }
        database.insertOrThrow("item", null, record)
        return record.getAsString("id")
    }

    private fun record(batch: String) = ContentValues().apply {
        put("id", UUID.randomUUID().toString())
        put("createdAt", now())
        put("updatedAt", now())
        put("importBatch", batch)
    }

    private fun now() = Instant.now().toString()

    private fun <T> writing(body: (SQLiteDatabase) -> T): T {
        val database = writableDatabase
        database.beginTransaction()
        try {
            return body(database).also { database.setTransactionSuccessful() }
        } finally {
            database.endTransaction()
        }
    }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = use { buildList { while (it.moveToNext()) add(read(it)) } }

    private companion object {
        const val RECORD = "id TEXT PRIMARY KEY NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, deletedAt TEXT, importBatch TEXT"
        val SCHEMA = listOf(
            """CREATE TABLE item($RECORD, kind TEXT NOT NULL, title TEXT NOT NULL, platform TEXT, country TEXT, year INTEGER,
                developer TEXT, publisher TEXT, genres TEXT, catalogId INTEGER, cover TEXT)""",
            """CREATE TABLE copy($RECORD, itemId TEXT NOT NULL REFERENCES item(id), status TEXT NOT NULL, completeness TEXT,
                conditionItem INTEGER, conditionBox INTEGER, conditionManual INTEGER, conditionOther INTEGER,
                paidCents INTEGER, soldCents INTEGER, currency TEXT, addedOn TEXT, place TEXT, tags TEXT, notes TEXT, importKey TEXT)""",
            """CREATE TABLE value($RECORD, itemId TEXT NOT NULL REFERENCES item(id), completeness TEXT NOT NULL,
                cents INTEGER NOT NULL, currency TEXT NOT NULL, source TEXT NOT NULL, asOf TEXT NOT NULL)""",
            "CREATE UNIQUE INDEX copyImport ON copy(importKey) WHERE deletedAt IS NULL",
            "CREATE INDEX copyItem ON copy(itemId)",
            "CREATE INDEX valueItem ON value(itemId, asOf)",
        )
    }
}
