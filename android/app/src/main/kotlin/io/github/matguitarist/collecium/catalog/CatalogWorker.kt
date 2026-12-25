package io.github.matguitarist.collecium.catalog

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.matguitarist.androidlib.download.Download
import io.github.matguitarist.androidlib.download.DownloadException
import io.github.matguitarist.androidlib.download.DownloadOptions
import io.github.matguitarist.androidlib.download.RetryPolicy
import io.github.matguitarist.collecium.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** Downloads LaunchBox's games and keeps the chosen platforms, whether or not Collecium is open. */
class CatalogWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private var toldAt = 0L

    override suspend fun doWork(): Result = oneAtATime.withLock {
        withContext(Dispatchers.IO) {
            val platforms = inputData.getStringArray(PLATFORMS)?.toSet()
            val zip = File(applicationContext.cacheDir, "catalog.zip")
            try {
                if (applicationContext.filesDir.usableSpace < ROOM) return@withContext failure(CatalogFailure.Space)
                stayAwake()
                val started = System.nanoTime()
                Download.file(URL, zip, options = DownloadOptions(userAgent = "Android", retry = RetryPolicy.Patient)) {
                    tell(Phase.Downloading, it.received, it.total ?: DOWNLOAD_BYTES)
                }
                val downloaded = System.nanoTime()
                val games = build(zip, platforms)
                val file = file(applicationContext)
                Log.i(TAG, "download ${seconds(started, downloaded)} s, build ${seconds(downloaded, System.nanoTime())} s, " +
                    "$games games, ${file.length()} bytes, ${peakMemory()}")
                Result.success()
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadException.Storage) {
                Log.w(TAG, error)
                failure(CatalogFailure.Space)
            } catch (error: DownloadException) {
                Log.w(TAG, error)
                failure(CatalogFailure.Network)
            } catch (error: UnreadableCatalog) {
                Log.w(TAG, error)
                failure(CatalogFailure.Unreadable)
            } catch (error: IOException) {
                Log.w(TAG, error)
                failure(CatalogFailure.Network)
            } finally {
                zip.delete()
            }
        }
    }

    /**
     * A plain background job loses the network, then its turn, a minute after the phone sleeps. Android allows this
     * only while Collecium is in sight: a job that had to wait for Wi-Fi goes on as a plain one.
     */
    private suspend fun stayAwake() {
        try {
            setForeground(getForegroundInfo())
        } catch (error: IllegalStateException) {
            if (error is CancellationException) throw error
            Log.w(TAG, "Runs as a plain job", error)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val title = context.getString(R.string.catalog_downloading)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(NAME, context.getString(R.string.catalog_title), NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(context, NAME)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setOngoing(true).setProgress(0, 0, true)
            .build()
        return ForegroundInfo(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private fun build(zip: File, platforms: Set<String>?): Int = try {
        ZipFile(zip).use { archive ->
            val entry = archive.getEntry("Metadata.xml") ?: throw IOException("No Metadata.xml")
            CatalogFile(file(applicationContext)).replace { partial ->
                CatalogDatabase.write(partial, platforms) { sink ->
                    val input = Counted(archive.getInputStream(entry))
                    val reader = CatalogReader(platforms, sink)
                    reader.read(input) {
                        if (isStopped) throw CancellationException("Stopped")
                        tell(Phase.Reading, input.count, entry.size)
                    }
                    if (reader.games == 0) throw IOException("No game for these platforms")
                    reader.games
                }
            }
        }
    } catch (error: IOException) {
        throw UnreadableCatalog(error)
    }

    private fun failure(reason: CatalogFailure) = Result.failure(workDataOf(REASON to reason.name))

    /** Four times a second is enough for a bar. */
    private fun tell(phase: Phase, done: Long, total: Long) {
        val now = System.nanoTime() / 1_000_000
        if (now - toldAt < 250) return
        toldAt = now
        setProgressAsync(workDataOf(PHASE to phase.name, DONE to done, TOTAL to total))
    }

    private fun seconds(from: Long, to: Long) = (to - from) / 1_000_000_000

    private fun peakMemory() = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmHWM") }.orEmpty()

    private class UnreadableCatalog(cause: IOException) : Exception(cause)

    private class Counted(input: InputStream) : FilterInputStream(input) {
        var count = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) count += it }
    }

    private enum class Phase { Downloading, Reading }

    companion object {
        /** What the download weighed on 25 December 2026, for the words before it starts. */
        const val DOWNLOAD_BYTES = 112_088_344L

        /** What the whole catalog takes on the phone, measured that day. */
        const val EVERYTHING_BYTES = 122_195_968L

        /** The download, the catalog being made, and the one it replaces. */
        const val ROOM = 400_000_000L

        private const val URL = "https://gamesdb.launchbox-app.com/Metadata.zip"
        private const val NAME = "catalog"
        private const val TAG = "Catalog"
        private const val PLATFORMS = "platforms"
        private const val REASON = "reason"
        private const val PHASE = "phase"
        private const val DONE = "done"
        private const val TOTAL = "total"

        /** One that was cancelled may still be putting its files away when the next starts. */
        private val oneAtATime = Mutex()

        fun file(context: Context) = File(context.noBackupFilesDir, "catalog/games.db")

        fun start(context: Context, scope: CatalogScope, onMobileData: Boolean) {
            val platforms = when (scope) {
                CatalogScope.Everything -> null
                is CatalogScope.Only -> scope.platforms.map { it.catalogName }.toTypedArray()
            }
            val network = if (onMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED
            val request = OneTimeWorkRequestBuilder<CatalogWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .setInputData(if (platforms == null) Data.EMPTY else workDataOf(PLATFORMS to platforms))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        fun works(context: Context) = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NAME)

        fun state(work: WorkInfo?): CatalogState = when (work?.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> CatalogState.Waiting
            WorkInfo.State.RUNNING -> {
                val done = work.progress.getLong(DONE, 0)
                val total = work.progress.getLong(TOTAL, DOWNLOAD_BYTES)
                if (work.progress.getString(PHASE) == Phase.Reading.name) CatalogState.Reading(done.toFloat() / total)
                else CatalogState.Downloading(done, total)
            }
            WorkInfo.State.FAILED -> CatalogState.Failed(
                CatalogFailure.entries.firstOrNull { it.name == work.outputData.getString(REASON) } ?: CatalogFailure.Unreadable
            )
            else -> CatalogState.Idle
        }
    }
}
