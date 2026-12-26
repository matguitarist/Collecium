package io.github.matguitarist.collecium.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Instant

/** A row as the database keeps it: column to text or whole number. A column that isn't there is empty. */
typealias Row = Map<String, Any>

/**
 * The whole collection at one moment, deleted rows too. The catalog's covers aren't in it: they are fetched again.
 * [photos] are the person's own, in Base64 by their name.
 */
data class Backup(val createdAt: Instant, val version: Int, val tables: Map<String, List<Row>>, val photos: Map<String, String> = emptyMap()) {
    fun rows(table: String): List<Row> = tables[table].orEmpty()

    val copies: Int get() = rows("copy").count { "deletedAt" !in it }

    fun text(): String = JsonObject(
        mapOf(
            "app" to JsonPrimitive(APP), "version" to JsonPrimitive(version), "createdAt" to JsonPrimitive(createdAt.toString()),
            "tables" to JsonObject(tables.mapValues { (_, rows) -> JsonArray(rows.map(::row)) }),
            "photos" to JsonObject(photos.mapValues { JsonPrimitive(it.value) }),
        )
    ).toString()

    private fun row(row: Row) = JsonObject(row.mapValues { (_, value) -> if (value is Number) JsonPrimitive(value.toLong()) else JsonPrimitive(value.toString()) })

    sealed interface Reading {
        data class Read(val backup: Backup) : Reading
        data object NotABackup : Reading

        /** From a later Collecium, which may keep things this one would lose. */
        data object TooNew : Reading
    }

    companion object {
        private const val APP = "collecium"

        /** [version] is the newest this app can read. A damaged file is not a backup: half of one is never restored. */
        fun read(text: String, version: Int): Reading {
            val all = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            } ?: return Reading.NotABackup
            val made = (all["version"] as? JsonPrimitive)?.longOrNull?.toInt()
            val createdAt = (all["createdAt"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Instant.parse(it) }.getOrNull() }
            val tables = all["tables"] as? JsonObject
            if ((all["app"] as? JsonPrimitive)?.contentOrNull != APP || made == null || createdAt == null || tables == null) return Reading.NotABackup
            if (made > version) return Reading.TooNew
            val rows = tables.mapValues { (_, list) ->
                (list as? JsonArray ?: return Reading.NotABackup).map { row -> read(row as? JsonObject ?: return Reading.NotABackup) ?: return Reading.NotABackup }
            }
            // Backups made before photos have none.
            val photos = when (val all = all["photos"]) {
                null -> emptyMap()
                is JsonObject -> all.mapValues { (_, data) -> (data as? JsonPrimitive)?.contentOrNull ?: return Reading.NotABackup }
                else -> return Reading.NotABackup
            }
            return Reading.Read(Backup(createdAt, made, rows, photos))
        }

        private fun read(row: JsonObject): Row? = buildMap {
            for ((column, value) in row) when {
                value is JsonNull -> Unit
                value !is JsonPrimitive -> return null
                value.isString -> put(column, value.content)
                else -> put(column, value.longOrNull ?: return null)
            }
        }.takeIf { "id" in it }
    }
}
