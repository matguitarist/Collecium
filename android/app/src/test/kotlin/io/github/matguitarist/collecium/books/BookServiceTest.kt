package io.github.matguitarist.collecium.books

import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.FoundBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.text.Normalizer

class BookServiceTest {
    private val isbn = "9782000000006"

    @Test
    fun aBooksBarcodeIsItsNumber() {
        for (book in listOf("9780306406157", "9791090636071")) assertEquals(book, true, Isbn.isBook(book))
        // Sheet music, a game, two short codes.
        for (other in listOf("9790060115615", "045496592172", "4902370548501", "96385074")) assertEquals(other, false, Isbn.isBook(other))
    }

    @Test
    fun anOldNumberBecomesTodays() {
        assertEquals("9780306406157", Isbn.codeIn("0-306-40615-2"))
        assertEquals("9780306406157", Isbn.codeIn("978-0-306-40615-7"))
        assertEquals("9780804429573", Isbn.codeIn("080442957X"))
        // A number keyboard has no X.
        assertEquals("9780804429573", Isbn.codeIn("080442957"))
        assertEquals("045496592172", Isbn.codeIn("045496592172"))
        for (bad in listOf("0306406153", "030640615", "12345", "")) assertNull(bad, Isbn.codeIn(bad))
    }

    @Test
    fun readsOpenLibrary() {
        // Its accents are sometimes apart from their letters.
        val title = Normalizer.normalize("Été  de papier", Normalizer.Form.NFD)
        val data = """{"ISBN:$isbn":{"title":"$title","authors":[{"name":"Blé,Ana"},{"name":"Tom Quai"}],"publishers":[{"name":"Tin Press"}],"publish_date":"March 2007"}}"""
        val details = """{"ISBN:$isbn":{"details":{"series":["Marées -- 2."],"covers":[-1,1234]}}}"""
        assertEquals(FoundBook("Été de papier", "Ana Blé, Tom Quai", "Marées 2", "Tin Press", 2007, "openlibrary-1234.jpg"), BookService.readOpenLibrary(isbn, data, details))
        assertEquals(FoundBook("Seul"), BookService.readOpenLibrary(isbn, """{"ISBN:$isbn":{"title":"Seul"}}""", "{}"))
        val noSeries = """{"ISBN:$isbn":{"details":{"series":["0"]}}}"""
        assertNull(BookService.readOpenLibrary(isbn, data, noSeries)?.series)
        assertNull(BookService.readOpenLibrary(isbn, "{}", "{}"))
        assertThrows(IOException::class.java) { BookService.readOpenLibrary(isbn, "<html>", "{}") }
    }

    @Test
    fun readsTheNationalLibrary() {
        val record = """<dc:title>L'été &amp; la mer / Ana Blé ; dessins de Tom Quai</dc:title> <dc:creator>Blé, Ana (1965-....). Auteur du texte</dc:creator>
            <dc:publisher>Tin Press (Paris)</dc:publisher> <dc:date>2018</dc:date> <dc:type xml:lang="fre">texte imprimé</dc:type>"""
        assertEquals(FoundBook("L'été & la mer", "Ana Blé", null, "Tin Press", 2018), BookService.readNational(record))
        assertNull(BookService.readNational("<srw:numberOfRecords>0</srw:numberOfRecords>"))
    }

    @Test
    fun aSearchShowsTheEditionNearestToWhatWasTyped() {
        val answer = """{"docs":[{"title":"Paper Summer","author_name":["Ana Blé"],"first_publish_year":1990,"cover_i":1,"editions":{"docs":[
            {"title":"Été de papier","cover_i":2,"publish_date":["2013-07"],"publisher":["Tin Press"]}]}},{"title":"Alone"}]}"""
        assertEquals(
            listOf(FoundBook("Été de papier", "Ana Blé", null, "Tin Press", 2013, "openlibrary-2.jpg"), FoundBook("Alone")), BookService.readSearch(answer, "ete papier"),
        )
        assertEquals(FoundBook("Paper Summer", "Ana Blé", null, null, 1990, "openlibrary-1.jpg"), BookService.readSearch(answer, "paper summer").first())
    }

    @Test
    fun aSeriesKeepsItsNumber() {
        for ((text, series) in mapOf("Tintin (2)" to "Tintin 2", "Marées -- 1." to "Marées 1", "Marées ; 899" to "Marées 899", "Collection Sport" to "Collection Sport")) {
            assertEquals(series, BookService.seriesIn(text))
        }
    }

    @Test
    fun onlyTheNumberIsSent() {
        assertEquals("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data", BookService.address(isbn, "data"))
        assertEquals(true, BookService.nationalAddress(isbn).endsWith("&query=bib.isbn+adj+%22$isbn%22"))
    }

    @Test
    fun aBooksCoverIsOpenLibrarys() {
        assertEquals("https://covers.openlibrary.org/b/id/1234-L.jpg", Covers.address("openlibrary-1234.jpg"))
        assertEquals("https://books.google.com/books/content?id=Ab_12-c&printsec=frontcover&img=1&zoom=1", Covers.address("googlebooks-Ab_12-c.jpg"))
        assertEquals("987654", Covers.appleBook("applebooks-987654.jpg"))
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg", BookService.parseAppleArtwork("""{"results":[{"artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg"}]}"""))
        assertEquals(listOf(FoundBook("Été de papier", "Ana Blé", null, null, 2020, "applebooks-42.jpg")), BookService.readApple("""{"results":[{"trackId":42,"trackName":"Été de papier","artistName":"Ana Blé","releaseDate":"2020-01-30T08:00:00Z","artworkUrl100":"https://example.com/100x100bb.jpg"}]}"""))
        for (other in listOf("0a1b-2c.png", "openlibrary-../1.jpg", "googlebooks-../1.jpg")) assertEquals("https://images.launchbox-app.com/$other", Covers.address(other))
    }
}
