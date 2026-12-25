package io.github.matguitarist.collecium.scanning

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
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.data.FoundGame
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Region
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Looks up the barcodes waiting, one by one, at the pace the service allows. It goes on when Collecium is closed. */
class ScanWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = inputData.getString(STORE) ?: "library.db"
        val library = Library.open(applicationContext, store)
        while (true) {
            val code = library.waitingCodes().firstOrNull() ?: break
            delay(pace.waitBefore(System.currentTimeMillis()))
            pace.asked(System.currentTimeMillis())
            val answer = try {
                BarcodeService.find(code)
            } catch (error: IOException) {
                Log.w("Scan", error)
                return@withContext Result.retry()
            }
            when (answer) {
                is BarcodeAnswer.Found -> library.answer(code, answer.name, found(answer.name))
                BarcodeAnswer.Unknown -> library.answer(code, null, null)
                BarcodeAnswer.TooFast -> pace.slowDown(System.currentTimeMillis())
                is BarcodeAnswer.LimitReached -> {
                    settings(applicationContext).edit { putLong(UNTIL, answer.until) }
                    start(applicationContext, store, answer.until - System.currentTimeMillis())
                    break
                }
            }
        }
        Result.success()
    }

    private fun found(name: String): FoundGame? = CatalogLookup.open(CatalogWorker.file(applicationContext))?.use { catalog ->
        catalog.product(name)?.let { (match, platform) -> FoundGame(match, platform, Region.country) }
    }

    companion object {
        private const val STORE = "store"
        private const val UNTIL = "lookupsPausedUntil"

        /** The service counts for the whole phone, not for one run. */
        private val pace = LookupPace()

        private fun settings(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

        /** When lookups go on after the day's limit, in milliseconds. Null when they aren't stopped. */
        fun pausedUntil(context: Context): Long? = settings(context).getLong(UNTIL, 0).takeIf { it > System.currentTimeMillis() }

        /** After the run going on now, if there is one: it may have just finished looking. */
        fun start(context: Context, store: String, afterMs: Long = pausedUntil(context)?.minus(System.currentTimeMillis()) ?: 0) {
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
