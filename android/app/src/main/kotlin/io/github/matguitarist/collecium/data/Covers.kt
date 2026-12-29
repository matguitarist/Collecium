package io.github.matguitarist.collecium.data

import android.content.Context
import android.graphics.ImageDecoder
import android.net.ConnectivityManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.matguitarist.androidlib.download.Download
import io.github.matguitarist.androidlib.download.DownloadOptions
import io.github.matguitarist.androidlib.image.PictureStyle
import io.github.matguitarist.androidlib.image.Pictures
import io.github.matguitarist.collecium.books.BookService
import io.github.matguitarist.collecium.movies.MovieService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Front covers, kept on the phone as WebP at most 1200 px so they show in airplane mode. The originals weigh ten times
 * more, so they are fetched only on a network that doesn't count what's used.
 */
class Covers(private val context: Context) {
    private val folder = File(context.filesDir, "covers")
    private val fewAtATime = Semaphore(4)
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val memory = object : LruCache<String, ImageBitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val photos = Photos(context)

    private fun file(name: String) = if (Photos.isPhoto(name)) photos.file(name) else File(folder, name.substringBeforeLast('.') + ".webp")

    fun cached(name: String, width: Int): ImageBitmap? = memory.get("$name@$width")

    /** The cover, about [width] px wide. Null when it isn't on the phone and can't be fetched now. */
    suspend fun load(name: String, width: Int): ImageBitmap? = cached(name, width) ?: withContext(Dispatchers.IO) {
        if (!fetch(name)) return@withContext null
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file(name))) { decoder, info, _ ->
                decoder.setTargetSampleSize((info.size.width / width.coerceAtLeast(1)).coerceAtLeast(1))
            }.asImageBitmap().also { memory.put("$name@$width", it) }
        } catch (_: IOException) {
            // Fetched again next time. The person's own can't be.
            if (!Photos.isPhoto(name)) file(name).delete()
            null
        }
    }

    /** True once the cover is on the phone. */
    suspend fun fetch(name: String): Boolean = withContext(Dispatchers.IO) {
        val target = file(name)
        if (target.isFile) return@withContext true
        if (Photos.isPhoto(name)) return@withContext false
        locks.getOrPut(name) { Mutex() }.withLock {
            if (target.isFile) return@withLock true
            fewAtATime.withPermit { if (isFree()) download(name, target) else false }
        }
    }

    private suspend fun download(name: String, target: File): Boolean {
        val original = File(context.cacheDir, "cover-${UUID.randomUUID()}")
        return try {
            // A poster's address changes when Wikipedia gets a better one, so the page is asked for it.
            val address = moviePage(name)?.let { MovieService.poster(it) ?: return false }
                ?: appleBook(name)?.let { BookService.appleArtwork(it) ?: return false }
                ?: address(name)
            Download.file(address, original, options = DownloadOptions(userAgent = "Android"))
            val picture = Pictures.convert(original.readBytes(), PictureStyle.Cover) ?: return false
            folder.mkdirs()
            val partial = File(folder, ".${target.name}")
            partial.writeBytes(picture.data)
            partial.renameTo(target)
        } catch (_: IOException) {
            false
        } finally {
            original.delete()
        }
    }

    private fun isFree(): Boolean {
        val network = context.getSystemService(ConnectivityManager::class.java)
        return network.activeNetwork != null && !network.isActiveNetworkMetered
    }

    companion object {
        /** The page a movie's poster is on. */
        internal fun moviePage(name: String): String? = Regex("wikipedia-(\\d+)\\.jpg").matchEntire(name)?.groupValues?.get(1)

        /** The trackId an Apple Books cover is for. */
        internal fun appleBook(name: String): String? = Regex("applebooks-(\\d+)\\.jpg").matchEntire(name)?.groupValues?.get(1)

        /** Where a cover comes from: a book's from Open Library or Google Books, the others from LaunchBox. */
        internal fun address(name: String): String =
            Regex("openlibrary-(\\d+)\\.jpg").matchEntire(name)?.let { "https://covers.openlibrary.org/b/id/${it.groupValues[1]}-L.jpg" }
                ?: Regex("googlebooks-([A-Za-z0-9_-]+)\\.jpg").matchEntire(name)?.let { "https://books.google.com/books/content?id=${it.groupValues[1]}&printsec=frontcover&img=1&zoom=1" }
                ?: "https://images.launchbox-app.com/$name"
    }
}
