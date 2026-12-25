package io.github.matguitarist.collecium

import android.app.UiModeManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.ui.CatalogScreen
import io.github.matguitarist.collecium.ui.ColleciumTheme
import io.github.matguitarist.collecium.ui.HomeScreen
import io.github.matguitarist.collecium.ui.ImportScreen
import io.github.matguitarist.collecium.ui.Setup
import java.io.File

private enum class Page { Home, Catalog, Import }

class MainActivity : ComponentActivity() {
    private val catalog: CatalogModel by viewModels()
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
                    var page by rememberSaveable {
                        mutableStateOf(Page.entries.firstOrNull { it.name.equals(snapshot, ignoreCase = true) } ?: Page.Home)
                    }
                    // A new catalog may know the games the last one didn't.
                    LaunchedEffect(info?.built) { if (info != null) library.match() }
                    BackHandler(page != Page.Home) { library.closeImport(); page = Page.Home }
                    when {
                        snapshot?.startsWith("setup") == true || (!isSetUp && snapshot == null) ->
                            Setup(catalog, library, startsAt = snapshot?.removePrefix("setup")?.toIntOrNull() ?: 0, onDone = catalog::finishSetup)
                        page == Page.Catalog -> CatalogScreen(catalog, step = null, onBack = { page = Page.Home }, onNext = {})
                        page == Page.Import -> ImportScreen(library, step = null, onBack = { page = Page.Home }, onDone = { page = Page.Home })
                        else -> HomeScreen(
                            catalog, library, sample = if (snapshot == "building") CatalogState.Reading(0.42f) else null,
                            onCatalog = { page = Page.Catalog }, onImport = { page = Page.Import },
                        )
                    }
                }
            }
        }
    }

    /** What tools/snap-android.sh asks of a debug or test copy: a page, another store, a file to open, light or dark. */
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
        if (testExtra("build") != null) {
            catalog.takeAll(true)
            catalog.download()
        }
    }
}
