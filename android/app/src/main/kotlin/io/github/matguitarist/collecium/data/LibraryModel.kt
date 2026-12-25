package io.github.matguitarist.collecium.data

import android.app.Application
import android.content.res.Resources
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.importing.GameyeExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.util.Currency

/** Where an import is, from the file picked to what it added. */
sealed interface ImportState {
    data object None : ImportState
    data object NotAnExport : ImportState
    data class Preview(val export: GameyeExport, val currency: String, val asOf: LocalDate) : ImportState
    data class Done(val result: ImportResult) : ImportState
}

class LibraryModel(application: Application, store: String) : AndroidViewModel(application) {
    private val library = Library(application, store)
    val covers = Covers(application)

    /** Null until it's read: an empty collection is an empty list. */
    private val shelfNow = MutableStateFlow<List<ShelfCopy>?>(null)
    val shelf: StateFlow<List<ShelfCopy>?> = shelfNow.asStateFlow()

    private val importNow = MutableStateFlow<ImportState>(ImportState.None)
    val import: StateFlow<ImportState> = importNow.asStateFlow()

    private val oneMatchAtATime = Mutex()

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        shelfNow.value = withContext(Dispatchers.IO) { library.shelf() }
    }

    /** Asks the catalog about every game not found yet, then fetches the covers missing. Run when either changes. */
    fun match() {
        viewModelScope.launch {
            oneMatchAtATime.withLock {
                withContext(Dispatchers.IO) {
                    CatalogLookup.open(CatalogWorker.file(getApplication()))?.use { catalog ->
                        val items = library.unmatched()
                        val found = items.mapNotNull { item -> catalog.find(item.title, item.platform)?.let { item to it } }
                        library.match(found)
                        if (items.isNotEmpty()) Log.i("Library", "${found.size} of ${items.size} games found")
                    }
                }
                reload()
            }
            shelfNow.value.orEmpty().mapNotNull { it.cover }.distinct().forEach { launch { covers.fetch(it) } }
        }
    }

    /** [importsAtOnce] is for tests: a person sees the preview first. */
    fun open(uri: Uri, importsAtOnce: Boolean = false) {
        viewModelScope.launch {
            importNow.value = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val text = try {
                    resolver.openInputStream(uri)?.use { it.readNBytes(MAX_BYTES).decodeToString() }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                val export = text?.let(GameyeExport::read)
                if (export == null || export.copies.isEmpty()) ImportState.NotAnExport
                else ImportState.Preview(export, localCurrency(), dayIn(name) ?: LocalDate.now())
            }
            if (importsAtOnce) importNow()
        }
    }

    fun setCurrency(code: String) {
        val preview = importNow.value as? ImportState.Preview ?: return
        importNow.value = preview.copy(currency = code)
    }

    fun importNow() {
        val preview = importNow.value as? ImportState.Preview ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { library.add(preview.export, preview.currency, preview.asOf) }
            importNow.value = ImportState.Done(result)
            reload()
            match()
        }
    }

    fun undoImport() {
        val done = importNow.value as? ImportState.Done ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { library.undo(done.result.batch) }
            importNow.value = ImportState.None
            reload()
        }
    }

    fun closeImport() {
        importNow.value = ImportState.None
    }

    /** From the phone's region: the language chosen for Collecium alone may not have one. */
    private fun localCurrency(): String = try {
        Currency.getInstance(Resources.getSystem().configuration.locales[0])?.currencyCode ?: "USD"
    } catch (_: IllegalArgumentException) {
        "USD"
    }

    companion object {
        private const val MAX_BYTES = 20 * 1024 * 1024

        /** GAMEYE puts the day in the file's name: 2026_12_25_ge_collection.csv. */
        internal fun dayIn(name: String?): LocalDate? =
            name?.let { Regex("(20\\d\\d)[_-](\\d\\d)[_-](\\d\\d)").find(it) }?.destructured?.let { (year, month, day) ->
                runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            }
    }
}
