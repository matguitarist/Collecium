package io.github.matguitarist.collecium.data

import android.content.Context
import android.net.Uri
import io.github.matguitarist.androidlib.image.PictureStyle
import io.github.matguitarist.androidlib.image.Pictures
import java.io.File
import java.io.IOException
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

    companion object {
        const val PREFIX = "photo-"
        /** WebP from a phone, HEIC from the Mac. */
        private val name = Regex("photo-[0-9a-f-]{36}\\.(webp|heic)")
        fun isPhoto(cover: String): Boolean = name.matches(cover)
    }
}
