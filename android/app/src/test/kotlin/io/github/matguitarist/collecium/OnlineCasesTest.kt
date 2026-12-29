package io.github.matguitarist.collecium

import io.github.matguitarist.collecium.books.BookFacts
import io.github.matguitarist.collecium.books.BookFactsService
import io.github.matguitarist.collecium.books.BookService
import io.github.matguitarist.collecium.data.FoundBook
import io.github.matguitarist.collecium.movies.MovieService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Reading Open Library's and Wikipedia's answers, on the cases the Swift side passes too. */
class OnlineCasesTest {
    private val cases = Json.parseToJsonElement(File(System.getProperty("shared")!!, "online.json").readText()).jsonObject

    private fun all(name: String) = cases.getValue(name).jsonArray
    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull
    private fun JsonObject.number(name: String) = get(name)?.jsonPrimitive?.int

    @Test
    fun books() {
        for (case in all("books").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonArray.map { it.jsonObject }.map { FoundBook(it.text("title")!!, it.text("author"), null, it.text("publisher"), it.number("year"), it.text("cover")) }
            assertEquals(finds, BookService.readSearch(case.getValue("answer").toString(), case.text("typed")!!))
        }
        for (case in all("googleBooks").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonArray.map { it.jsonObject }.map { FoundBook(it.text("title")!!, it.text("author"), null, it.text("publisher"), it.number("year"), it.text("cover")) }
            assertEquals(finds, BookService.readGoogle(case.getValue("answer").toString()))
        }
    }

    @Test
    fun bookFacts() {
        for ((text, clean) in all("descriptions").map { it.jsonArray.map { cell -> cell.jsonPrimitive.contentOrNull } }) assertEquals(clean, BookFactsService.clean(text!!))
        for ((text, language) in all("languages").map { it.jsonArray.map { cell -> cell.jsonPrimitive.contentOrNull } }) assertEquals(text, language, BookFactsService.languageOf(text!!))
        for (case in all("genres").map { it.jsonArray }) {
            assertEquals(case[1].jsonPrimitive.contentOrNull, BookFactsService.genresIn(case[0].jsonArray.map { it.jsonPrimitive.content }))
        }
        for ((summary, text, page) in all("sources").map { it.jsonArray.map { cell -> cell.jsonPrimitive.contentOrNull } }) assertEquals(BookFacts.Parts(text!!, page), BookFacts.parts(summary!!))
        for (case in all("facts").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonObject
            assertEquals(
                case.text("about"), BookFacts(finds.number("pages"), finds.text("genres"), finds.text("summary"), finds.text("cover")),
                BookFactsService.read(case["edition"]?.jsonObject, case["work"]?.jsonObject, case.text("language")!!),
            )
        }
        for (case in all("works").map { it.jsonObject }) {
            assertEquals(case.text("finds"), BookFactsService.workIn(case.getValue("answer").toString(), case.text("title")!!, case.text("author")!!))
        }
        for (case in all("articles").map { it.jsonObject }) {
            assertEquals(case.text("about"), case.text("finds"), BookFactsService.articleIn(case.getValue("answer").toString(), case.text("title")!!, case.text("author")!!, case.text("language")!!))
        }
        for (case in all("googleFacts").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonObject
            assertEquals(
                case.text("about"), BookFacts(finds.number("pages"), finds.text("genres"), finds.text("summary"), finds.text("cover")),
                BookFactsService.readGoogle(case.getValue("answer").toString(), case.text("title")!!, case.text("author"), case.getValue("byIsbn").jsonPrimitive.content == "true", case.text("language")!!),
            )
        }
        for (case in all("appleBooks").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonObject
            assertEquals(
                case.text("about"), BookFacts(finds.number("pages"), finds.text("genres"), finds.text("summary"), finds.text("cover")),
                BookFactsService.readApple(case.getValue("answer").toString(), case.text("title")!!, case.text("author"), case.getValue("byIsbn").jsonPrimitive.content == "true", case.text("language")!!),
            )
        }
    }

    @Test
    fun movies() {
        for (case in all("movies").map { it.jsonObject }) {
            val finds = case.getValue("finds").jsonArray.map { it.jsonObject }.map {
                MovieService.Film(it.text("title")!!, it.text("director"), it.number("year"), it.text("cover"), it.text("english"), it.text("isSeries") == "true")
            }
            assertEquals(finds, MovieService.read(case.getValue("answer").toString(), case.text("site")!!))
        }
        for (case in all("directors").map { it.jsonArray }) {
            val (about, site, director) = case.map { it.jsonPrimitive.contentOrNull }
            assertEquals(about, director, MovieService.directorIn(about!!, site!!))
        }
        for (case in all("titles").map { it.jsonArray }) assertEquals(case[1].jsonPrimitive.content, MovieService.titleIn(case[0].jsonPrimitive.content))
    }
}
