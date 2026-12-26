package io.github.matguitarist.collecium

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
