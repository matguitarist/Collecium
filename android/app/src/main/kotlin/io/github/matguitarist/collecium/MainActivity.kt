package io.github.matguitarist.collecium

import android.app.PendingIntent
import android.app.UiModeManager
import android.content.ContentResolver
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.matguitarist.androidlib.barcode.Barcodes
import io.github.matguitarist.androidlib.sync.SyncKeeper
import io.github.matguitarist.androidlib.sync.SyncProblem
import io.github.matguitarist.collecium.backup.BackupModel
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.CollectionType
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.ItemDetail
import io.github.matguitarist.collecium.data.ItemEdit
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Money
import io.github.matguitarist.collecium.data.Started
import io.github.matguitarist.collecium.movies.MovieTitle
import io.github.matguitarist.collecium.scanning.ProductTitle
import io.github.matguitarist.collecium.settings.AppSettings
import io.github.matguitarist.collecium.sync.Sync
import io.github.matguitarist.collecium.sync.SyncWorker
import io.github.matguitarist.collecium.ui.BackupScreen
import io.github.matguitarist.collecium.ui.BooksScreen
import io.github.matguitarist.collecium.ui.ByHandScreen
import io.github.matguitarist.collecium.ui.CatalogScreen
import io.github.matguitarist.collecium.ui.ColleciumTheme
import io.github.matguitarist.collecium.ui.EditCopyScreen
import io.github.matguitarist.collecium.ui.HomeScreen
import io.github.matguitarist.collecium.ui.ImportScreen
import io.github.matguitarist.collecium.ui.ItemScreen
import io.github.matguitarist.collecium.ui.NewCollectionScreen
import io.github.matguitarist.collecium.ui.ReviewScreen
import io.github.matguitarist.collecium.ui.ScanScreen
import io.github.matguitarist.collecium.ui.SearchScreen
import io.github.matguitarist.collecium.ui.SettingsScreen
import io.github.matguitarist.collecium.ui.Setup
import io.github.matguitarist.collecium.ui.SyncActions
import io.github.matguitarist.collecium.ui.SyncScreen
import io.github.matguitarist.collecium.ui.Tab
import io.github.matguitarist.collecium.ui.WishlistScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val catalog: CatalogModel by viewModels()
    private val backup: BackupModel by viewModels {
        viewModelFactory { initializer { BackupModel(application, testExtra("store") ?: "library.db") } }
    }
    private val library: LibraryModel by viewModels {
        viewModelFactory { initializer { LibraryModel(application, testExtra("store") ?: "library.db") } }
    }

    private val settings by lazy { AppSettings(applicationContext, testExtra("store") ?: "library.db") }
    private val sync by lazy { Sync.open(this, testExtra("store") ?: "library.db") }

    /** Google's page, while it's open. */
    private var asking: CompletableDeferred<Intent?>? = null
    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { asking?.complete(it.data) }

    private suspend fun show(page: PendingIntent): Intent? {
        val answer = CompletableDeferred<Intent?>().also { asking = it }
        consent.launch(IntentSenderRequest.Builder(page.intentSender).build())
        return answer.await()
    }

    /** With the Google account. Asked once: then Google answers by itself. */
    private fun signIn() {
        val google = sync.google ?: return
        lifecycleScope.launch { sync.keeper.useDrive { google.ask()?.let { google.isAllowed(show(it)) } ?: true } }
    }

    override fun onStart() {
        super.onStart()
        sync.keeper.setActive(true)
    }

    override fun onStop() {
        super.onStop()
        sync.keeper.setActive(false)
        // A test's store has nowhere to go.
        if (sync.keeper.state.value.isOn && testExtra("store") == null) SyncWorker.start(this)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val snapshot = testExtra("page")
        settings.accent
        val opened = openedFile()
        if (savedInstanceState == null) {
            prepareTest()
            opened?.let(library::open)
        }
        // What came may be new to the catalog here, and its covers aren't sent.
        lifecycleScope.launch { sync.keeper.arrivals.drop(1).collect { library.match() } }
        setContent {
            val accent by settings.accent.collectAsStateWithLifecycle()
            ColleciumTheme(accent) {
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    val isSetUp by catalog.isSetUp.collectAsStateWithLifecycle()
                    val info by catalog.info.collectAsStateWithLifecycle()
                    val syncNow by sync.keeper.state.collectAsStateWithLifecycle()
                    // The pages above the collection, the one on screen last: "scan", "item/<id>"…
                    var pages by rememberSaveable { mutableStateOf(listOfNotNull(snapshot?.takeIf { it in PAGES } ?: "import".takeIf { opened != null })) }
                    val saved = rememberSaveableStateHolder()
                    var searches by rememberSaveable { mutableStateOf(false) }
                    // The collection the main page goes to next.
                    var opensOn by rememberSaveable { mutableStateOf<CollectionType?>(null) }
                    val messages = remember { SnackbarHostState() }
                    val scope = rememberCoroutineScope()
                    /** What was just done, with Undo. The last one is the one that counts. */
                    fun say(text: Int, onUndo: () -> Unit) {
                        messages.currentSnackbarData?.dismiss()
                        scope.launch {
                            if (messages.showSnackbar(getString(text), getString(R.string.undo), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) onUndo()
                        }
                    }
                    fun lookUp(item: String) {
                        scope.launch {
                            val (answer, before) = library.books.lookUp(item, resources.configuration.locales[0].language)
                            if (before != null) return@launch say(answer.text) { library.putBack(before) }
                            messages.currentSnackbarData?.dismiss()
                            messages.showSnackbar(getString(answer.text))
                        }
                    }
                    fun buy(copy: String, completeness: Completeness?, paid: Money?) {
                        scope.launch { library.buy(copy, completeness, paid)?.let { before -> say(R.string.scan_bought) { library.putBack(before) } } }
                    }
                    fun sell(copy: String, price: Money?) {
                        scope.launch { library.sell(copy, price)?.let { before -> say(R.string.copy_sold) { library.putBack(before) } } }
                    }
                    fun keep(copy: String) {
                        scope.launch { library.keep(copy)?.let { before -> say(R.string.scan_bought) { library.putBack(before) } } }
                    }
                    fun back() {
                        library.closeImport()
                        pages = pages.dropLast(1)
                    }
                    // A new catalog may know the games the last one didn't.
                    LaunchedEffect(info?.built) { if (info != null) library.match() }
                    BackHandler(pages.isNotEmpty(), ::back)
                    val page = pages.lastOrNull().orEmpty()
                    val argument = page.substringAfter('/', "")
                    // A wide display has room for the covers and an item's page, side by side.
                    val showsPane = LocalConfiguration.current.screenWidthDp >= 840 && pages.size == 1 && page.substringBefore('/') == "item"
                    val itemPage: @Composable () -> Unit = {
                        val shelf by library.shelf.collectAsStateWithLifecycle()
                        // Without an id: the snapshot of the first copy.
                        val id = argument.ifEmpty { shelf?.firstOrNull { it.title == testExtra("title") }?.itemId ?: shelf?.firstOrNull()?.itemId }
                        if (id != null) key(id) {
                            ItemScreen(
                                library, id, ::back, ::buy, ::sell, ::keep, onFind = { pages = pages + "find/$id" }, onEditItem = { pages = pages + "hand/item/$id//" }, onLookUp = { lookUp(id) },
                                isPane = showsPane,
                            ) { copy -> pages = pages + "edit/$id/${copy.orEmpty()}" }
                        }
                    }
                    if (snapshot?.startsWith("setup") == true || (!isSetUp && snapshot == null)) {
                        Setup(catalog, library, startsAt = snapshot?.removePrefix("setup")?.toIntOrNull() ?: 0, onDone = { pages = emptyList(); catalog.finishSetup() })
                    } else when (if (showsPane) "" else page.substringBefore('/')) {
                        "catalog" -> CatalogScreen(catalog, step = null, onBack = ::back, onNext = {})
                        "import" -> ImportScreen(library, step = null, onBack = ::back, onDone = { library.closeImport(); opensOn = CollectionType.Games; pages = emptyList() })
                        "new" -> {
                            val shelf by library.shelf.collectAsStateWithLifecycle()
                            val started by library.started.collectAsStateWithLifecycle()
                            NewCollectionScreen(Started.all(started, shelf.orEmpty()), ::back) { type ->
                                library.start(setOf(type))
                                opensOn = type
                                // Games are found in the catalog: without one, it's the next thing to get.
                                pages = if (type == CollectionType.Games && info == null) listOf("catalog") else emptyList()
                            }
                        }
                        "item" -> itemPage()
                        "edit" -> {
                            val item = argument.substringBefore('/')
                            EditCopyScreen(library, item, argument.substringAfter('/').ifEmpty { null }, ::back) { copy ->
                                scope.launch {
                                    // The item's page goes with its last copy.
                                    pages = pages.dropLast(if (library.delete(item, copy)) 2 else 1)
                                    say(R.string.copy_deleted) { library.restore(copy) }
                                }
                            }
                        }
                        "scan" -> ScanScreen(
                            library, showsCamera = snapshot == null, onBack = ::back,
                            onItem = { pages = pages + "item/$it" }, onFind = { pages = pages + "search/${it.id}" },
                            onSearch = { searches = true; pages = emptyList() },
                        )
                        "search" -> {
                            val scans by library.scans.collectAsStateWithLifecycle()
                            val scan = scans.firstOrNull { it.id == argument }
                            if (scan != null) SearchScreen(library, R.string.choose_item, ::back, name = scan.title, isBox = true, startKind = scan.type,
                                onByHand = { title, kind -> pages = pages + "hand/scan/$argument/${kind.id}/$title" },
                                onPickOnline = { library.pick(it, scan.id); pages = pages.dropLast(1) },
                            ) { hit, platform ->
                                library.pick(hit, scan.id, platform)
                                pages = pages.dropLast(1)
                            }
                        }
                        "review" -> ReviewScreen(
                            library, CollectionType.entries.firstOrNull { it.name == argument }, ::back, onScan = { pages = pages + "search/${it.id}" }, onGame = { pages = pages + "find/${it.itemId}" },
                            onLeave = { game -> scope.launch { library.leave(game.itemId)?.let { before -> say(R.string.left) { library.putBack(before) } } } },
                        )
                        "find" -> {
                            val shelf by library.shelf.collectAsStateWithLifecycle()
                            val game = shelf?.firstOrNull { it.itemId == argument }
                            if (game != null) SearchScreen(library, R.string.choose_game, ::back, name = game.title, platform = game.platform) { hit, _ ->
                                val before = library.link(game.itemId, hit)
                                pages = pages.dropLast(1)
                                before?.let { say(R.string.linked) { library.putBack(it) } }
                            }
                        }
                        "wishlist" -> saved.SaveableStateProvider("wishlist") {
                            WishlistScreen(
                                library, onTab = { if (it == Tab.Scan) { library.startScanning(); pages = pages + "scan" } else pages = emptyList() },
                                onAdd = { pages = pages + "wish" }, onItem = { pages = pages + "item/$it" }, onBuy = ::buy,
                            )
                        }
                        "wish" -> SearchScreen(library, R.string.wish_by_title, ::back, onByHand = { title, kind -> pages = pages + "hand/wish//${kind.id}/$title" }, startKind = library.searchKind,
                            onPickOnline = { library.wish(it); pages = pages.dropLast(1) },
                        ) { hit, _ ->
                            library.wish(hit)
                            pages = pages.dropLast(1)
                        }
                        "hand" -> {
                            val (goal, id, kindId, title) = argument.split('/', limit = 4)
                            val kind = ItemKind.entries.firstOrNull { it.id == kindId } ?: ItemKind.Game
                            val scans by library.scans.collectAsStateWithLifecycle()
                            val scan = scans.firstOrNull { goal == "scan" && it.id == id }
                            val item by produceState<ItemDetail?>(null, id) { if (goal == "item") value = library.item(id) }
                            val first = when (goal) {
                                "item" -> item?.let { ItemEdit(it.title, it.kind, it.platform, it.cover, it.author, it.series) }
                                "scan" -> scan?.let { ItemEdit(title, kind, it.title?.let { name ->
                                    if (kind == ItemKind.Movie) MovieTitle.read(name)?.format else ProductTitle.guesses(name).firstOrNull()?.platform?.takeIf { kind != ItemKind.Book }
                                }?.catalogName, null) }
                                else -> ItemEdit(title, kind, null, null)
                            }
                            if (first != null) ByHandScreen(library, first, isNew = goal != "item", ::back, sample = testExtra("photo")?.let { Uri.fromFile(File(filesDir, it)) }) { edit ->
                                when (goal) {
                                    "item" -> { library.editItem(id, edit); pages = pages.dropLast(1) }
                                    // Past the search too.
                                    "scan" -> { library.chooseByHand(id, edit); pages = pages.dropLast(2) }
                                    "wish" -> { library.wishByHand(edit); pages = pages.dropLast(2) }
                                    else -> { val added = library.addByHand(edit); opensOn = edit.kind.type; pages = pages.dropLast(2) + "item/$added" }
                                }
                            }
                        }
                        "books" -> BooksScreen(library.books, ::back) { pages = pages + "item/$it" }
                        "settings" -> SettingsScreen(
                            settings, ::back, onBooks = { pages = pages + "books" }.takeIf { library.shelf.collectAsStateWithLifecycle().value.orEmpty().any { copy -> copy.kind == ItemKind.Book } }, onNew = { pages = pages + "new" }, onSync = { pages = pages + "sync" }, onBackup = { pages = pages + "backup" }, onImport = { pages = pages + "import" }, onCatalog = { pages = pages + "catalog" },
                        )
                        "sync" -> SyncScreen(
                            sampleSync() ?: syncNow, offersDrive = sync.google != null || testExtra("sync") != null,
                            SyncActions(
                                ::signIn, onCheck = { lifecycleScope.launch { sync.keeper.check(it) } }, onFinish = { lifecycleScope.launch { sync.keeper.finish(it) } },
                                sync.keeper::cancelSetup, sync.keeper::syncNow, sync.keeper::turnOff,
                            ), ::back,
                        )
                        "backup" -> BackupScreen(backup, syncNow.isOn, ::back, onRestored = library::match)
                        "add" -> SearchScreen(library, R.string.add_by_title, ::back, startsWith = argument, onByHand = { title, kind -> pages = pages + "hand/add//${kind.id}/$title" }, startKind = library.searchKind,
                            onPickOnline = { found -> val item = library.pick(found, scan = null); opensOn = found.type; pages = pages.dropLast(1) + listOfNotNull(item?.let { "item/$it" }) },
                        ) { hit, _ ->
                            val item = library.pick(hit, scan = null)
                            opensOn = CollectionType.Games
                            pages = pages.dropLast(1) + listOfNotNull(item?.let { "item/$it" })
                        }
                        // Back to the same place in the covers.
                        else -> Row {
                            // Side by side, each only keeps clear of the edge it touches.
                            val inner = WindowInsets.safeDrawing
                            Box(Modifier.weight(1f).then(if (showsPane) Modifier.consumeWindowInsets(inner.only(WindowInsetsSides.End)) else Modifier)) { saved.SaveableStateProvider("home") { HomeScreen(
                                catalog, library, sample = if (snapshot == "building") CatalogState.Reading(0.42f) else null,
                                onCatalog = { pages = listOf("catalog") }, onImport = { pages = listOf("import") },
                                onTab = { if (it == Tab.Scan) { library.startScanning(); pages = listOf("scan") } else pages = listOf("wishlist") },
                                onAdd = { pages = listOf("add/$it") }, onReview = { pages = listOf("review/${it.name}") }, onSettings = { pages = listOf("settings") },
                                onItem = { pages = listOf("item/$it") }, onBackup = { pages = listOf("backup") },
                                searchesAtOnce = searches, onSearchOpened = { searches = false },
                                onNew = { pages = listOf("new") }, onSyncTrouble = { pages = listOf("sync") }.takeIf { syncNow.status is SyncKeeper.Status.Stopped },
                                // To add, whatever the camera was last used for.
                                onScanInto = { library.setChecking(false); library.startScanning(); pages = listOf("scan") },
                                opensOn = opensOn, onOpened = { opensOn = null },
                            ) } }
                            if (showsPane) {
                                // From a search, the keyboard would cover it.
                                val focus = LocalFocusManager.current
                                LaunchedEffect(argument) { focus.clearFocus() }
                                VerticalDivider()
                                Box(Modifier.width(400.dp).consumeWindowInsets(inner.only(WindowInsetsSides.Start))) { itemPage() }
                                // Before the search's: the page opened last is the first to close.
                                BackHandler(onBack = ::back)
                            }
                        }
                    }
                    // Above the pages, so it stays when one closes. Clear of the bar at the bottom.
                    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = if (pages.isEmpty() || showsPane || page == "wishlist") 80.dp else 0.dp), Alignment.BottomCenter) {
                        SnackbarHost(messages)
                    }
                }
            }
        }
    }

    /** A .csv another app opened or shared with Collecium. Only from other apps: never a path into this one's files. */
    private fun openedFile(): Uri? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }

    /** What tools/snap-android.sh asks of a debug or test copy: a page, another store, a file to open, barcodes, light or dark. */
    private fun testExtra(name: String): String? = if (BuildConfig.BUILD_TYPE == "debug") intent.getStringExtra(name) else null

    /** A snapshot's: nothing is signed in to. */
    private fun sampleSync(): SyncKeeper.State? = when (testExtra("sync")) {
        "on" -> SyncKeeper.State(SyncKeeper.Status.UpToDate(Instant.now()), SyncKeeper.Place.Drive)
        "stopped" -> SyncKeeper.State(SyncKeeper.Status.Stopped(SyncProblem.SignedOut), SyncKeeper.Place.Drive)
        else -> null
    }

    private fun prepareTest() {
        // Android remembers this for the app: a normal launch goes back to the theme chosen.
        if (BuildConfig.BUILD_TYPE == "debug") getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (testExtra("night")) {
                "yes" -> UiModeManager.MODE_NIGHT_YES
                "no" -> UiModeManager.MODE_NIGHT_NO
                else -> settings.theme.value.mode
            }
        )
        testExtra("open")?.let { library.open(Uri.fromFile(File(filesDir, it)), importsAtOnce = testExtra("import") != null) }
        testExtra("check")?.let { library.setChecking(it == "yes") }
        testExtra("codes")?.split(',')?.forEach(if (testExtra("check") == "yes") library::check else library::scan)
        testExtra("picture")?.let { name ->
            lifecycleScope.launch(Dispatchers.IO) { Barcodes.read(BitmapFactory.decodeFile(File(filesDir, name).path)).forEach(library::scan) }
        }
        if (testExtra("build") != null) {
            catalog.takeAll(true)
            catalog.download()
        }
    }

    private companion object {
        val PAGES = setOf("catalog", "import", "item", "scan", "add", "backup", "wishlist", "review", "settings", "books", "new", "sync")
    }
}
