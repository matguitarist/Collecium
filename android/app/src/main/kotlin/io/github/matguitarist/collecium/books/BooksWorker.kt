package io.github.matguitarist.collecium.books

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.matguitarist.collecium.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Fills in the books that lack a description, their pages, genres or a cover, one by one, when there's a network. */
class BooksWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val library = Library.open(applicationContext, inputData.getString(STORE) ?: "library.db")
        val language = applicationContext.resources.configuration.locales[0].language
        // One that can't be read doesn't hold up the others. Several in a row, and it's the network.
        val failed = mutableSetOf<String>()
        var inARow = 0
        while (inARow < 3) {
            // Read again each time: books are added meanwhile.
            val book = waiting(library).firstOrNull { it.id !in failed } ?: break
            try {
                library.complete(book, BookFactsService.find(book.isbn, book.title, book.author, language))
                inARow = 0
            } catch (error: IOException) {
                Log.w("Books", error)
                failed += book.id
                inARow++
            }
        }
        if (failed.isEmpty()) Result.success() else Result.retry()
    }

    companion object {
        private const val STORE = "store"

        /** What nobody knew is asked again a month later. */
        private val AGAIN = Duration.ofDays(30)

        private fun waiting(library: Library) = library.booksToComplete(Instant.now().minus(AGAIN))

        /** Does nothing when no book needs it, or when it's already running. */
        fun startIfNeeded(context: Context, library: Library, store: String) {
            if (waiting(library).isEmpty()) return
            val request = OneTimeWorkRequestBuilder<BooksWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                .setInputData(workDataOf(STORE to store))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("books-$store", ExistingWorkPolicy.KEEP, request)
        }
    }
}
