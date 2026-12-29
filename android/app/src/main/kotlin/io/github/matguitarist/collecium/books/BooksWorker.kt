package io.github.matguitarist.collecium.books

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.matguitarist.collecium.backup.Backups
import io.github.matguitarist.collecium.data.IncompleteBook
import io.github.matguitarist.collecium.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Fills in the books that lack a description, their pages, genres or a cover, one by one, when there's a network. When
 * the person asked for all of them, looks every book up again first.
 */
class BooksWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = inputData.getString(STORE) ?: "library.db"
        val language = applicationContext.resources.configuration.locales[0].language
        val googleKey = BookKeys.googleBooksKey(applicationContext)
        val isDone = run(
            Library.open(applicationContext, store), { askedAt(applicationContext, store) }, { forgetAll(applicationContext, store) }, isLastTry = runAttemptCount >= 3,
        ) { BookFactsService.find(it.isbn, it.title, it.author, language, googleKey) }
        if (isDone) Result.success() else Result.retry()
    }

    companion object {
        private const val STORE = "store"
        private const val ASKED = "booksAskedAt"

        /** What nobody knew is asked again a month later. */
        private val AGAIN = Duration.ofDays(30)

        private fun waiting(library: Library) = library.booksToComplete(Instant.now().minus(AGAIN))

        /** False when it's to be tried again. [askedAt] is when the person asked for all the books, [onAll] when that's done. */
        internal suspend fun run(library: Library, askedAt: () -> Instant?, onAll: () -> Unit, isLastTry: Boolean, find: suspend (IncompleteBook) -> BookFacts): Boolean {
            // One that can't be read doesn't hold up the others. Several in a row, and it's the network.
            val failed = mutableSetOf<String>()
            var inARow = 0
            while (inARow < 3) {
                // Read again each time: books are added meanwhile, and the person can stop it.
                val since = askedAt()
                val asked = since?.let(library::booksToRefresh).orEmpty().firstOrNull { it.id !in failed }
                val book = asked ?: waiting(library).firstOrNull { it.id !in failed }
                if (book == null) {
                    // The last ones may only have met a bad connection, but one that never answers isn't waited for forever.
                    if (since != null && (inARow == 0 || isLastTry)) onAll()
                    return failed.isEmpty()
                }
                try {
                    library.complete(book, find(book), replaces = asked != null)
                    inARow = 0
                } catch (error: IOException) {
                    Log.w("Books", error)
                    failed += book.id
                    inARow++
                }
            }
            return false
        }

        private fun settings(context: Context, store: String) = context.getSharedPreferences(Backups.settingsName(store), Context.MODE_PRIVATE)

        /** When the person asked for all the books, until each was asked about. */
        fun askedAt(context: Context, store: String): Instant? = settings(context, store).getString(ASKED, null)?.let(Instant::parse)
        private fun forgetAll(context: Context, store: String) = settings(context, store).edit { remove(ASKED) }

        fun name(store: String) = "books-$store"

        /** Does nothing when no book needs it, or when it's already running. */
        fun startIfNeeded(context: Context, library: Library, store: String) {
            if (askedAt(context, store) != null || waiting(library).isNotEmpty()) start(context, store, ExistingWorkPolicy.KEEP)
        }

        /** Every book, now: one waiting to try again doesn't hold it up. */
        fun startAll(context: Context, store: String) {
            settings(context, store).edit { putString(ASKED, Instant.now().toString()) }
            start(context, store, ExistingWorkPolicy.REPLACE)
        }

        /** What was found stays. */
        fun stopAll(context: Context, library: Library, store: String) {
            forgetAll(context, store)
            WorkManager.getInstance(context).cancelUniqueWork(name(store))
            startIfNeeded(context, library, store)
        }

        private fun start(context: Context, store: String, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<BooksWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                .setInputData(workDataOf(STORE to store))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(name(store), policy, request)
        }
    }
}
