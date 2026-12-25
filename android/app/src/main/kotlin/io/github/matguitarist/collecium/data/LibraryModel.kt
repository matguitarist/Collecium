package io.github.matguitarist.collecium.data

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.matguitarist.collecium.catalog.CatalogHit
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.importing.GameyeExport
import io.github.matguitarist.collecium.scanning.ProductTitle
import io.github.matguitarist.collecium.scanning.ScanWorker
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

/** Where an import is, from the file picked to what it added. */
sealed interface ImportState {
    data object None : ImportState
    data object NotAnExport : ImportState
    data class Preview(val export: GameyeExport, val currency: String, val asOf: LocalDate) : ImportState
    data class Done(val result: ImportResult) : ImportState
}

class LibraryModel(application: Application, private val store: String) : AndroidViewModel(application) {
    private val library = Library.open(application, store)
    val covers = Covers(application)

    /** Null until it's read: an empty collection is an empty list. */
    private val shelfNow = MutableStateFlow<List<ShelfCopy>?>(null)
    val shelf: StateFlow<List<ShelfCopy>?> = shelfNow.asStateFlow()

    private val settings = application.getSharedPreferences(if (store == "library.db") "settings" else "settings-$store", Context.MODE_PRIVATE)
    private val sortNow = MutableStateFlow(settings.getString(SORT, null).let { id -> ShelfSort.entries.firstOrNull { it.id == id } ?: ShelfSort.Title })
    val sort: StateFlow<ShelfSort> = sortNow.asStateFlow()

    fun sortBy(sort: ShelfSort) {
        sortNow.value = sort
        settings.edit { putString(SORT, sort.id) }
    }

    private val importNow = MutableStateFlow<ImportState>(ImportState.None)
    val import: StateFlow<ImportState> = importNow.asStateFlow()

    private val oneMatchAtATime = Mutex()

    private val scansNow = MutableStateFlow<List<Scan>>(emptyList())
    val scans: StateFlow<List<Scan>> = scansNow.asStateFlow()

    init {
        // Read again after each write, by this page or by the lookups in the background.
        viewModelScope.launch { library.changes.collect { reload() } }
        viewModelScope.launch { if (withContext(Dispatchers.IO) { library.waitingCodes() }.isNotEmpty()) ScanWorker.start(application, store) }
    }

    private suspend fun reload() {
        val (shelf, scans) = withContext(Dispatchers.IO) { library.shelf() to library.scans() }
        shelfNow.value = shelf
        scansNow.value = scans
    }

    private fun write(body: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { body() }
    }

    suspend fun item(id: String): ItemDetail? = withContext(Dispatchers.IO) { library.item(id) }

    val changes: StateFlow<Int> get() = library.changes

    private suspend fun <T> catalog(body: (CatalogLookup) -> T): T? = withContext(Dispatchers.IO) {
        CatalogLookup.open(CatalogWorker.file(getApplication()))?.use(body)
    }

    suspend fun summary(catalogId: Long): String? = catalog { it.summary(catalogId) }

    /** Null when there's no catalog to search. */
    suspend fun search(text: String): List<CatalogHit>? = catalog { it.search(text) }

    /** A search from a shop's name for something, with fewer of its last words until games are found. */
    suspend fun startOfSearch(name: String): String = catalog { catalog ->
        val words = ProductTitle.searchText(name).split(' ')
        (words.size downTo 1).map { words.take(it).joinToString(" ") }.firstOrNull { catalog.search(it, limit = 1).isNotEmpty() }
    } ?: ProductTitle.searchText(name)

    fun scan(code: String) = write {
        library.scan(code)
        if (code in library.waitingCodes()) ScanWorker.start(getApplication(), store)
    }

    /** Null [copy] adds one. [value] is written when [isValueChanged]: null forgets what it was. */
    suspend fun save(item: String, copy: String?, edit: CopyEdit, value: Money?, isValueChanged: Boolean) =
        withContext(Dispatchers.IO) { library.save(item, copy, edit, value, isValueChanged) }

    /** True when it was the item's last copy. */
    suspend fun delete(item: String, copy: String): Boolean = withContext(Dispatchers.IO) {
        library.setDeleted(copy, true)
        library.item(item)?.copies.isNullOrEmpty()
    }

    fun restore(copy: String) = write { library.setDeleted(copy, false) }

    fun startScanning() = write { library.clearSettledScans() }
    fun undoScan(scan: Scan) = write { library.undoScan(scan.id) }
    /** Done once the scans are read again: the search that follows starts from the shop's name, not the wrong game's. */
    suspend fun refuse(scan: Scan) {
        withContext(Dispatchers.IO) { library.refuse(scan.id) }
        reload()
    }
    fun addAnother(scan: Scan) = write { library.addAnother(scan.id) }
    fun buy(scan: Scan) = write { library.buy(scan.id) }

    /**
     * Adds the game picked, for [scan] when it was picked for one. Gives its item. [platform]: the box's own, when the
     * catalog has the game on others only.
     */
    suspend fun pick(hit: CatalogHit, scan: String?, platform: String? = null): String? {
        val match = catalog { it.get(hit.id) } ?: return null
        val found = FoundGame(match, platform ?: hit.platform, Region.country, isElsewhere = platform != null)
        return withContext(Dispatchers.IO) {
            if (scan == null) library.add(found) else { library.choose(scan, found); null }
        }
    }

    /** Asks the catalog about every game not found yet, then fetches the covers missing. Run when either changes. */
    fun match() {
        viewModelScope.launch {
            oneMatchAtATime.withLock {
                withContext(Dispatchers.IO) {
                    CatalogLookup.open(CatalogWorker.file(getApplication()))?.use { catalog ->
                        val items = library.unmatched()
                        val found = items.mapNotNull { item -> catalog.find(item.title, item.platform)?.let { item to it } }
                        if (found.isNotEmpty()) library.match(found)
                        for ((code, name) in library.unmatchedNames()) catalog.product(name, Region.country)?.let { library.answer(code, name, it) }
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
                else ImportState.Preview(export, Region.currency, dayIn(name) ?: LocalDate.now())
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

    companion object {
        private const val SORT = "shelfSort"
        private const val MAX_BYTES = 20 * 1024 * 1024

        /** GAMEYE puts the day in the file's name: 2026_12_25_ge_collection.csv. */
        internal fun dayIn(name: String?): LocalDate? =
            name?.let { Regex("(20\\d\\d)[_-](\\d\\d)[_-](\\d\\d)").find(it) }?.destructured?.let { (year, month, day) ->
                runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            }
    }
}
