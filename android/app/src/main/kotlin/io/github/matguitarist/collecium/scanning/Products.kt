package io.github.matguitarist.collecium.scanning

import android.content.Context
import android.util.Log
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.data.FoundMovie
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Region
import io.github.matguitarist.collecium.movies.MovieService
import io.github.matguitarist.collecium.movies.MovieTitle
import java.io.IOException

/** What a shop's name is for: a game of the catalog, else a movie. */
object Products {
    /** Keeps [name] for [code], and what it is when that's found: the day's lookups are few, so the name is never lost. */
    fun answer(context: Context, library: Library, code: String, name: String) {
        val game = CatalogLookup.open(CatalogWorker.file(context))?.use { it.product(name, Region.country) }
        if (game != null) library.answer(code, name, game) else library.answer(code, name, movie(code, name))
    }

    private fun movie(code: String, name: String): FoundMovie? {
        if (ItemKind.of(code, name) != ItemKind.Movie) return null
        return try {
            MovieTitle.read(name)?.let(MovieService::find)
        } catch (error: IOException) {
            // The person can still pick it.
            Log.w("Movies", error)
            null
        }
    }
}
