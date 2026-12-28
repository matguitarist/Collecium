package io.github.matguitarist.collecium.data

import io.github.matguitarist.androidlib.sync.SyncEngine
import io.github.matguitarist.androidlib.sync.SyncFields
import io.github.matguitarist.androidlib.sync.SyncRecords
import io.github.matguitarist.collecium.backup.Row

typealias Tables = Map<String, List<Row>>

/**
 * How two devices' collections become one. The Mac's Merging.swift does the same: shared/sync.json holds both to it.
 * Nothing here touches a file: it takes rows and gives rows.
 */
object Merging {
    /** [needed] columns are never empty. */
    private class Table(val name: String, val needed: Set<String>, val columns: List<String>)

    /** In the order they refer to each other. */
    private val tables = listOf(
        Table("item", setOf("kind", "title"), listOf(
            "createdAt", "updatedAt", "kind", "title", "platform", "country", "year", "developer", "publisher", "genres", "catalogId", "cover", "isLeft", "author", "series",
            "pages", "summary",
        )),
        Table("copy", setOf("itemId", "status"), listOf(
            "createdAt", "updatedAt", "itemId", "status", "completeness", "conditionItem", "conditionBox", "conditionManual", "conditionOther",
            "paidCents", "soldCents", "currency", "addedOn", "place", "tags", "notes", "importKey",
        )),
        Table("value", setOf("itemId", "completeness", "cents", "currency", "source", "asOf"), listOf(
            "createdAt", "updatedAt", "itemId", "completeness", "cents", "currency", "source", "asOf",
        )),
        // One row a code, so its code is its name everywhere: two phones that scan one box agree.
        Table("barcode", emptySet(), listOf("createdAt", "updatedAt", "name", "itemId", "isRefused")),
    )

    private fun key(table: String, row: Row): String = row[if (table == "barcode") "code" else "id"] as? String ?: ""
    private fun isLive(row: Row) = "deletedAt" !in row
    private fun isGone(fields: SyncFields?) = fields?.get(SyncEngine.DELETED) == true
    private fun split(record: String) = record.substringBefore('/') to record.substringAfter('/', "")

    /** Null for an empty one, and for what a column can't hold. */
    private fun cell(value: Any?): Any? = when (value) {
        is String -> value
        is Number -> value.toLong()
        else -> null
    }

    // To sync

    /** What isn't deleted, with the empty columns said to be empty. What's this device's own stays out: scans, imports. */
    fun records(here: Tables): SyncRecords = buildMap {
        for (table in tables) for (row in here[table.name].orEmpty()) {
            if (isLive(row)) put("${table.name}/${key(table.name, row)}", table.columns.associateWith { row[it] })
        }
    }

    /** A row from another device's record, null when it says too little to be one. */
    private fun row(table: Table, key: String, fields: SyncFields): Row? = buildMap<String, Any> {
        put("id", key)
        for (column in table.columns) cell(fields[column])?.let { put(column, it) }
        if (table.name == "item") putIfAbsent("isLeft", 0L)
        if (table.name == "barcode") {
            put("code", key)
            putIfAbsent("isRefused", 0L)
        }
    }.takeIf { row -> (table.needed + "createdAt" + "updatedAt").all { it in row } }

    // The first time

    /**
     * @param tables all of it, instead of what was here.
     * @param items what took another id, by its old one: this device's scans still point there.
     */
    data class Joined(val tables: Tables, val items: Map<String, String>, val copies: Map<String, String>, val held: Set<String>)

    /**
     * This device's first sync. The same row on both sides (one of them came from the other's backup) is taken as it was
     * last changed. The same thing under two ids becomes the other side's, which gets what it didn't know from here.
     */
    fun join(here: Tables, remote: SyncRecords): Joined {
        val there = tables.associate { it.name to HashMap<String, Row>() }
        val gone = tables.associate { it.name to HashSet<String>() }
        val held = HashSet<String>()
        for ((record, fields) in remote) {
            val (name, key) = split(record)
            val table = tables.firstOrNull { it.name == name }
            val row = table?.let { row(it, key, fields) }
            when {
                table == null -> held += record
                isGone(fields) -> gone.getValue(name) += key
                row != null -> there.getValue(name)[key] = row
                else -> held += record
            }
        }
        fun rows(table: String) = here[table].orEmpty().sortedWith(inOrder)
        fun theirs(table: String) = there.getValue(table)
        fun isGone(table: String, key: String) = key in gone.getValue(table)

        // Items
        val copied = rows("copy").filter { isLive(it) && !isGone("copy", key("copy", it)) }.map { it["itemId"] }.toSet()
        val items = HashMap<String, Row>()
        val movedItems = HashMap<String, String>()
        val known = rows("item").map { key("item", it) }.toSet()
        val strangers = theirs("item").values.filter { key("item", it) !in known }.sortedWith(inOrder)
        for (mine in rows("item")) {
            val id = key("item", mine)
            val same = theirs("item")[id]
            // Deleted there, but a copy made here since still needs it.
            if (same == null && isGone("item", id) && id !in copied) continue
            val match = if (same == null && isLive(mine)) strangers.firstOrNull { isSame(mine, it) } else null
            when {
                same != null -> items[id] = newer(mine, same)
                match == null -> items[id] = mine
                else -> {
                    val other = key("item", match)
                    movedItems[id] = other
                    items[other] = filled(items[other] ?: match, mine)
                }
            }
        }
        for ((id, row) in theirs("item")) items.putIfAbsent(id, row)

        fun moved(row: Row): Row = movedItems[row["itemId"]]?.let { row + ("itemId" to it) } ?: row
        fun hasItem(row: Row) = row["itemId"].let { it == null || it in items }

        // Copies: one here is one there when an import says so, or else one for one, in the order they came.
        val copies = HashMap<String, Row>()
        val movedCopies = HashMap<String, String>()
        val taken = HashSet<String>()
        val mineIds = rows("copy").map { key("copy", it) }.toSet()
        val free = theirs("copy").values.filter { key("copy", it) !in mineIds }.sortedWith(inOrder)
        for (was in rows("copy")) {
            val mine = moved(was)
            val id = key("copy", mine)
            val same = theirs("copy")[id]
            if (same == null && isGone("copy", id)) continue
            val match = if (same == null && isLive(mine)) free.firstOrNull {
                val line = mine["importKey"]
                val other = it["importKey"]
                when {
                    key("copy", it) in taken -> false
                    line != null && other != null -> line == other
                    else -> was["itemId"] in movedItems && it["itemId"] == mine["itemId"] && it["status"] == mine["status"]
                }
            } else null
            when {
                same != null -> copies[id] = newer(mine, same)
                match == null -> copies[id] = mine
                else -> {
                    val other = key("copy", match)
                    taken += other
                    movedCopies[id] = other
                    copies[other] = filled(match, mine)
                }
            }
        }
        for ((id, row) in theirs("copy")) if (id !in copies) if (hasItem(row)) copies[id] = row else held += "copy/$id"

        // Values: the same one said twice is one.
        val values = HashMap<String, Row>()
        val told = listOf("itemId", "completeness", "cents", "currency", "source", "asOf")
        for (mine in rows("value").map(::moved)) {
            val id = key("value", mine)
            val same = theirs("value")[id]
            when {
                same != null -> values[id] = newer(mine, same)
                isGone("value", id) || theirs("value").values.any { row -> told.all { row[it] == mine[it] } } -> Unit
                else -> values[id] = mine
            }
        }
        for ((id, row) in theirs("value")) if (id !in values) if (hasItem(row)) values[id] = row else held += "value/$id"

        // Barcodes: one that knows its item before one that doesn't, then the last change.
        val barcodes = HashMap<String, Row>()
        for (mine in rows("barcode").map(::moved)) {
            val code = key("barcode", mine)
            val same = theirs("barcode")[code]?.plus("id" to mine.getValue("id"))
            barcodes[code] = when {
                same == null -> mine
                ("itemId" in mine) == ("itemId" in same) -> newer(mine, same)
                "itemId" in mine -> mine
                else -> same
            }
        }
        for ((code, row) in theirs("barcode")) barcodes.putIfAbsent(code, row)
        for (code in barcodes.filterValues { !hasItem(it) }.keys) {
            barcodes -= code
            if (code in theirs("barcode")) held += "barcode/$code"
        }

        val all = mapOf("item" to items, "copy" to copies.filterValues(::hasItem), "value" to values.filterValues(::hasItem), "barcode" to barcodes)
        return Joined(all.mapValues { it.value.values.sortedWith(inOrder) }, movedItems, movedCopies, held)
    }

    /** The one changed last. The other side's when it can't be told. */
    private fun newer(mine: Row, theirs: Row): Row =
        if (moment(mine["updatedAt"]) > moment(theirs["updatedAt"])) mine else theirs + mine.filterKeys { it == "importBatch" }

    /** Devices write a moment with none, three or up to nine decimals: without the Z they sort as they should. */
    private fun moment(cell: Any?): String = (cell as? String).orEmpty().substringBefore('Z')

    /** In the order they were made. */
    private val inOrder = compareBy<Row>({ moment(it["createdAt"]) }, { it["id"] as? String ?: "" })

    private val money = setOf("paidCents", "soldCents", "currency")

    /** What [theirs] doesn't say, from [mine]. A price goes with its currency. */
    private fun filled(theirs: Row, mine: Row): Row {
        fun hasMoney(row: Row) = "paidCents" in row || "soldCents" in row
        val row = theirs + mine.filterKeys { it !in theirs && it != "importBatch" && it !in money }
        return if (!hasMoney(theirs) && hasMoney(mine)) row - money + mine.filterKeys { it in money } else row
    }

    /** The same thing: the same game of the catalog, or the same names. */
    private fun isSame(a: Row, b: Row): Boolean {
        fun isAlike(column: String) = (a[column] as? String).orEmpty().lowercase() == (b[column] as? String).orEmpty().lowercase()
        fun agree(column: String) = column !in a || column !in b || a[column] == b[column]
        if (a["kind"] != b["kind"] || !agree("country")) return false
        if ("catalogId" in a && "catalogId" in b) return a["catalogId"] == b["catalogId"]
        return isAlike("title") && when (a["kind"]) {
            "book" -> isAlike("author")
            "movie" -> isAlike("platform") && agree("year")
            else -> isAlike("platform") && isAlike("author")
        }
    }

    // Every time

    /** A row, whole. One with its id is replaced. */
    data class Write(val table: String, val row: Row)

    /**
     * @param writes in the order to write them.
     * @param forgotten barcodes to forget, by their code.
     */
    data class Applied(val writes: List<Write>, val forgotten: List<String>, val held: Set<String>)

    /** What other devices changed, as rows to write. SyncStore.apply says what each part is. */
    fun apply(here: Tables, incoming: SyncRecords, sent: SyncRecords, known: SyncRecords, now: String): Applied {
        val writes = ArrayList<Write>()
        val forgotten = ArrayList<String>()
        val held = incoming.keys.filterTo(HashSet()) { record -> tables.none { it.name == split(record).first } }
        val all = tables.associate { table -> table.name to here[table.name].orEmpty().associateByTo(HashMap()) { key(table.name, it) } }
        fun rows(table: String) = all.getValue(table)
        fun write(table: String, row: Row) {
            rows(table)[key(table, row)] = row
            writes += Write(table, row)
        }

        for (table in tables) for (record in incoming.keys.filter { split(it).first == table.name }.sorted()) {
            val key = split(record).second
            val whole = known[record].orEmpty()
            val fields = incoming.getValue(record)
            val mine = rows(table.name)[key]
            if (isGone(whole)) {
                when {
                    mine == null -> Unit
                    table.name == "barcode" -> {
                        rows("barcode") -= key
                        forgotten += key
                    }
                    isLive(mine) -> write(table.name, mine + ("deletedAt" to now))
                }
                continue
            }
            var row: Row
            if (mine == null) row = row(table, key, whole) ?: run { held += record; null } ?: continue
            else {
                val isBack = fields[SyncEngine.DELETED] == false
                val from = if (isBack) whole else fields
                val before = sent[record]
                val changed = HashMap(if (isBack) mine - "deletedAt" else mine)
                for (column in table.columns) {
                    // Edited here while the sync ran: the next one sends it.
                    if (column !in from || (before != null && before[column] != mine[column])) continue
                    val cell = cell(from[column])
                    if (cell != null) changed[column] = cell else if (column !in table.needed) changed -= column
                }
                row = changed
                if (row == mine) continue
            }
            val item = row["itemId"]
            if (item != null && item !in rows("item")) {
                held += record
                continue
            }
            // The same row of an export, imported on two devices: one stays, the same one everywhere.
            val line = row["importKey"].takeIf { table.name == "copy" && isLive(row) }
            val other = line?.let { rows("copy").values.firstOrNull { isLive(it) && it["importKey"] == line && it["id"] != key } }
            if (other != null) if (key("copy", other) < key) row = row + ("deletedAt" to now) else write("copy", other + ("deletedAt" to now))
            write(table.name, row)
        }
        return Applied(writes, forgotten, held)
    }
}
