package io.github.matguitarist.collecium.scanning

import io.github.matguitarist.collecium.catalog.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductTitleTest {
    private fun reads(name: String, title: String, platform: Platform) =
        assertTrue("$name: ${ProductTitle.guesses(name)}", ProductGuess(title, platform) in ProductTitle.guesses(name))

    @Test
    fun aShopNameIsATitleAndAPlatform() {
        reads("Bayonetta 3 - Nintendo Switch", "Bayonetta 3", Platform.Switch)
        reads("Metroid Dread (Nintendo Switch, 2021)", "Metroid Dread", Platform.Switch)
        reads("Nintendo Switch Super Mario Odyssey Video Game", "Super Mario Odyssey", Platform.Switch)
        reads("Halo Infinite Standard Edition - Xbox Series X, Xbox One", "Halo Infinite", Platform.XboxOne)
        reads("Halo Infinite Standard Edition - Xbox Series X, Xbox One", "Halo Infinite", Platform.XboxSeries)
        reads("Sony The Last of Us Part II PS4", "The Last of Us Part II", Platform.PlayStation4)
        reads("Mario Kart World (Nintendo Switch 2) - US Version", "Mario Kart World", Platform.Switch2)
        reads("FINAL FANTASY RESONANCE - Nintendo Switch 2", "FINAL FANTASY RESONANCE", Platform.Switch2)
        reads("Metroid Fusion [Game Boy Advance]", "Metroid Fusion", Platform.GameBoyAdvance)
        reads("Super Mario Galaxy Wii", "Super Mario Galaxy", Platform.Wii)
        reads("Pikmin 3 Wii U", "Pikmin 3", Platform.WiiU)
    }

    @Test
    fun aTitleMayHoldAPlatformsName() {
        val first = ProductTitle.guesses("Nintendo Switch Sports - Nintendo Switch").first()
        assertEquals(ProductGuess("Nintendo Switch Sports", Platform.Switch), first)
        assertEquals(ProductGuess("1-2 Switch", Platform.Switch), ProductTitle.guesses("1-2 Switch - Nintendo Switch").first())
    }

    @Test
    fun withoutAPlatformThereIsOnlyASearch() {
        assertEquals(emptyList<ProductGuess>(), ProductTitle.guesses("Paper Harbor (Blu-ray)"))
        assertEquals("Paper Harbor", ProductTitle.searchText("Paper Harbor (Blu-ray)"))
        assertEquals("Bayonetta 3", ProductTitle.searchText("Bayonetta 3 Standard Edition - Nintendo Switch"))
        // A word inside another isn't a platform.
        assertEquals(emptyList<ProductGuess>(), ProductTitle.guesses("Business Lunches"))
    }
}
