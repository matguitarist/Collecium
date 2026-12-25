package io.github.matguitarist.collecium.catalog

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
}
