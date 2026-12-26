package io.github.matguitarist.collecium.backup

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant

/** What was just done, said at the top of the page. */
enum class BackupNews { BackedUp, Saved, SaveFailed, NotABackup, TooNew, Restored, RestoreFailed, Undone }

data class BackupState(
    val isLoaded: Boolean = false,
    val hasFolder: Boolean = false,
    /** Null when the folder is gone. */
    val folderName: String? = null,
    val hasFailed: Boolean = false,
    val last: Instant? = null,
    val copies: List<BackupCopy> = emptyList(),
    val news: BackupNews? = null,
    /** Read, and waiting for a yes. */
    val toRestore: Backup? = null,
    /** How many copies the collection has now, which a restore replaces. */
    val here: Int = 0,
    val isBusy: Boolean = false,
)

class BackupModel(application: Application, private val store: String) : AndroidViewModel(application) {
    private val backups = Backups(application, store)
    private val oneAtATime = Mutex()
    private val now = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = now.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = work { null }

    fun choose(tree: Uri) = work {
        backups.choose(tree)
        // A test's store isn't backed up behind its back.
        if (store == "library.db") BackupWorker.start(getApplication())
        if (backups.backUp()) BackupNews.BackedUp else null
    }

    fun backUp() = work { if (backups.backUp()) BackupNews.BackedUp else null }

    fun save(uri: Uri) = work { saved(uri, backups.library.backup().text()) }

    fun export(uri: Uri) = work { saved(uri, CsvExport.text(backups.library.backup())) }

    private fun saved(uri: Uri, text: String) = if (backups.write(uri, text)) BackupNews.Saved else BackupNews.SaveFailed

    fun open(uri: Uri) = work {
        when (val reading = backups.read(uri)) {
            is Backup.Reading.Read -> {
                now.update { it.copy(toRestore = reading.backup) }
                null
            }
            Backup.Reading.NotABackup -> BackupNews.NotABackup
            Backup.Reading.TooNew -> BackupNews.TooNew
        }
    }

    fun dismiss() = now.update { it.copy(toRestore = null) }

    fun restore(onDone: () -> Unit) {
        val backup = now.value.toRestore ?: return
        dismiss()
        work {
            try {
                backups.restore(backup)
                withContext(Dispatchers.Main) { onDone() }
                BackupNews.Restored
            } catch (error: IOException) {
                Log.w("Backup", error)
                BackupNews.RestoreFailed
            } catch (error: android.database.SQLException) {
                // Nothing was changed: it's one transaction.
                Log.w("Backup", error)
                BackupNews.RestoreFailed
            }
        }
    }

    fun undoRestore() = work {
        backups.undoRestore()
        BackupNews.Undone
    }

    /** One at a time, off the main thread, then the page is read again. */
    private fun work(body: suspend () -> BackupNews?) {
        now.update { it.copy(news = null) }
        viewModelScope.launch(Dispatchers.IO) {
            oneAtATime.withLock {
                now.update { it.copy(isBusy = true) }
                val news = body()
                val name = backups.folderName()
                val copies = backups.list()
                now.update {
                    it.copy(
                        isLoaded = true, hasFolder = backups.folder != null, folderName = name, hasFailed = backups.hasFailed,
                        last = backups.last, copies = copies, news = news, here = backups.library.shelf().size, isBusy = false,
                    )
                }
            }
        }
    }
}
