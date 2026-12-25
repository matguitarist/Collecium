package io.github.matguitarist.collecium.catalog

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class TitleKeyTest {
    @Test
    fun followsTheSharedCases() {
        val cases = Json.parseToJsonElement(File(System.getProperty("shared")!!, "title-keys.json").readText()).jsonArray
        assertEquals(true, cases.size >= 10)
        for (case in cases.map { it.jsonObject }) {
            val title = case.getValue("title").jsonPrimitive.content
            assertEquals(title, case.getValue("key").jsonPrimitive.content, TitleKey.of(title))
            assertEquals(title, case.getValue("bare").jsonPrimitive.content, TitleKey.bare(title))
        }
    }
}
