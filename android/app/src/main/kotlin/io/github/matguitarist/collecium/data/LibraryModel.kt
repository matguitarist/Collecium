package io.github.matguitarist.collecium.data

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.matguitarist.collecium.backup.Backups
import io.github.matguitarist.collecium.books.BookLookups
import io.github.matguitarist.collecium.books.BookKeys
import io.github.matguitarist.collecium.books.BookService
import io.github.matguitarist.collecium.books.BooksWorker
import io.github.matguitarist.collecium.books.Isbn
import io.github.matguitarist.collecium.catalog.CatalogHit
import io.github.matguitarist.collecium.catalog.CatalogLookup
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.importing.GameyeExport
import io.github.matguitarist.collecium.movies.MovieService
import io.github.matguitarist.collecium.movies.MovieTitle
import io.github.matguitarist.collecium.scanning.BarcodeAnswer
import io.github.matguitarist.collecium.scanning.Lookups
import io.github.matguitarist.collecium.scanning.ProductTitle
import io.github.matguitarist.collecium.scanning.Products
import io.github.matguitarist.collecium.scanning.ScanWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val books = BookLookups(application, library, store)

    /** Null until it's read: an empty collection is an empty list. */
    private val shelfNow = MutableStateFlow<List<ShelfCopy>?>(null)
    val shelf: StateFlow<List<ShelfCopy>?> = shelfNow.asStateFlow()

    private val settings = application.getSharedPreferences(Backups.settingsName(store), Context.MODE_PRIVATE)
    private val sortNow = MutableStateFlow(settings.getString(SORT, null).let { id -> ShelfSort.entries.firstOrNull { it.id == id } ?: ShelfSort.Title })
    val sort: StateFlow<ShelfSort> = sortNow.asStateFlow()

    val hasBackupFailed: Boolean get() = Backups(getApplication(), store).hasFailed

    fun sortBy(sort: ShelfSort) {
        sortNow.value = sort
        settings.edit { putString(SORT, sort.id) }
    }

    private val startedNow = MutableStateFlow(settings.getStringSet(STARTED, null).orEmpty().let { names -> CollectionType.entries.filter { it.name in names }.toSet() })

    /** The collections the person started, empty ones too. */
    val started: StateFlow<Set<CollectionType>> = startedNow.asStateFlow()

    fun start(types: Set<CollectionType>) = keepStarted(startedNow.value + types)

    /** Only for an empty one: it takes nothing away. */
    fun forget(type: CollectionType) = keepStarted(startedNow.value - type)

    /** The collection last looked at, to open on it. */
    var lastType: CollectionType?
        get() = settings.getString(LAST_TYPE, null).let { name -> CollectionType.entries.firstOrNull { it.name == name } }
        set(value) = settings.edit { putString(LAST_TYPE, value?.name) }

    private fun keepStarted(types: Set<CollectionType>) {
        startedNow.value = types
        settings.edit { putStringSet(STARTED, types.map { it.name }.toSet()) }
    }

    private val importNow = MutableStateFlow<ImportState>(ImportState.None)
    val import: StateFlow<ImportState> = importNow.asStateFlow()

    private val oneMatchAtATime = Mutex()

    private val scansNow = MutableStateFlow<List<Scan>>(emptyList())
    val scans: StateFlow<List<Scan>> = scansNow.asStateFlow()

    private val photos = Photos(application)

    init {
        // A test's store shares the folder, and knows nothing of the real one's.
        if (store == "library.db") write { photos.sweep(library) }
        // Read again after each write, by this page or by the lookups in the background.
        viewModelScope.launch {
            library.changes.collect {
                reload()
                withContext(Dispatchers.IO) { BooksWorker.startIfNeeded(application, library, store) }
            }
        }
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

    /** Books by title or author, or movies by title. Null when the service can't be reached. */
    suspend fun searchOnline(kind: ItemKind, text: String, language: String): List<Found>? = withContext(Dispatchers.IO) {
        try {
            if (kind == ItemKind.Book) BookService.search(text, language, BookKeys.googleBooksKey(getApplication())) else MovieService.search(text, language)
        } catch (error: IOException) {
            Log.w("Online", error)
            null
        }
    }

    /** Adds the book or movie picked, for [scan] when it was picked for one. Gives its item. */
    suspend fun pick(found: Found, scan: String?): String? = withContext(Dispatchers.IO) {
        if (scan == null) library.add(found) else { library.choose(scan, found); null }
    }

    suspend fun wish(found: Found) = withContext(Dispatchers.IO) { library.wish(found) }

    /** What was last added by title, and the disc it was on: a pile is mostly of one kind. */
    var searchKind: ItemKind
        get() = settings.getString(SEARCH_KIND, null).let { id -> ItemKind.entries.firstOrNull { it.id == id } ?: ItemKind.Game }
        set(value) = settings.edit { putString(SEARCH_KIND, value.id) }
    var movieFormat: Platform
        get() = settings.getString(MOVIE_FORMAT, null)?.let(Platform::named) ?: Platform.Dvd
        set(value) = settings.edit { putString(MOVIE_FORMAT, value.catalogName) }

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

    // The wishlist, and what's to review. Each gives what to put back when it's undone.

    suspend fun wish(hit: CatalogHit) {
        val match = catalog { it.get(hit.id) } ?: return
        withContext(Dispatchers.IO) { library.wish(FoundGame(match, hit.platform, Region.country)) }
    }

    suspend fun buy(copy: String, completeness: Completeness?, paid: Money?): Library.Before? =
        withContext(Dispatchers.IO) { library.buy(copy, completeness, paid) }

    suspend fun sell(copy: String, price: Money?): Library.Before? = withContext(Dispatchers.IO) { library.sell(copy, price) }
    suspend fun keep(copy: String): Library.Before? = withContext(Dispatchers.IO) { library.keep(copy) }

    suspend fun link(item: String, hit: CatalogHit): Library.Before? = catalog { it.get(hit.id) }?.let { match ->
        withContext(Dispatchers.IO) { library.link(item, match, hit.platform) }
    }

    suspend fun leave(item: String): Library.Before? = withContext(Dispatchers.IO) { library.leave(item) }

    fun putBack(before: Library.Before) = write { library.putBack(before) }

    // By hand

    suspend fun keepPhoto(uri: Uri): String? = photos.keep(uri)
    fun dropPhoto(name: String) = write { photos.drop(name) }

    /** The person's own picture. Without one, the catalog's comes back. */
    suspend fun setCover(item: String, photo: String?) {
        replacingCover(item) { library.setCovers(mapOf(item to photo)) }
        if (photo == null) match()
    }

    /** The photo it had goes, once nothing shows it. */
    private suspend fun replacingCover(item: String, change: () -> Unit) = withContext(Dispatchers.IO) {
        val before = library.item(item)?.cover
        change()
        if (before != null && Photos.isPhoto(before)) photos.dropUnused(before, library)
    }

    suspend fun addByHand(edit: ItemEdit): String = withContext(Dispatchers.IO) { library.addByHand(edit, Region.country) }
    suspend fun wishByHand(edit: ItemEdit) = withContext(Dispatchers.IO) { library.wishByHand(edit, Region.country) }
    suspend fun chooseByHand(scan: String, edit: ItemEdit) = withContext(Dispatchers.IO) { library.chooseByHand(scan, edit, Region.country) }

    /** With its title corrected, the catalog may know it. */
    suspend fun editItem(item: String, edit: ItemEdit) {
        replacingCover(item) { library.editItem(item, edit) }
        match()
    }

    // "Do I already own this?"

    private val isCheckingNow = MutableStateFlow(settings.getBoolean(CHECKS, false))

    /** Scan's second mode, remembered: it answers, and adds nothing. */
    val isChecking: StateFlow<Boolean> = isCheckingNow.asStateFlow()
    private val checkNow = MutableStateFlow<OwnCheck?>(null)
    val check: StateFlow<OwnCheck?> = checkNow.asStateFlow()
    private var checking: Job? = null

    fun setChecking(isOn: Boolean) {
        isCheckingNow.value = isOn
        checkNow.value = null
        settings.edit { putBoolean(CHECKS, isOn) }
    }

    /** Answers for [code], from this phone when it was seen before. The last box asked about is the one that counts. */
    fun check(code: String) {
        checking?.cancel()
        checking = viewModelScope.launch {
            checkNow.value = withContext(Dispatchers.IO) { answer(code) } ?: run {
                checkNow.value = OwnCheck(code, OwnCheck.State.Looking)
                withContext(Dispatchers.IO) { lookUp(code) }
            }
        }
    }

    /** Without the network. Null when the code was never asked about. */
    private suspend fun answer(code: String): OwnCheck? {
        var known = library.known(code) ?: return null
        val name = known.name
        if (known.itemId == null && name != null && !known.isRefused) {
            // The catalog may be newer than the last time.
            catalog { it.product(name, Region.country) }?.let { library.answer(code, name, it) }
            known = library.known(code) ?: return null
        }
        val shelf = library.shelf()
        return known.itemId?.let(library::item)?.let { OwnCheck.of(code, it, shelf) }
            ?: OwnCheck.unknown(code, name, name?.let { titleIn(code, it) }, shelf, ItemKind.of(code, name))
    }

    private fun titleIn(code: String, name: String): String =
        (if (ItemKind.of(code, name) == ItemKind.Movie) MovieTitle.read(name)?.titles?.firstOrNull() else null) ?: ProductTitle.searchText(name)

    private suspend fun lookUp(code: String): OwnCheck = try {
        if (Isbn.isBook(code)) {
            val book = BookService.find(code, BookKeys.googleBooksKey(getApplication()))
            library.answer(code, book?.title, book)
            answer(code) ?: OwnCheck(code, OwnCheck.State.Unknown)
        } else when (val found = Lookups.find(getApplication(), code)) {
            is BarcodeAnswer.Found -> {
                // Remembered, with its item: that's not a copy, so the collection stays as it was.
                Products.answer(getApplication(), library, code, found.name)
                answer(code) ?: OwnCheck(code, OwnCheck.State.Unknown)
            }
            is BarcodeAnswer.LimitReached -> OwnCheck(code, OwnCheck.State.LimitReached)
            else -> {
                library.answer(code, null, null as FoundGame?)
                OwnCheck(code, OwnCheck.State.Unknown)
            }
        }
    } catch (error: IOException) {
        Log.w("Scan", error)
        OwnCheck(code, OwnCheck.State.Offline)
    }

    /** From an answer: bought, or wanted. */
    fun take(status: CopyStatus) {
        val asked = checkNow.value ?: return
        val item = asked.itemId ?: return
        viewModelScope.launch {
            val taken = withContext(Dispatchers.IO) { library.take(item, status) }
            checkNow.value = asked.copy(taken = taken)
        }
    }

    fun undoTake() {
        val asked = checkNow.value ?: return
        val taken = asked.taken ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { library.undo(taken) }
            checkNow.value = asked.copy(taken = null)
        }
    }

    fun startScanning() {
        checkNow.value = null
        write { library.clearSettledScans() }
    }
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
                        val covers = library.withoutCover().mapNotNull { item -> catalog.get(item.catalogId)?.cover(item.country)?.let { item.id to it } } +
                            // Until the catalog has the game on its own platform: matching puts the right one instead.
                            library.unmatched(withoutCover = true).mapNotNull { item -> catalog.borrowedCover(item.title, item.platform, item.country)?.let { item.id to it } }
                        if (covers.isNotEmpty()) library.setCovers(covers.toMap())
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
        private const val CHECKS = "scanChecks"
        private const val STARTED = "startedTypes"
        private const val LAST_TYPE = "lastType"
        private const val SEARCH_KIND = "searchKind"
        private const val MOVIE_FORMAT = "movieFormat"
        private const val MAX_BYTES = 20 * 1024 * 1024

        /** GAMEYE puts the day in the file's name: 2026_12_25_ge_collection.csv. */
        internal fun dayIn(name: String?): LocalDate? =
            name?.let { Regex("(20\\d\\d)[_-](\\d\\d)[_-](\\d\\d)").find(it) }?.destructured?.let { (year, month, day) ->
                runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            }
    }
}
