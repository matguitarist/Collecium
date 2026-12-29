package io.github.matguitarist.collecium.books

import android.content.Context
import android.util.Log
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.BookDetails
import io.github.matguitarist.collecium.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.IOException

/** Books looked up because the person asked: one, or all of them. */
class BookLookups(private val context: Context, private val library: Library, private val store: String) {
    enum class Answer(val text: Int) {
        Updated(R.string.lookup_updated), Same(R.string.lookup_same), Nothing(R.string.lookup_nothing), NoAuthor(R.string.lookup_no_author), Offline(R.string.lookup_offline)
    }

    /** All the books: [isAsked] until each was asked about, [isRunning] while there's a connection. */
    data class All(val details: BookDetails, val isAsked: Boolean, val isRunning: Boolean)

    // The work says when it starts, waits and ends; the library, each book.
    val all: Flow<All> = combine(library.changes, library.lookups, WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(BooksWorker.name(store))) { _, _, work ->
        val since = BooksWorker.askedAt(context, store)
        All(library.bookDetails(since), since != null, work.any { it.state == WorkInfo.State.RUNNING })
    }.conflate().flowOn(Dispatchers.IO)

    suspend fun startAll() = withContext(Dispatchers.IO) { BooksWorker.startAll(context, store) }
    suspend fun stopAll() = withContext(Dispatchers.IO) { BooksWorker.stopAll(context, library, store) }
    suspend fun googleBooksKey(): String = withContext(Dispatchers.IO) { BookKeys.googleBooksKey(context).orEmpty() }
    suspend fun saveGoogleBooksKey(value: String) = withContext(Dispatchers.IO) { BookKeys.setGoogleBooksKey(context, value) }

    private val runningNow = MutableStateFlow<Set<String>>(emptySet())

    /** The items being looked up one by one. */
    val running: StateFlow<Set<String>> = runningNow.asStateFlow()

    /** What came of it, and what to put back when it's undone. */
    suspend fun lookUp(item: String, language: String): Pair<Answer, Library.Before?> = withContext(Dispatchers.IO) {
        val book = library.book(item)
        if (book == null || !book.canBeFound) return@withContext Answer.NoAuthor to null
        runningNow.update { it + item }
        try {
            val facts = BookFactsService.find(book.isbn, book.title, book.author, language, BookKeys.googleBooksKey(context))
            val before = library.refresh(book, facts)
            when {
                before != null -> Answer.Updated
                facts == BookFacts() -> Answer.Nothing
                else -> Answer.Same
            } to before
        } catch (error: IOException) {
            Log.w("Books", error)
            Answer.Offline to null
        } finally {
            runningNow.update { it - item }
        }
    }

    /** Matching editions and covers across Google Books, Apple Books and Open Library. */
    suspend fun candidates(item: String, language: String): List<BookCandidate> = withContext(Dispatchers.IO) {
        val book = library.book(item) ?: return@withContext emptyList()
        BookFactsService.candidates(book.isbn, book.title, book.author, language, BookKeys.googleBooksKey(context))
    }

    /** Applies a chosen edition's details and/or cover. */
    suspend fun apply(item: String, candidate: BookCandidate, coverOnly: Boolean) = withContext(Dispatchers.IO) {
        if (coverOnly) {
            candidate.cover?.let { library.setCovers(mapOf(item to it)) }
            return@withContext
        }
        val book = library.book(item) ?: return@withContext
        library.refresh(book, candidate.facts)
        candidate.cover?.let { library.setCovers(mapOf(item to it)) }
    }
}
