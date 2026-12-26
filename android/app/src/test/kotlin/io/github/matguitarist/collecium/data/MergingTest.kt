package io.github.matguitarist.collecium.data

import io.github.matguitarist.androidlib.sync.SyncEngine
import io.github.matguitarist.androidlib.sync.SyncRecords
import io.github.matguitarist.collecium.backup.Backup
import io.github.matguitarist.collecium.backup.Row
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * shared/sync.json, as the Mac's MergingTests. A row or a record that doesn't say when it was made was made, and last
 * changed, on the first of January; an item that doesn't say isLeft says 0. "NOW" is when the sync runs.
 */
class MergingTest {
    private val shared = File(System.getProperty("shared")!!)
    private val cases = Json.parseToJsonElement(File(shared, "sync.json").readText()).jsonObject

    private fun value(json: JsonElement): Any? = when {
        json is JsonNull -> null
        json !is JsonPrimitive -> error("Not a cell")
        json.isString -> json.contentOrNull
        else -> json.booleanOrNull ?: json.longOrNull
    }

    private fun rows(json: JsonElement?): Tables = whole((json as JsonObject?).orEmpty().mapValues { (_, rows) ->
        rows.jsonArray.map { row -> row.jsonObject.mapValues { value(it.value)!! } }
    })

    private fun whole(tables: Tables): Tables = listOf("item", "copy", "value", "barcode").associateWith { table ->
        tables[table].orEmpty().map { row: Row ->
            val dates = mapOf("createdAt" to FIRST, "updatedAt" to FIRST) + if (table == "item") mapOf("isLeft" to 0L) else emptyMap()
            (dates + row).mapValues { (column, value) -> if (column == "deletedAt" && value == "NOW") NOW else value }
        }.sortedBy { it["id"] as String }
    }

    private fun fields(json: JsonElement?): SyncRecords? = (json as JsonObject?)?.mapValues { (_, fields) -> fields.jsonObject.mapValues { value(it.value) } }

    private fun dated(records: SyncRecords): SyncRecords =
        records.mapValues { (_, fields) -> if (fields[SyncEngine.DELETED] == true) fields else mapOf("createdAt" to FIRST, "updatedAt" to FIRST) + fields }

    private fun names(json: JsonElement?) = (json as JsonObject?).orEmpty().mapValues { it.value.jsonPrimitive.content }
    private fun held(case: JsonObject) = (case["held"] as JsonArray?).orEmpty().map { it.jsonPrimitive.content }.toSet()

    @Test fun joins() {
        for (case in cases.getValue("join").jsonArray.map { it.jsonObject }) {
            val name = case.getValue("name").jsonPrimitive.content
            val joined = Merging.join(rows(case["here"]), dated(fields(case["remote"]).orEmpty()))
            assertEquals(name, rows(case["after"]), whole(joined.tables))
            assertEquals(name, Triple(names(case["items"]), names(case["copies"]), held(case)), Triple(joined.items, joined.copies, joined.held))
        }
    }

    @Test fun applies() {
        for (case in cases.getValue("apply").jsonArray.map { it.jsonObject }) {
            val name = case.getValue("name").jsonPrimitive.content
            val here = rows(case["here"])
            val incoming = fields(case["incoming"]).orEmpty()
            val known = fields(case["known"])
            val applied = Merging.apply(here, if (known == null) dated(incoming) else incoming, fields(case["sent"]) ?: Merging.records(here), dated(known ?: incoming), NOW)
            val after = here.mapValues { it.value.toMutableList() }
            after.getValue("barcode").removeAll { it["code"] in applied.forgotten }
            for ((table, row) in applied.writes) {
                after.getValue(table).removeAll { it["id"] == row["id"] }
                after.getValue(table) += row
            }
            assertEquals(name, rows(case["after"]), whole(after))
            assertEquals(name, held(case), applied.held)
        }
    }

    @Test fun aWholeCollectionReachesAnEmptyPhone() {
        val backup = (Backup.read(File(shared, "library/backup.json").readText(), 4) as Backup.Reading.Read).backup
        val sent = Merging.records(backup.tables)
        val joined = Merging.join(emptyMap(), sent)
        assertEquals(emptySet<String>(), joined.held)
        assertEquals(sent, Merging.records(joined.tables))
        // The same one on both sides, as after a backup: nothing to add.
        assertEquals(sent, Merging.records(Merging.join(backup.tables, sent).tables))
    }

    private companion object {
        const val FIRST = "2026-01-01T00:00:00Z"
        const val NOW = "2026-06-01T00:00:00Z"
    }
}
