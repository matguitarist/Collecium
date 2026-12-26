package io.github.matguitarist.collecium.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Search and sorting, on the cases the Swift side passes too. */
class ShelfViewTest {
    private val cases = Json.parseToJsonElement(File(System.getProperty("shared")!!, "shelf.json").readText()).jsonObject

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.content
    private fun JsonObject.money(name: String) = get(name)?.jsonArray?.let { (cents, currency) -> Money(cents.jsonPrimitive.long, currency.jsonPrimitive.content) }
    private fun JsonArray.numbers() = map { it.jsonPrimitive.int }

    private val shelf = cases.getValue("copies").jsonArray.map { it.jsonObject }.mapIndexed { index, copy ->
        ShelfCopy(
            id = "$index", itemId = "$index", kind = if ("author" in copy) ItemKind.Book else ItemKind.Game, title = copy.text("title")!!, platform = copy.text("platform"), status = CopyStatus.Owned,
            cover = null, isMatched = true, addedOn = copy.text("addedOn")?.let(LocalDate::parse), paid = copy.money("paid"), value = copy.money("value"),
            author = copy.text("author"), tags = copy.text("tags"), codes = copy["codes"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
        )
    }

    @Test
    fun searchFollowsTheSharedCases() {
        for (case in cases.getValue("searches").jsonArray.map { it.jsonObject }) {
            val text = case.text("text")!!
            assertEquals(text, case.getValue("finds").jsonArray.numbers(), ShelfSearch(shelf).find(text).map { it.id.toInt() })
        }
    }

    @Test
    fun sortingFollowsTheSharedCases() {
        val sorts = cases.getValue("sorts").jsonArray.map { it.jsonObject }
        assertEquals(ShelfSort.entries.map { it.id }, sorts.map { it.text("by") })
        for (case in sorts) {
            val sort = ShelfSort.entries.first { it.id == case.text("by") }
            assertEquals(sort.id, case.getValue("order").jsonArray.numbers(), sort.of(shelf).map { it.id.toInt() })
        }
    }
}
