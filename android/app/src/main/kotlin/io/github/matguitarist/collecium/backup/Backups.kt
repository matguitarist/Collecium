package io.github.matguitarist.collecium.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.matguitarist.androidlib.shell.AutoBackup
import io.github.matguitarist.androidlib.shell.BackupFolder
import io.github.matguitarist.androidlib.shell.SafFolder
import io.github.matguitarist.collecium.data.Library
import io.github.matguitarist.collecium.data.Photos
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

/** A backup in the folder, by its name's day. */
data class BackupCopy(val day: LocalDate, val name: String, val uri: Uri)

/** The folder the person chose, a file a day in it, and how the last one went. One [store], one folder. */
class Backups(private val context: Context, private val store: String) {
    private val settings = context.getSharedPreferences(settingsName(store), Context.MODE_PRIVATE)

    // "Collecium Test" keeps its files apart from Collecium's, in the same folder too.
    private val name = "${context.applicationInfo.loadLabel(context.packageManager)} Backup"
    private val policy = AutoBackup(name, everyDays = 1, keep = 30)
    private val folders = BackupFolder(context, policy)
    private val files = SafFolder(context)
    val library: Library get() = Library.open(context, store)
    private val photos = Photos(context)

    /** The collection now, with the photos it shows. */
    fun current(): Backup {
        val backup = library.backup()
        val names = backup.rows("item").filter { "deletedAt" !in it }.mapNotNull { it["cover"] as? String }.filter(Photos::isPhoto).distinct()
        return backup.copy(photos = names.mapNotNull { name -> photos.read(name)?.let { name to Base64.getEncoder().encodeToString(it) } }.toMap())
    }

    val folder: Uri? get() = settings.getString(FOLDER, null)?.toUri()
    val last: Instant? get() = settings.getString(LAST, null)?.let(Instant::parse)
    val hasFailed: Boolean get() = settings.getBoolean(FAILED, false)

    fun choose(tree: Uri) {
        folder?.takeIf { it != tree }?.let(folders::release)
        folders.keep(tree)
        settings.edit { putString(FOLDER, tree.toString()) }
    }

    /** Null when it's gone, or can't be read any more. */
    suspend fun folderName(): String? = folder?.let { folders.name(it) }

    /** Today's file. An empty collection is never written: it would push the good ones out. */
    suspend fun backUp(): Boolean {
        val tree = folder ?: return false
        val backup = current()
        if (backup.copies == 0) return true
        val isDone = folders.save(tree, "$name ${LocalDate.now()}.json", backup.text())
        if (!isDone) Log.w("Backup", "The folder can't be written to")
        settings.edit {
            putBoolean(FAILED, !isDone)
            if (isDone) putString(LAST, backup.createdAt.toString())
        }
        return isDone
    }

    /** Collecium's backups in the folder, whichever copy of the app made them. The latest first. */
    suspend fun list(): List<BackupCopy> {
        val any = AutoBackup("Backup")
        // Android takes the access back when the folder is moved or deleted.
        val inside = try {
            folder?.let { files.children(it) }.orEmpty()
        } catch (error: SecurityException) {
            Log.w("Backup", error)
            emptyMap()
        } catch (error: IllegalArgumentException) {
            Log.w("Backup", error)
            emptyMap()
        }
        return inside
            .mapNotNull { (name, uri) -> any.dateOf(name)?.takeIf { name.startsWith("Collecium") }?.let { BackupCopy(it, name, uri) } }
            .sortedWith(compareByDescending<BackupCopy> { it.day }.thenBy { it.name })
    }

    fun read(uri: Uri): Backup.Reading = try {
        context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_BYTES).decodeToString() }?.let { Backup.read(it, Library.VERSION) }
    } catch (error: IOException) {
        Log.w("Backup", error)
        null
    } catch (error: SecurityException) {
        Log.w("Backup", error)
        null
    } ?: Backup.Reading.NotABackup

    fun write(uri: Uri, text: String): Boolean = try {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } != null
    } catch (error: IOException) {
        Log.w("Backup", error)
        false
    } catch (error: SecurityException) {
        Log.w("Backup", error)
        false
    }

    private val before get() = File(context.filesDir, "before-restore-$store.json")

    /** What was here is kept first, for [undoRestore]. */
    fun restore(backup: Backup) {
        val partial = File(before.path + ".part")
        partial.writeText(library.backup().text())
        if (!partial.renameTo(before)) throw IOException("Can't keep the collection before a restore")
        for ((name, data) in backup.photos) try {
            photos.write(name, Base64.getDecoder().decode(data))
        } catch (error: IllegalArgumentException) {
            throw IOException(error)
        }
        library.restore(backup)
    }

    /** The photos that were here still are: a restore removes none. */
    fun undoRestore() {
        val reading = Backup.read(before.readText(), Library.VERSION)
        if (reading is Backup.Reading.Read) library.restore(reading.backup)
    }

    companion object {
        private const val FOLDER = "backupFolder"
        private const val LAST = "backupLast"
        private const val FAILED = "backupFailed"
        private const val MAX_BYTES = 200 * 1024 * 1024

        /** Tests have a store of their own, and settings of their own with it. */
        fun settingsName(store: String) = if (store == "library.db") "settings" else "settings-$store"
    }
}
