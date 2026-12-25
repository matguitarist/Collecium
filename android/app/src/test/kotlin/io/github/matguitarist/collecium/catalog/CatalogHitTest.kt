package io.github.matguitarist.collecium.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogHitTest {
    private val switch = CatalogHit(1, "Tin Lantern", "Nintendo Switch", 2026)
    private val windows = CatalogHit(2, "Tin Lantern", "Windows", 2026)
    private val sequel = CatalogHit(3, "Tin Lantern II", "Nintendo Switch", 2026)

    @Test
    fun aGameTheCatalogHasOnOtherPlatformsIsOfferedForThisOne() {
        assertEquals(switch, CatalogHit.toOffer(listOf(switch, windows), "tin lan", "Nintendo Switch 2"))
        assertEquals(sequel, CatalogHit.toOffer(listOf(switch, windows, sequel), "Tin Lantern II", "Nintendo Switch 2"))
    }

    @Test
    fun notWhenThereIsOneOrWhenItIsUnclear() {
        assertNull(CatalogHit.toOffer(listOf(switch, windows), "tin lantern", "Windows"))
        assertNull(CatalogHit.toOffer(listOf(switch, sequel), "tin", "Nintendo Switch 2"))
        assertNull(CatalogHit.toOffer(emptyList(), "tin", "Nintendo Switch 2"))
    }
}
