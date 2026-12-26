package io.github.matguitarist.collecium

import android.app.UiModeManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.matguitarist.androidlib.barcode.Barcodes
import io.github.matguitarist.collecium.backup.BackupModel
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.ui.BackupScreen
import io.github.matguitarist.collecium.ui.CatalogScreen
import io.github.matguitarist.collecium.ui.ColleciumTheme
import io.github.matguitarist.collecium.ui.EditCopyScreen
import io.github.matguitarist.collecium.ui.HomeScreen
import io.github.matguitarist.collecium.ui.ImportScreen
import io.github.matguitarist.collecium.ui.ItemScreen
import io.github.matguitarist.collecium.ui.ScanScreen
import io.github.matguitarist.collecium.ui.SearchScreen
import io.github.matguitarist.collecium.ui.Setup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val catalog: CatalogModel by viewModels()
    private val backup: BackupModel by viewModels {
        viewModelFactory { initializer { BackupModel(application, testExtra("store") ?: "library.db") } }
    }
    private val library: LibraryModel by viewModels {
        viewModelFactory { initializer { LibraryModel(application, testExtra("store") ?: "library.db") } }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val snapshot = testExtra("page")
        if (savedInstanceState == null) prepareTest()
        setContent {
            ColleciumTheme {
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    val isSetUp by catalog.isSetUp.collectAsStateWithLifecycle()
                    val info by catalog.info.collectAsStateWithLifecycle()
                    // The pages above the collection, the one on screen last: "scan", "item/<id>"…
                    var pages by rememberSaveable { mutableStateOf(if (snapshot in PAGES) listOf(snapshot!!) else emptyList()) }
                    val saved = rememberSaveableStateHolder()
                    var searches by rememberSaveable { mutableStateOf(false) }
                    val messages = remember { SnackbarHostState() }
                    val scope = rememberCoroutineScope()
                    val deleted = stringResource(R.string.copy_deleted)
                    val undo = stringResource(R.string.undo)
                    fun back() {
                        library.closeImport()
                        pages = pages.dropLast(1)
                    }
                    // A new catalog may know the games the last one didn't.
                    LaunchedEffect(info?.built) { if (info != null) library.match() }
                    BackHandler(pages.isNotEmpty(), ::back)
                    val page = pages.lastOrNull().orEmpty()
                    val argument = page.substringAfter('/', "")
                    if (snapshot?.startsWith("setup") == true || (!isSetUp && snapshot == null)) {
                        Setup(catalog, library, startsAt = snapshot?.removePrefix("setup")?.toIntOrNull() ?: 0, onDone = catalog::finishSetup)
                    } else when (page.substringBefore('/')) {
                        "catalog" -> CatalogScreen(catalog, step = null, onBack = ::back, onNext = {})
                        "import" -> ImportScreen(library, step = null, onBack = ::back, onDone = ::back)
                        "item" -> {
                            val shelf by library.shelf.collectAsStateWithLifecycle()
                            // Without an id: the snapshot of the first copy.
                            val id = argument.ifEmpty { shelf?.firstOrNull { it.title == testExtra("title") }?.itemId ?: shelf?.firstOrNull()?.itemId }
                            if (id != null) ItemScreen(library, id, ::back) { copy -> pages = pages + "edit/$id/${copy.orEmpty()}" }
                        }
                        "edit" -> {
                            val item = argument.substringBefore('/')
                            EditCopyScreen(library, item, argument.substringAfter('/').ifEmpty { null }, ::back) { copy ->
                                scope.launch {
                                    // The item's page goes with its last copy.
                                    pages = pages.dropLast(if (library.delete(item, copy)) 2 else 1)
                                    if (messages.showSnackbar(deleted, undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) library.restore(copy)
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
                            SearchScreen(library, scans.firstOrNull { it.id == argument }, ::back) { item ->
                                pages = if (item == null) pages.dropLast(1) else pages.dropLast(1) + "item/$item"
                            }
                        }
                        "backup" -> BackupScreen(backup, ::back, onRestored = library::match)
                        "add" -> SearchScreen(library, null, ::back, startsWith = argument) { item ->
                            pages = pages.dropLast(1) + listOfNotNull(item?.let { "item/$it" })
                        }
                        // Back to the same place in the covers.
                        else -> saved.SaveableStateProvider("home") {
                            HomeScreen(
                                catalog, library, sample = if (snapshot == "building") CatalogState.Reading(0.42f) else null,
                                onCatalog = { pages = listOf("catalog") }, onImport = { pages = listOf("import") },
                                onScan = { library.startScanning(); pages = listOf("scan") }, onAdd = { pages = listOf("add/$it") },
                                onItem = { pages = listOf("item/$it") }, onBackup = { pages = listOf("backup") },
                                searchesAtOnce = searches, onSearchOpened = { searches = false },
                            )
                        }
                    }
                    // Above the pages, so it stays when one closes. Clear of the Scan button.
                    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = if (pages.isEmpty()) 80.dp else 0.dp), Alignment.BottomCenter) {
                        SnackbarHost(messages)
                    }
                }
            }
        }
    }

    /** What tools/snap-android.sh asks of a debug or test copy: a page, another store, a file to open, barcodes, light or dark. */
    private fun testExtra(name: String): String? = if (BuildConfig.BUILD_TYPE == "debug") intent.getStringExtra(name) else null

    private fun prepareTest() {
        // Android remembers this for the app: a normal launch follows the phone again.
        if (BuildConfig.BUILD_TYPE == "debug") getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (testExtra("night")) {
                "yes" -> UiModeManager.MODE_NIGHT_YES
                "no" -> UiModeManager.MODE_NIGHT_NO
                else -> UiModeManager.MODE_NIGHT_AUTO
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
        val PAGES = setOf("catalog", "import", "item", "scan", "search", "backup")
    }
}
