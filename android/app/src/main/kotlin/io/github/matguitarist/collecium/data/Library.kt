package io.github.matguitarist.collecium.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.matguitarist.androidlib.sync.SyncRecords
import io.github.matguitarist.collecium.backup.Backup
import io.github.matguitarist.collecium.backup.Row
import io.github.matguitarist.collecium.books.BookFacts
import io.github.matguitarist.collecium.catalog.CatalogMatch
import io.github.matguitarist.collecium.importing.GameyeExport
import io.github.matguitarist.collecium.importing.ImportedCopy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** An import that was done: [batch] undoes it, [already] were in the collection before. */
data class ImportResult(val batch: String, val added: Int, val already: Int)

/** A game the catalog hasn't been asked about, or didn't know. */
data class UnmatchedItem(val id: String, val title: String, val platform: String, val country: String?)

data class Coverless(val id: String, val catalogId: Long, val country: String?)

/** A book something isn't known of. [isbn] when its barcode was scanned or typed. */
data class IncompleteBook(val id: String, val title: String, val author: String?, val isbn: String?) {
    /** A title alone is the name of too many books. */
    val canBeFound: Boolean get() = isbn != null || author != null
}

/** The books there are, those that can be looked up, those still to be, and the ones without a description, by title. */
data class BookDetails(val all: Int, val findable: Int, val left: Int, val without: List<IncompleteBook>)

/** The person's collection. docs/SCHEMA.md says what each column holds; a change here is a change there. */
class Library private constructor(context: Context, name: String) : SQLiteOpenHelper(context, name, null, VERSION) {
    private val changesNow = MutableStateFlow(0)

    /** Counts the writes, so what's on screen is read again whoever wrote: a page, or the lookups in the background. */
    val changes: StateFlow<Int> = changesNow.asStateFlow()

    override fun onConfigure(database: SQLiteDatabase) = database.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(database: SQLiteDatabase) = (SCHEMA + SCANNING + REVIEWING + BOOKS + FACTS).forEach(database::execSQL)

    /** Loses nothing of the person's. Each step stays as it was released. */
    override fun onUpgrade(database: SQLiteDatabase, from: Int, to: Int) {
        if (from < 2) SCANNING.forEach(database::execSQL)
        if (from < 3) database.execSQL(REVIEWING)
        if (from < 4) (BOOKS + BOOKS_AGAIN).forEach(database::execSQL)
        if (from < 5) FACTS.forEach(database::execSQL)
    }

    /** Every copy, by title. */
    fun shelf(): List<ShelfCopy> = readableDatabase.rawQuery(
        """SELECT copy.id, item.id, item.kind, item.title, item.platform, copy.status, item.cover, item.catalogId,
           copy.completeness, copy.addedOn, copy.paidCents, copy.currency,
           (SELECT cents || ' ' || currency FROM value WHERE value.itemId = item.id AND value.completeness = copy.completeness
            AND value.deletedAt IS NULL ORDER BY value.asOf DESC, value.createdAt DESC LIMIT 1),
           copy.tags, copy.place, (SELECT GROUP_CONCAT(code, ' ') FROM barcode WHERE barcode.itemId = item.id), item.isLeft, item.author
           FROM copy JOIN item ON item.id = copy.itemId WHERE copy.deletedAt IS NULL AND item.deletedAt IS NULL
           ORDER BY item.title COLLATE LOCALIZED, item.id, copy.createdAt""", null,
    ).map { row ->
        ShelfCopy(
            id = row.getString(0), itemId = row.getString(1),
            kind = ItemKind.entries.firstOrNull { it.id == row.getString(2) } ?: ItemKind.Accessory,
            title = row.getString(3), platform = row.getString(4),
            status = CopyStatus.of(row.getString(5)),
            cover = row.getString(6), isMatched = !row.isNull(7),
            completeness = Completeness.entries.firstOrNull { it.id == row.getString(8) }, addedOn = row.getString(9)?.let(LocalDate::parse),
            paid = if (row.isNull(10)) null else Money(row.getLong(10), row.getString(11) ?: "USD"),
            value = row.getString(12)?.split(' ')?.let { (cents, currency) -> Money(cents.toLong(), currency) },
            tags = row.getString(13), place = row.getString(14), codes = row.getString(15)?.split(' ').orEmpty(),
            isLeft = row.getInt(16) == 1, author = row.getString(17),
        )
    }

    fun unmatched(withoutCover: Boolean = false): List<UnmatchedItem> = readableDatabase.rawQuery(
        """SELECT id, title, platform, country FROM item
           WHERE kind = 'game' AND catalogId IS NULL AND platform IS NOT NULL AND deletedAt IS NULL${if (withoutCover) " AND cover IS NULL" else ""}""", null,
    ).map { UnmatchedItem(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) }

    /** What the catalog knows fills what the item doesn't: a title or a publisher already there stays. */
    fun match(found: List<Pair<UnmatchedItem, CatalogMatch>>) = match(found, "COALESCE(CASE WHEN cover LIKE '${Photos.PREFIX}%' THEN cover END, ?, cover)")

    /** [cover]: what becomes of the cover, with a ? for the catalog's. A photo of the person's own stays, unless they picked the game. */
    private fun match(found: List<Pair<UnmatchedItem, CatalogMatch>>, cover: String) = writing { database ->
        for ((item, match) in found) database.execSQL(
            """UPDATE item SET catalogId = ?, cover = $cover, year = COALESCE(year, ?), developer = COALESCE(developer, ?),
               publisher = COALESCE(publisher, ?), genres = COALESCE(genres, ?), updatedAt = ? WHERE id = ?""",
            arrayOf<Any?>(match.id, match.cover(item.country), match.year, match.developer, match.publisher, match.genres, now(), item.id),
        )
    }

    /** Games the catalog knows and had no picture of. A newer one may. */
    fun withoutCover(): List<Coverless> = readableDatabase.rawQuery(
        "SELECT id, catalogId, country FROM item WHERE kind = 'game' AND catalogId IS NOT NULL AND cover IS NULL AND deletedAt IS NULL", null,
    ).map { Coverless(it.getString(0), it.getLong(1), it.getString(2)) }

    /** The person's own that items show, deleted ones too: they can come back. */
    fun photos(): Set<String> =
        readableDatabase.rawQuery("SELECT DISTINCT cover FROM item WHERE cover LIKE '${Photos.PREFIX}%'", null).map { it.getString(0) }.toSet()

    /** By item. A photo of the person's own, or the catalog's. Null for none. */
    fun setCovers(covers: Map<String, String?>) = writing { database ->
        for ((item, cover) in covers) {
            database.execSQL("UPDATE item SET cover = ?, updatedAt = ? WHERE id = ?", arrayOf<Any?>(cover, now(), item))
            // Without the person's own, a book's comes back.
            if (cover == null) askAgain(database, item)
        }
    }

    // What's known of a book

    /** Books that lack something Open Library may have, the last added first. Not those asked about since [since]. */
    fun booksToComplete(since: Instant): List<IncompleteBook> =
        books("$FINDABLE AND (summary IS NULL OR genres IS NULL OR cover IS NULL OR (pages IS NULL AND isbn IS NOT NULL)) AND $NOT_ASKED", since.toString())

    /** Every book that can be asked about and wasn't since [since], whatever is known of it. */
    fun booksToRefresh(since: Instant): List<IncompleteBook> = books("$FINDABLE AND $NOT_ASKED", since.toString())

    fun book(id: String): IncompleteBook? = books("id = ?", id).firstOrNull()

    /** How far a lookup of every book is, started at [since], and what's left without a description. */
    fun bookDetails(since: Instant?): BookDetails {
        val all = books("1")
        val names = Collator.getInstance()
        return BookDetails(all.size, all.count { it.canBeFound }, since?.let { booksToRefresh(it).size } ?: 0, books("summary IS NULL").sortedWith { a, b -> names.compare(a.title, b.title) })
    }

    private fun books(which: String, vararg values: String): List<IncompleteBook> = readableDatabase.rawQuery(
        """SELECT id, title, author, isbn FROM (SELECT item.*, (SELECT code FROM barcode WHERE itemId = item.id AND LENGTH(code) = 13
           AND SUBSTR(code, 1, 3) IN ('978', '979') ORDER BY code LIMIT 1) AS isbn FROM item WHERE kind = 'book' AND deletedAt IS NULL)
           WHERE id IN (SELECT itemId FROM copy WHERE deletedAt IS NULL) AND $which ORDER BY createdAt DESC, id""", values,
    ).map { IncompleteBook(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) }

    private val lookupsNow = MutableStateFlow(0)

    /** Counts the books asked about, those nothing was found for too. */
    val lookups: StateFlow<Int> = lookupsNow.asStateFlow()

    /**
     * Fills what [book] lacks, and only that. When it [replaces], what was found takes the place of what was there, but
     * never of a cover. One whose title or author was corrected meanwhile is asked about again.
     */
    fun complete(book: IncompleteBook, facts: BookFacts, replaces: Boolean = false) =
        writing({ it }) { database -> fill(database, book, facts, replaces) }.also { lookupsNow.update { it + 1 } }

    /** The same for one the person asked about. Null when nothing changed, or else what to put back. */
    fun refresh(book: IncompleteBook, facts: BookFacts): Before? = writing({ it != null }) { database ->
        before(database, "item", book.id, "pages", "genres", "summary", "cover")?.takeIf { fill(database, book, facts, replaces = true) }
    }.also { lookupsNow.update { it + 1 } }

    private fun fill(database: SQLiteDatabase, book: IncompleteBook, facts: BookFacts, replaces: Boolean): Boolean {
        val here = "id = ? AND title = ? AND IFNULL(author, '') = ? AND deletedAt IS NULL"
        val key = arrayOf(book.id, book.title, book.author.orEmpty())
        if (database.rawQuery("SELECT 1 FROM item WHERE $here", key).map { true }.isEmpty()) return false
        database.execSQL("INSERT OR REPLACE INTO lookup (itemId, askedAt) VALUES (?, ?)", arrayOf(book.id, now()))
        val found = mapOf("pages" to facts.pages, "genres" to facts.genres, "summary" to facts.summary, "cover" to facts.cover).filterValues { it != null }
        return found.count { (column, value) ->
            val isDue = if (replaces && column != "cover") "$column IS NOT ?1" else "$column IS NULL"
            database.compileStatement("UPDATE item SET $column = ?1, updatedAt = ?2 WHERE id = ?3 AND $isDue").use {
                if (value is Int) it.bindLong(1, value.toLong()) else it.bindString(1, value.toString())
                it.bindString(2, now())
                it.bindString(3, book.id)
                it.executeUpdateDelete() > 0
            }
        } > 0
    }

    private fun askAgain(database: SQLiteDatabase, item: String) = database.execSQL("DELETE FROM lookup WHERE itemId = ?", arrayOf(item))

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
        // A barcode learned since stays known, only without its item.
        database.execSQL(
            """UPDATE barcode SET itemId = NULL WHERE itemId IN
               (SELECT id FROM item WHERE importBatch = ? AND id NOT IN (SELECT itemId FROM copy))""", only,
        )
        // Values typed since, for an item that goes.
        database.delete("value", "itemId IN (SELECT id FROM item WHERE importBatch = ? AND id NOT IN (SELECT itemId FROM copy))", only)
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

    /** Everything about one item: its facts, its copies, and the last value known for each completeness. */
    fun item(id: String): ItemDetail? {
        val database = readableDatabase
        val copies = database.rawQuery(
            """SELECT id, status, completeness, conditionItem, conditionBox, conditionManual, conditionOther, paidCents, currency,
               addedOn, place, tags, notes, soldCents FROM copy WHERE itemId = ? AND deletedAt IS NULL ORDER BY status, createdAt""", arrayOf(id),
        ).map { row ->
            CopyDetail(
                id = row.getString(0), status = CopyStatus.of(row.getString(1)),
                completeness = Completeness.entries.firstOrNull { it.id == row.getString(2) },
                conditions = Conditions(row.int(3), row.int(4), row.int(5), row.int(6)),
                paid = if (row.isNull(7)) null else Money(row.getLong(7), row.getString(8) ?: "USD"),
                addedOn = row.getString(9)?.let(LocalDate::parse), place = row.getString(10), tags = row.getString(11), notes = row.getString(12),
                sold = if (row.isNull(13)) null else Money(row.getLong(13), row.getString(8) ?: "USD"),
            )
        }
        val values = database.rawQuery(
            "SELECT completeness, cents, currency, source, asOf FROM value WHERE itemId = ? AND deletedAt IS NULL ORDER BY asOf, createdAt", arrayOf(id),
        ).map { row ->
            row.getString(0) to ItemValue(Money(row.getLong(1), row.getString(2)), isImported = row.getString(3) == "import", LocalDate.parse(row.getString(4)))
        }.toMap()
        return database.rawQuery(
            "SELECT kind, title, platform, cover, year, developer, publisher, genres, catalogId, author, series, pages, summary FROM item WHERE id = ? AND deletedAt IS NULL", arrayOf(id),
        ).map { row ->
            ItemDetail(
                id = id, kind = ItemKind.entries.firstOrNull { it.id == row.getString(0) } ?: ItemKind.Accessory, title = row.getString(1),
                platform = row.getString(2), cover = row.getString(3), year = row.int(4), developer = row.getString(5),
                publisher = row.getString(6), genres = row.getString(7), catalogId = if (row.isNull(8)) null else row.getLong(8),
                copies = copies, values = Completeness.entries.mapNotNull { kind -> values[kind.id]?.let { kind to it } }.toMap(),
                author = row.getString(9), series = row.getString(10), pages = row.int(11), summary = row.getString(12),
            )
        }.firstOrNull()
    }

    fun save(item: String, copy: String?, edit: CopyEdit, value: Money?, isValueChanged: Boolean) = writing { database ->
        val id = copy ?: addCopy(database, item)
        database.update("copy", ContentValues().apply {
            put("completeness", edit.completeness?.id)
            put("conditionItem", edit.conditions.item)
            put("conditionBox", edit.conditions.box)
            put("conditionManual", edit.conditions.manual)
            put("conditionOther", edit.conditions.other)
            put("paidCents", edit.paid?.cents)
            // Without a price the currency stays: the price sold is in it too.
            (edit.paid ?: edit.sold)?.let { put("currency", it.currency) }
            if (edit.isSold) put("soldCents", edit.sold?.cents)
            put("addedOn", edit.addedOn?.toString())
            put("place", edit.place.ifBlank { null })
            put("tags", edit.tags.ifBlank { null })
            put("notes", edit.notes.ifBlank { null })
            put("updatedAt", now())
        }, "id = ?", arrayOf(id))
        val completeness = edit.completeness
        if (isValueChanged && completeness != null) {
            if (value == null) database.execSQL(
                "UPDATE value SET deletedAt = ?, updatedAt = ? WHERE itemId = ? AND completeness = ? AND deletedAt IS NULL",
                arrayOf(now(), now(), item, completeness.id),
            ) else database.insertOrThrow("value", null, record(null).apply {
                put("itemId", item)
                put("completeness", completeness.id)
                put("cents", value.cents)
                put("currency", value.currency)
                put("source", "typed")
                put("asOf", LocalDate.now().toString())
            })
        }
    }

    fun setDeleted(copy: String, isDeleted: Boolean) = writing { database ->
        database.execSQL("UPDATE copy SET deletedAt = ?, updatedAt = ? WHERE id = ?", arrayOf<Any?>(if (isDeleted) now() else null, now(), copy))
    }

    // What can be taken back

    /** What a row was before a change to it. */
    class Before internal constructor(internal val table: String, internal val id: String, internal val values: ContentValues)

    private fun before(database: SQLiteDatabase, table: String, id: String, vararg columns: String): Before? =
        database.query(table, columns, "id = ?", arrayOf(id), null, null, null).map { row ->
            Before(table, id, ContentValues().apply {
                for ((index, column) in columns.withIndex()) when (row.getType(index)) {
                    Cursor.FIELD_TYPE_NULL -> putNull(column)
                    Cursor.FIELD_TYPE_INTEGER -> put(column, row.getLong(index))
                    else -> put(column, row.getString(index))
                }
            })
        }.firstOrNull()

    fun putBack(before: Before) = writing { database ->
        database.update(before.table, ContentValues(before.values).apply { put("updatedAt", now()) }, "id = ?", arrayOf(before.id))
        Unit
    }

    /** A wanted copy was bought today: it moves to the collection. */
    fun buy(copy: String, completeness: Completeness?, paid: Money?): Before? = writing { database ->
        before(database, "copy", copy, "status", "completeness", "paidCents", "currency", "addedOn")?.also {
            database.update("copy", ContentValues().apply {
                put("status", CopyStatus.Owned.id)
                put("completeness", completeness?.id)
                put("paidCents", paid?.cents)
                paid?.let { put("currency", it.currency) }
                put("addedOn", LocalDate.now().toString())
                put("updatedAt", now())
            }, "id = ?", arrayOf(copy))
        }
    }

    /** It leaves the collection, with what it was sold for. [price] is in the currency of the price paid, when there is one. */
    fun sell(copy: String, price: Money?): Before? = move(copy, CopyStatus.Sold, price)

    /** Not sold after all. */
    fun keep(copy: String): Before? = move(copy, CopyStatus.Owned, null)

    private fun move(copy: String, status: CopyStatus, sold: Money?): Before? = writing { database ->
        before(database, "copy", copy, "status", "soldCents", "currency")?.also {
            database.update("copy", ContentValues().apply {
                put("status", status.id)
                put("soldCents", sold?.cents)
                sold?.let { put("currency", it.currency) }
                put("updatedAt", now())
            }, "id = ?", arrayOf(copy))
        }
    }

    /** The person says which of the catalog's games an item is. */
    fun link(item: String, match: CatalogMatch, platform: String): Before? {
        val (was, country) = writing { database ->
            before(database, "item", item, "catalogId", "platform", "cover", "year", "developer", "publisher", "genres") to
                database.rawQuery("SELECT country FROM item WHERE id = ?", arrayOf(item)).map { it.getString(0) }.firstOrNull()
        }
        match(listOf(UnmatchedItem(item, match.title, "", country) to match), "COALESCE(?, cover)")
        // One added by hand may have none.
        writing { it.execSQL("UPDATE item SET platform = ? WHERE id = ? AND IFNULL(platform, '') = ''", arrayOf(platform, item)) }
        return was
    }

    /** The catalog doesn't have it: the item stays as it is, and isn't to review anymore. */
    fun leave(item: String): Before? = writing { database ->
        before(database, "item", item, "isLeft")?.also {
            database.execSQL("UPDATE item SET isLeft = 1, updatedAt = ? WHERE id = ?", arrayOf(now(), item))
        }
    }

    // Scanning

    /** A box in front of the camera. One already known is settled now; the others wait for a lookup. */
    fun scan(code: String) = writing { database ->
        // Seen again before it was settled: the same box, moved to the top.
        database.delete("scan", "code = ? AND state IN ('waiting', 'review')", arrayOf(code))
        val id = UUID.randomUUID().toString()
        database.insertOrThrow("scan", null, record(null).apply {
            put("id", id)
            put("code", code)
            put("state", ScanState.Waiting.id)
        })
        val known = database.rawQuery("SELECT itemId FROM barcode WHERE code = ?", arrayOf(code)).map { it.getString(0) }
        if (known.isNotEmpty()) settle(database, id, known.first())
    }

    /** What's known of a barcode already asked about: its name in shops, its item, and whether that guess was refused. */
    fun known(code: String): KnownCode? = readableDatabase.rawQuery("SELECT name, itemId, isRefused FROM barcode WHERE code = ?", arrayOf(code))
        .map { KnownCode(it.getString(0), it.getString(1), it.getInt(2) == 1) }.firstOrNull()

    /** Yours now, or on the wishlist. One that was wanted moves instead of being added. */
    fun take(item: String, status: CopyStatus): Taken = writing { database ->
        val wanted = copyOf(database, item, CopyStatus.Wanted)
        if (wanted != null) {
            database.execSQL("UPDATE copy SET status = ?, updatedAt = ? WHERE id = ?", arrayOf(status.id, now(), wanted))
            Taken(wanted, status, wasWanted = true)
        } else {
            val copy = addCopy(database, item)
            database.execSQL("UPDATE copy SET status = ? WHERE id = ?", arrayOf(status.id, copy))
            Taken(copy, status, wasWanted = false)
        }
    }

    fun undo(taken: Taken) {
        if (!taken.wasWanted) return setDeleted(taken.copy, true)
        writing { it.execSQL("UPDATE copy SET status = 'wanted', updatedAt = ? WHERE id = ?", arrayOf(now(), taken.copy)) }
    }

    fun waitingCodes(): List<String> = readableDatabase.rawQuery(
        "SELECT code FROM scan WHERE state = 'waiting' GROUP BY code ORDER BY MIN(createdAt)", null,
    ).map { it.getString(0) }

    /** What the service said of [code], kept so it's never asked again, and the game that is, when the catalog has it. */
    fun answer(code: String, name: String?, match: FoundGame?) = answer(code, name) { database -> match?.let { itemFor(database, it) } }

    /** The same, for what was found online. Null when nobody knows it. */
    fun answer(code: String, name: String?, found: Found?) = answer(code, name) { database -> found?.let { itemFor(database, it, code) } }

    private fun answer(code: String, name: String?, itemOf: (SQLiteDatabase) -> String?) = writing { database ->
        val item = itemOf(database)
        database.execSQL("DELETE FROM barcode WHERE code = ?", arrayOf(code))
        database.insertOrThrow("barcode", null, record(null).apply {
            put("code", code)
            put("name", name)
            put("itemId", item)
        })
        database.rawQuery("SELECT id FROM scan WHERE code = ? AND state IN ('waiting', 'review') ORDER BY createdAt", arrayOf(code))
            .map { it.getString(0) }.forEach { settle(database, it, item) }
    }

    /** The person says which game a scan is. */
    fun choose(scan: String, match: FoundGame) = choose(scan) { database -> itemFor(database, match) }

    fun choose(scan: String, found: Found) = choose(scan) { database -> itemFor(database, found, null) }

    private fun choose(scan: String, itemOf: (SQLiteDatabase) -> String) {
        val (code, name) = readableDatabase.rawQuery(
            "SELECT scan.code, barcode.name FROM scan LEFT JOIN barcode ON barcode.code = scan.code WHERE scan.id = ?", arrayOf(scan),
        ).map { it.getString(0) to it.getString(1) }.firstOrNull() ?: return
        answer(code, name, itemOf)
    }

    // By hand

    /** Something the catalog doesn't have, in the collection. Gives its item. */
    fun addByHand(edit: ItemEdit, country: String?): String = writing { database ->
        val item = itemFor(database, edit, country)
        if (copyOf(database, item, null) == null) addCopy(database, item)
        item
    }

    fun wishByHand(edit: ItemEdit, country: String?) {
        take(writing { itemFor(it, edit, country) }, CopyStatus.Wanted)
    }

    /** The barcode is this one's from now on. */
    fun chooseByHand(scan: String, edit: ItemEdit, country: String?) = choose(scan) { database -> itemFor(database, edit, country) }

    fun editItem(item: String, edit: ItemEdit) = writing { database ->
        // Under another name it's another book: what was found for the first one isn't about it.
        val isSame = database.rawQuery("SELECT 1 FROM item WHERE id = ? AND title = ? AND IFNULL(author, '') = ?", arrayOf(item, edit.title, edit.author.orEmpty())).map { true }.isNotEmpty()
        database.update("item", record(edit).apply {
            if (edit.kind == ItemKind.Book && !isSame) for (column in listOf("pages", "genres", "summary")) putNull(column)
        }, "id = ?", arrayOf(item))
        askAgain(database, item)
        Unit
    }

    private fun record(edit: ItemEdit) = ContentValues().apply {
        put("kind", edit.kind.id)
        put("title", edit.title)
        put("platform", edit.platform)
        put("author", edit.author)
        put("series", edit.series)
        put("cover", edit.cover)
        put("updatedAt", now())
    }

    /** One already here under the same name is the same. A new one isn't to review: the person knows the catalog doesn't have it. */
    private fun itemFor(database: SQLiteDatabase, edit: ItemEdit, country: String?): String {
        val known = database.rawQuery(
            """SELECT item.id FROM item LEFT JOIN copy ON copy.itemId = item.id AND copy.deletedAt IS NULL
               WHERE kind = ? AND title = ? COLLATE NOCASE AND IFNULL(platform, '') = ? AND IFNULL(author, '') = ? COLLATE NOCASE
               AND item.deletedAt IS NULL ORDER BY copy.id IS NULL LIMIT 1""",
            arrayOf(edit.kind.id, edit.title, edit.platform.orEmpty(), edit.author.orEmpty()),
        ).map { it.getString(0) }.firstOrNull()
        if (known != null) {
            if (edit.cover != null) database.execSQL("UPDATE item SET cover = ?, updatedAt = ? WHERE id = ?", arrayOf(edit.cover, now(), known))
            return known
        }
        val item = record(null).apply {
            putAll(record(edit))
            put("country", country)
            put("isLeft", 1)
        }
        database.insertOrThrow("item", null, item)
        return item.getAsString("id")
    }

    /** Names the service gave that no game was found for, to try again with a newer catalog. */
    fun unmatchedNames(): List<Pair<String, String>> = readableDatabase.rawQuery(
        "SELECT DISTINCT barcode.code, name FROM barcode JOIN scan ON scan.code = barcode.code WHERE barcode.itemId IS NULL AND name IS NOT NULL AND isRefused = 0 AND state = 'review'", null,
    ).map { it.getString(0) to it.getString(1) }

    /** Adds a game picked by its title, or gives the item when it's already here. */
    fun add(match: FoundGame): String = add { itemFor(it, match) }
    fun add(found: Found): String = add { itemFor(it, found, null) }

    private fun add(itemOf: (SQLiteDatabase) -> String): String = writing { database ->
        val item = itemOf(database)
        if (copyOf(database, item, null) == null) addCopy(database, item)
        item
    }

    /** Puts a game picked by its title on the wishlist, once. One that's owned can be wanted again. */
    fun wish(match: FoundGame) {
        take(writing { itemFor(it, match) }, CopyStatus.Wanted)
    }

    fun wish(found: Found) {
        take(writing { itemFor(it, found, null) }, CopyStatus.Wanted)
    }

    /** One more of a game that was already there, or that was wanted. */
    fun addAnother(scan: String) = writing { database ->
        val item = database.rawQuery("SELECT itemId FROM scan WHERE id = ?", arrayOf(scan)).map { it.getString(0) }.firstOrNull()
        if (item != null) mark(database, scan, ScanState.Added, item, addCopy(database, item))
    }

    /** The one on the wishlist was bought. */
    fun buy(scan: String) = writing { database ->
        val item = database.rawQuery("SELECT itemId FROM scan WHERE id = ?", arrayOf(scan)).map { it.getString(0) }.firstOrNull()
        val copy = item?.let { copyOf(database, it, CopyStatus.Wanted) }
        if (item != null && copy != null) {
            database.execSQL("UPDATE copy SET status = 'owned', updatedAt = ? WHERE id = ?", arrayOf(now(), copy))
            mark(database, scan, ScanState.Bought, item, copy)
        }
    }

    /** Takes back what a scan did, and the scan. */
    fun undoScan(scan: String) = writing { database ->
        takeBack(database, scan)
        database.delete("scan", "id = ?", arrayOf(scan))
        Unit
    }

    /** The barcode was taken for another game: what that did is undone, and it isn't guessed again. */
    fun refuse(scan: String) = writing { database ->
        takeBack(database, scan)
        database.execSQL(
            "UPDATE barcode SET itemId = NULL, isRefused = 1, updatedAt = ? WHERE code = (SELECT code FROM scan WHERE id = ?)", arrayOf(now(), scan),
        )
        mark(database, scan, ScanState.Review, null, null)
    }

    private fun takeBack(database: SQLiteDatabase, scan: String) {
        val done = database.rawQuery("SELECT state, copyId FROM scan WHERE id = ?", arrayOf(scan)).map { it.getString(0) to it.getString(1) }.firstOrNull()
        when (done?.first) {
            ScanState.Added.id -> database.execSQL("UPDATE copy SET deletedAt = ?, updatedAt = ? WHERE id = ?", arrayOf(now(), now(), done.second))
            ScanState.Bought.id -> database.execSQL("UPDATE copy SET status = 'wanted', updatedAt = ? WHERE id = ?", arrayOf(now(), done.second))
        }
    }

    /** The scans on screen, last first. Those that are settled go when the next session starts. */
    fun scans(): List<Scan> = readableDatabase.rawQuery(
        """SELECT scan.id, scan.code, scan.state, scan.itemId, COALESCE(item.title, barcode.name), item.platform, item.cover, item.kind, item.author
           FROM scan LEFT JOIN item ON item.id = scan.itemId LEFT JOIN barcode ON barcode.code = scan.code
           ORDER BY scan.createdAt DESC, scan.rowid DESC""", null,
    ).map { row ->
        Scan(
            id = row.getString(0), code = row.getString(1), state = ScanState.entries.first { it.id == row.getString(2) },
            itemId = row.getString(3), title = row.getString(4), platform = row.getString(5), cover = row.getString(6),
            kind = ItemKind.entries.firstOrNull { it.id == row.getString(7) }, author = row.getString(8),
        )
    }

    fun clearSettledScans() = writing { database ->
        database.delete("scan", "state NOT IN ('waiting', 'review')", null)
        Unit
    }

    private fun settle(database: SQLiteDatabase, scan: String, item: String?) {
        if (item == null) return mark(database, scan, ScanState.Review, null, null)
        when {
            copyOf(database, item, CopyStatus.Owned) != null -> mark(database, scan, ScanState.Owned, item, null)
            copyOf(database, item, CopyStatus.Wanted) != null -> mark(database, scan, ScanState.Wanted, item, null)
            else -> mark(database, scan, ScanState.Added, item, addCopy(database, item))
        }
    }

    private fun mark(database: SQLiteDatabase, scan: String, state: ScanState, item: String?, copy: String?) = database.execSQL(
        "UPDATE scan SET state = ?, itemId = ?, copyId = ?, updatedAt = ? WHERE id = ?", arrayOf<Any?>(state.id, item, copy, now(), scan),
    )

    /** Without a [status], yours or wanted: one that was sold isn't here anymore. */
    private fun copyOf(database: SQLiteDatabase, item: String, status: CopyStatus?): String? = database.rawQuery(
        "SELECT id FROM copy WHERE itemId = ? AND deletedAt IS NULL AND status ${if (status == null) "!=" else "="} ? LIMIT 1", arrayOf(item, (status ?: CopyStatus.Sold).id),
    ).map { it.getString(0) }.firstOrNull()

    private fun addCopy(database: SQLiteDatabase, item: String): String {
        val copy = record(null).apply {
            put("itemId", item)
            put("status", CopyStatus.Owned.id)
            put("addedOn", LocalDate.now().toString())
        }
        database.insertOrThrow("copy", null, copy)
        return copy.getAsString("id")
    }

    /** The item for a catalog's game: the one with a copy before one left without. */
    private fun itemFor(database: SQLiteDatabase, found: FoundGame): String {
        val match = found.match
        val (isIt, arguments) =
            if (found.isElsewhere) "kind = 'game' AND title = ? AND platform = ?" to arrayOf(match.title, found.platform)
            else "catalogId = ?" to arrayOf("${match.id}")
        val known = database.rawQuery(
            """SELECT item.id FROM item LEFT JOIN copy ON copy.itemId = item.id AND copy.deletedAt IS NULL
               WHERE $isIt AND item.deletedAt IS NULL ORDER BY copy.id IS NULL, copy.status, item.createdAt LIMIT 1""", arguments,
        ).map { it.getString(0) }.firstOrNull()
        if (known != null) return known
        val item = record(null).apply {
            put("kind", ItemKind.Game.id)
            put("title", match.title)
            put("platform", found.platform)
            put("country", found.country)
            put("developer", match.developer)
            put("publisher", match.publisher)
            put("genres", match.genres)
            if (!found.isElsewhere) {
                put("year", match.year)
                put("catalogId", match.id)
                put("cover", match.cover(found.country))
            }
        }
        database.insertOrThrow("item", null, item)
        return item.getAsString("id")
    }

    private fun itemFor(database: SQLiteDatabase, found: Found, code: String?): String = when (found) {
        is FoundBook -> itemFor(database, found, code)
        is FoundMovie -> itemFor(database, found)
    }

    /** The item for a movie in its format: one already here, of the same year when both are known. */
    private fun itemFor(database: SQLiteDatabase, movie: FoundMovie): String {
        val known = database.rawQuery(
            """SELECT item.id FROM item LEFT JOIN copy ON copy.itemId = item.id AND copy.deletedAt IS NULL
               WHERE kind = 'movie' AND title = ? COLLATE NOCASE AND platform = ? AND (year IS NULL OR ? IN ('', CAST(year AS TEXT))) AND item.deletedAt IS NULL
               ORDER BY copy.id IS NULL, copy.status, item.createdAt LIMIT 1""", arrayOf(movie.title, movie.format.catalogName, movie.year?.toString().orEmpty()),
        ).map { it.getString(0) }.firstOrNull()
        if (known != null) return known
        val item = record(null).apply {
            put("kind", ItemKind.Movie.id)
            put("title", movie.title)
            put("platform", movie.format.catalogName)
            put("author", movie.director)
            put("year", movie.year)
            put("cover", movie.cover)
        }
        database.insertOrThrow("item", null, item)
        return item.getAsString("id")
    }

    /**
     * The item for a book: one already here under the same title and author. With an [isbn], one that has a number of its
     * own is another edition.
     */
    private fun itemFor(database: SQLiteDatabase, book: FoundBook, isbn: String?): String {
        val known = database.rawQuery(
            """SELECT item.id FROM item LEFT JOIN copy ON copy.itemId = item.id AND copy.deletedAt IS NULL
               WHERE kind = 'book' AND title = ? COLLATE NOCASE AND IFNULL(author, '') = ? COLLATE NOCASE AND item.deletedAt IS NULL
               AND (? = '' OR NOT EXISTS (SELECT 1 FROM barcode WHERE barcode.itemId = item.id))
               ORDER BY copy.id IS NULL, copy.status, item.createdAt LIMIT 1""", arrayOf(book.title, book.author.orEmpty(), isbn.orEmpty()),
        ).map { it.getString(0) }.firstOrNull()
        if (known != null) return known
        val item = record(null).apply {
            put("kind", ItemKind.Book.id)
            put("title", book.title)
            put("author", book.author)
            put("series", book.series)
            put("publisher", book.publisher)
            put("year", book.year)
            put("cover", book.cover)
        }
        database.insertOrThrow("item", null, item)
        return item.getAsString("id")
    }

    private fun Cursor.int(column: Int): Int? = if (isNull(column)) null else getInt(column)

    private fun record(batch: String?) = ContentValues().apply {
        put("id", UUID.randomUUID().toString())
        put("createdAt", now())
        put("updatedAt", now())
        put("importBatch", batch)
    }

    private fun now() = Instant.now().toString()

    private fun <T> writing(isChange: (T) -> Boolean = { true }, body: (SQLiteDatabase) -> T): T {
        val database = writableDatabase
        var says = true
        database.beginTransaction()
        try {
            return body(database).also {
                database.setTransactionSuccessful()
                says = isChange(it)
            }
        } finally {
            database.endTransaction()
            if (says) changesNow.update { it + 1 }
        }
    }

    private fun <T> Cursor.map(read: (Cursor) -> T): List<T> = use { buildList { while (it.moveToNext()) add(read(it)) } }

    // Backups

    /** Everything but the scans, which are this phone's own. */
    fun backup(): Backup {
        val database = readableDatabase
        // One moment for all the tables.
        database.beginTransaction()
        try {
            return Backup(Instant.now(), VERSION, tables(database))
        } finally {
            database.endTransaction()
        }
    }

    private fun tables(database: SQLiteDatabase): Tables = KEPT.associateWith { table ->
        database.rawQuery("SELECT * FROM $table ORDER BY createdAt, id", null).map { row ->
            buildMap {
                for (column in 0 until row.columnCount) if (!row.isNull(column)) put(
                    row.getColumnName(column), if (row.getType(column) == Cursor.FIELD_TYPE_INTEGER) row.getLong(column) else row.getString(column),
                )
            }
        }
    }

    /** [backup] instead of what's here: all of it, or nothing changes. */
    fun restore(backup: Backup) = writing { database ->
        for (table in listOf("scan", "lookup")) database.delete(table, null, null)
        replace(database, backup.tables)
    }

    private fun replace(database: SQLiteDatabase, tables: Tables) {
        for (table in KEPT.reversed()) database.delete(table, null, null)
        for (table in KEPT) {
            val columns = columns(database, table)
            for (row in tables[table].orEmpty()) database.insertOrThrow(table, null, cells(row, columns.filter { it in row }))
        }
    }

    private fun columns(database: SQLiteDatabase, table: String): List<String> = database.rawQuery("PRAGMA table_info($table)", null).map { it.getString(1) }

    private fun cells(row: Row, columns: List<String>) = ContentValues().apply {
        for (column in columns) when (val value = row[column]) {
            null -> putNull(column)
            is Number -> put(column, value.toLong())
            else -> put(column, value.toString())
        }
    }

    // Sync

    /** This phone's first sync. Gives what can't be kept yet, as [apply] does. */
    fun join(remote: SyncRecords): Set<String> = writing { database ->
        val joined = Merging.join(tables(database), remote)
        replace(database, joined.tables)
        for ((column, ids) in listOf("itemId" to joined.items, "copyId" to joined.copies)) {
            for ((old, new) in ids) database.execSQL("UPDATE scan SET $column = ? WHERE $column = ?", arrayOf(new, old))
        }
        joined.held
    }

    /** Says nothing changed when nothing did: a change here starts a sync. */
    fun apply(incoming: SyncRecords, sent: SyncRecords, known: SyncRecords): Set<String> = writing({ it.writes.isNotEmpty() || it.forgotten.isNotEmpty() }) { database ->
        Merging.apply(tables(database), incoming, sent, known, now()).also { applied ->
            for (code in applied.forgotten) database.delete("barcode", "code = ?", arrayOf(code))
            val columns = KEPT.associateWith { columns(database, it) }
            for ((table, row) in applied.writes) {
                // Every column: one that's empty now has to be emptied.
                val cells = cells(row, columns.getValue(table))
                if (database.update(table, cells, "id = ?", arrayOf(cells.getAsString("id"))) == 0) database.insertOrThrow(table, null, cells)
            }
        }
    }.held

    companion object {
        const val VERSION = 5

        /** In the order they refer to each other. */
        private val KEPT = listOf("item", "copy", "value", "barcode")
        private const val FINDABLE = "(isbn IS NOT NULL OR author IS NOT NULL)"
        private const val NOT_ASKED = "id NOT IN (SELECT itemId FROM lookup WHERE askedAt > ?)"
        private val open = HashMap<String, Library>()

        /** One for each file, whoever asks: two would lock each other out. */
        fun open(context: Context, name: String = "library.db"): Library =
            synchronized(open) { open.getOrPut(name) { Library(context.applicationContext, name) } }

        private const val RECORD = "id TEXT PRIMARY KEY NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, deletedAt TEXT, importBatch TEXT"
        private val SCANNING = listOf(
            "CREATE TABLE barcode($RECORD, code TEXT NOT NULL UNIQUE, name TEXT, itemId TEXT REFERENCES item(id), isRefused INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE scan($RECORD, code TEXT NOT NULL, state TEXT NOT NULL, itemId TEXT, copyId TEXT)",
        )
        private const val REVIEWING = "ALTER TABLE item ADD COLUMN isLeft INTEGER NOT NULL DEFAULT 0"
        private val BOOKS = listOf("ALTER TABLE item ADD COLUMN author TEXT", "ALTER TABLE item ADD COLUMN series TEXT")

        private val FACTS = listOf(
            "ALTER TABLE item ADD COLUMN pages INTEGER", "ALTER TABLE item ADD COLUMN summary TEXT",
            "CREATE TABLE lookup(itemId TEXT PRIMARY KEY NOT NULL, askedAt TEXT NOT NULL)",
        )

        /** Books scanned before were looked up where there are none: they are asked about again. */
        private val BOOKS_AGAIN = listOf(
            "DELETE FROM barcode WHERE itemId IS NULL AND LENGTH(code) = 13 AND SUBSTR(code, 1, 3) IN ('978', '979')",
            "UPDATE scan SET state = 'waiting' WHERE state = 'review' AND LENGTH(code) = 13 AND SUBSTR(code, 1, 3) IN ('978', '979')",
        )
        private val SCHEMA = listOf(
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
