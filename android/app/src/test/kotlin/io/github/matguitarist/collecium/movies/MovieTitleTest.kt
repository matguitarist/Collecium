package io.github.matguitarist.collecium.movies

import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.data.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovieTitleTest {
    /** Names as UPCitemdb gives them. */
    @Test
    fun readsShopNames() {
        for ((name, title, format) in listOf(
            Triple("Bratz (DVD)", "Bratz", Platform.Dvd),
            Triple("Ali G Indahouse: The Movie [WS] [DVD] [2002]", "Ali G Indahouse: The Movie", Platform.Dvd),
            Triple("New The Wackness (Blu-ray)", "The Wackness", Platform.BluRay),
            Triple("Awake (Blu-ray)(2007)", "Awake", Platform.BluRay),
            Triple("KICK-ASS [DVD] [CANADIAN]", "KICK-ASS", Platform.Dvd),
            Triple("Heidi (Version Francaise) (DVD)", "Heidi", Platform.Dvd),
            Triple("Paper Harbor 4K Ultra HD + Blu-ray + Digital Copy", "Paper Harbor", Platform.UltraHd),
            Triple("Paper Harbor: 25th Anniversary Edition Blu-ray Widescreen", "Paper Harbor", Platform.BluRay),
            Triple("Paper Harbor 2 - Special Edition - 2-Disc DVD", "Paper Harbor 2", Platform.Dvd),
            Triple("Paper Harbor VHS", "Paper Harbor", Platform.Vhs),
        )) {
            val read = MovieTitle.read(name)!!
            assertEquals(name, title, read.titles.first())
            assertEquals(name, format, read.format)
        }
        assertEquals(2007, MovieTitle.read("Awake (Blu-ray)(2007)")?.year)
        assertEquals(listOf("Ali G Indahouse: The Movie", "Ali G Indahouse"), MovieTitle.read("Ali G Indahouse: The Movie [WS] [DVD] [2002]")?.titles)
        for ((name, title) in listOf(
            "Tin Tides: Season Three [DVD]" to "Tin Tides season 3", "Tin Tides - The Complete Third Season (DVD)" to "Tin Tides season 3",
            "Tin Tides Season 12 DVD" to "Tin Tides season 12", "Tin Tides: The Complete Series Blu-ray" to "Tin Tides", "Open Season DVD" to "Open Season",
        )) assertEquals(name, true, title in MovieTitle.read(name)!!.titles)
        // Nothing but the format: there's no film to look for by another name.
        assertEquals(Platform.Dvd, MovieTitle.read("DVD")?.format)
    }

    @Test
    fun aSeasonKeepsItsNumber() {
        assertEquals("La Petite Baie saison 1", MovieTitle.read("La Petite Baie - Saison 1 (DVD)")?.withSeason("La Petite Baie"))
        assertEquals("Tin Tides season 3", MovieTitle.read("Tin Tides: The Complete Third Season DVD")?.withSeason("Tin Tides season 3"))
        assertEquals("Open Season", MovieTitle.read("Open Season DVD")?.withSeason("Open Season"))
    }

    @Test
    fun aPlayerOrAGameIsNotAMovie() {
        for (name in listOf("Sony Blu-ray Player BDP-S1700", "Verbatim DVD-R 50 Pack", "LG DVD Writer", "Tin Tides PC DVD-ROM", "Paper Harbor - Nintendo Switch", "Samsung 55 4K UHD TV")) {
            assertNull(name, MovieTitle.read(name))
        }
        assertEquals(ItemKind.Movie, ItemKind.of("796019816403", "Awake (Blu-ray)(2007)"))
        assertEquals(ItemKind.Game, ItemKind.of("045496592172", "Bayonetta 3 - Nintendo Switch"))
        assertEquals(ItemKind.Game, ItemKind.of("045496592172", null))
        assertEquals(ItemKind.Book, ItemKind.of("9780306406157", null))
    }
}
