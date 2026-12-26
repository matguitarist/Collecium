package io.github.matguitarist.collecium.catalog

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformTest {
    @Test
    fun everyTileReads() {
        for (platform in Platform.entries) {
            val fill = Platform.luminance(platform.color)
            val contrast = if (platform.inkIsWhite) 1.05 / (fill + 0.05) else (fill + 0.05) / 0.05
            assertTrue("${platform.name} is $contrast", contrast >= 4.5)
        }
    }

    @Test
    fun noTwoAreTakenForEachOther() {
        assertEquals(Platform.entries.size, Platform.entries.map { it.symbol }.toSet().size)
        assertEquals(Platform.entries.size, Platform.entries.map { it.catalogName }.toSet().size)
    }

    /** The Mac's list is held to the same file. */
    @Test
    fun theyAreTheSharedPlatforms() {
        val shared = Json.parseToJsonElement(File(System.getProperty("shared")!!, "platforms.json").readText()).jsonArray.map { it.jsonObject }
        val expected = shared.map { platform -> listOf("catalogName", "label", "symbol", "color").map { platform.getValue(it).jsonPrimitive.content } }
        val actual = Platform.entries.map { listOf(it.catalogName, it.label, it.symbol, "%06X".format(it.color and 0xFFFFFF)) }
        assertEquals(expected, actual)
    }
}
