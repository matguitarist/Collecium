package io.github.matguitarist.collecium.movies

import io.github.matguitarist.collecium.data.Covers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class MovieServiceTest {
    private fun page(index: Int, title: String, about: String, more: String = "") = """{"pageid":${index * 10},"index":$index,"title":"$title","description":"$about"$more}"""
    private fun answer(vararg pages: String) = """{"query":{"pages":[${pages.joinToString(",")}]}}"""
    private val poster = ""","thumbnail":{"width":259,"height":384}"""

    @Test
    fun keepsOnlyFilmsAndSeries() {
        val films = MovieService.read(answer(
            page(3, "Paper Harbor (TV series)", "American crime drama TV series (2008–2013)"), page(1, "Paper Harbor (2007 film)", "2007 film directed by Ana Blé", poster),
            page(2, "Paper Harbor", "1990 novel by Tom Quai"), page(4, "Ana Blé", "American film director (born 1970)"), page(5, "Paper Harbor (franchise)", "American media franchise"),
            page(6, "Paper Harbor (soundtrack)", "2007 film soundtrack album"), page(7, "Paper Harbor (1950 film)", "American drama by Tom Quai"),
        ), "en")
        assertEquals(
            listOf(
                MovieService.Film("Paper Harbor", "Ana Blé", 2007, "wikipedia-10.jpg", null), MovieService.Film("Paper Harbor", null, 2008, null, null, isSeries = true),
                MovieService.Film("Paper Harbor", null, 1950, null, null),
            ), films,
        )
        assertEquals(1950, MovieService.best(films, "The Paper Harbor", 1950)?.year)
        assertEquals("the first when no year is right", 2007, MovieService.best(films, "PAPER HARBOR", 2011)?.year)
        assertEquals("the box says it's a series", 2008, MovieService.best(films, "Paper Harbor", null, isSeries = true)?.year)
        assertNull(MovieService.best(films, "Paper Harbor 2", null))
    }

    @Test
    fun readsFrenchPages() {
        val films = MovieService.read(answer(
            page(1, "Le Port de papier (film, 2005)", "film québécois réalisé par Ana Blé et sorti en 2005", ""","langlinks":[{"lang":"en","title":"Paper Harbor (film)"}],"thumbnail":{"width":600,"height":205}"""),
            page(2, "Ana Blé", "actrice et réalisatrice de films"), page(3, "Port", "page d'homonymie de Wikimédia"),
        ), "fr")
        // The picture of a French page isn't the poster.
        assertEquals(listOf(MovieService.Film("Le Port de papier", "Ana Blé", 2005, null, "Paper Harbor (film)")), films)
        assertEquals("wikipedia-10.jpg", MovieService.readEnglish(answer(page(1, "Paper Harbor (film)", "2005 film", poster)))["Paper Harbor (film)"]?.cover)
    }

    @Test
    fun readsWhoDirectedIt() {
        assertEquals("Ana Blé", MovieService.directorIn("2010 superhero film by Ana Blé", "en"))
        assertEquals("Ana Blé, Tom Quai", MovieService.directorIn("2010 film by Ana Blé and Tom Quai", "en"))
        assertNull(MovieService.directorIn("2010 film based on the novel by Tom Quai", "en"))
        assertNull(MovieService.directorIn("film français de 2001", "fr"))
        assertEquals("Ana Blé", MovieService.directorIn("film d'Ana Blé, sorti en 2006", "fr"))
        assertEquals("Jean-Tom Quai", MovieService.directorIn("film de Jean-Tom Quai sorti en 2014", "fr"))
    }

    @Test
    fun aFilmFromANovelIsAFilm() {
        assertEquals(true, MovieService.isFilm("Paper Harbor", "2005 film based on the novel", "en"))
        assertEquals("The Office season 3", MovieService.titleIn("The Office (American TV series) season 3"))
        assertEquals("(500) Days of Paper", MovieService.titleIn("(500) Days of Paper"))
    }

    @Test
    fun anAnswerThatCantBeReadIsAskedAgain() {
        assertThrows(IOException::class.java) { MovieService.read("<html>", "en") }
        assertThrows(IOException::class.java) { MovieService.read("""{"error":{"code":"search-backend-error"}}""", "en") }
        assertEquals(emptyList<MovieService.Film>(), MovieService.read("""{"batchcomplete":true}""", "en"))
    }

    @Test
    fun aPosterIsFoundByItsPage() {
        assertEquals("1234", Covers.moviePage("wikipedia-1234.jpg"))
        assertNull(Covers.moviePage("openlibrary-1234.jpg"))
    }
}
