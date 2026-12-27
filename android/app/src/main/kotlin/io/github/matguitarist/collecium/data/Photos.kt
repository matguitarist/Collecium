package io.github.matguitarist.collecium.data

import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.matguitarist.androidlib.image.PictureStyle
import io.github.matguitarist.androidlib.image.Pictures
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** The person's own pictures for covers. Unlike the catalog's, they can't be fetched again: backups hold them. */
class Photos(context: Context) {
    private val context = context.applicationContext
    private val folder = File(context.filesDir, "photos")

    fun file(name: String) = File(folder, name)

    /** Small, upright and without the place it was taken. Null when it isn't a picture. */
    suspend fun keep(uri: Uri): String? {
        val picture = Pictures.convert(context, uri, PictureStyle.Cover) ?: return null
        val name = "$PREFIX${UUID.randomUUID()}.webp"
        return try {
            write(name, picture.data)
            name
        } catch (_: IOException) {
            null
        }
    }

    fun read(name: String): ByteArray? = try {
        if (isPhoto(name)) file(name).readBytes() else null
    } catch (_: IOException) {
        null
    }

    /** A name from a backup is only ever a photo's: it can't lead to another folder. */
    fun write(name: String, data: ByteArray) {
        if (!isPhoto(name)) return
        folder.mkdirs()
        val partial = File(folder, ".$name")
        partial.writeBytes(data)
        if (!partial.renameTo(file(name))) throw IOException("Can't keep $name")
    }

    /** One that was taken and not kept. */
    fun drop(name: String) {
        if (isPhoto(name)) file(name).delete()
    }

    /** [name] was replaced or removed. It stays while anything else needs it. */
    fun dropUnused(name: String, library: Library) = cleaning { if (name !in inUse(library)) drop(name) }

    /**
     * Takes the ones nothing needs anymore: a cover changes in other ways too, such as a sync. Not a recent one, which may
     * be on a form that isn't saved yet, or be here before the rows that show it.
     */
    fun sweep(library: Library) = cleaning {
        val limit = Instant.now().minus(RECENT).toEpochMilli()
        val old = folder.listFiles().orEmpty().filter { isPhoto(it.name) && it.lastModified() < limit }
        if (old.isEmpty()) return@cleaning
        val used = inUse(library)
        for (file in old) if (file.name !in used) file.delete()
    }

    /** What items show, and what was here before a restore or the first sync. */
    private fun inUse(library: Library): Set<String> =
        library.photos() + context.filesDir.listFiles().orEmpty().filter { it.name.startsWith("before-") }.flatMap { file -> name.findAll(file.readText()).map { it.value } }

    /** When it can't tell what's needed, everything stays. */
    private fun cleaning(body: () -> Unit) = try {
        body()
    } catch (error: IOException) {
        Log.w("Photos", error)
        Unit
    }

    companion object {
        private val RECENT = Duration.ofDays(7)
        const val PREFIX = "photo-"
        /** WebP from a phone, HEIC from the Mac. */
        private val name = Regex("photo-[0-9a-f-]{36}\\.(webp|heic)")
        fun isPhoto(cover: String): Boolean = name.matches(cover)
    }
}
