package io.github.matguitarist.collecium.scanning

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
import io.github.matguitarist.collecium.books.BookService
import io.github.matguitarist.collecium.books.Isbn
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.data.FoundGame
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Region
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Looks up the barcodes waiting, one by one, at the pace the service allows. It goes on when Collecium is closed. */
class ScanWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = inputData.getString(STORE) ?: "library.db"
        val library = Library.open(applicationContext, store)
        // Books first: they don't count in the day's lookups. One that can't be reached doesn't hold up the others.
        val failed = mutableSetOf<String>()
        while (true) {
            val code = library.waitingCodes().filter { it !in failed }.minByOrNull { !Isbn.isBook(it) } ?: break
            if (Isbn.isBook(code)) {
                try {
                    library.answer(code, BookService.find(code))
                } catch (error: IOException) {
                    Log.w("Scan", error)
                    failed += code
                }
                continue
            }
            val answer = try {
                Lookups.find(applicationContext, code)
            } catch (error: IOException) {
                Log.w("Scan", error)
                return@withContext Result.retry()
            }
            when (answer) {
                is BarcodeAnswer.Found -> library.answer(code, answer.name, found(answer.name))
                BarcodeAnswer.Unknown -> library.answer(code, null, null)
                BarcodeAnswer.TooFast -> Unit
                is BarcodeAnswer.LimitReached -> {
                    start(applicationContext, store, answer.until - System.currentTimeMillis())
                    break
                }
            }
        }
        if (failed.isEmpty()) Result.success() else Result.retry()
    }

    private fun found(name: String): FoundGame? = CatalogLookup.open(CatalogWorker.file(applicationContext))?.use { catalog ->
        catalog.product(name, Region.country)
    }

    companion object {
        private const val STORE = "store"

        /** After the run going on now, if there is one: it may have just finished looking. */
        fun start(context: Context, store: String, afterMs: Long = Lookups.pausedUntil(context)?.minus(System.currentTimeMillis()) ?: 0) {
            val request = OneTimeWorkRequestBuilder<ScanWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .setInitialDelay(maxOf(0, afterMs), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(STORE to store))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("scans-$store", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
