package io.github.matguitarist.collecium

import android.app.UiModeManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.ui.CatalogScreen
import io.github.matguitarist.collecium.ui.ColleciumTheme
import io.github.matguitarist.collecium.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private val catalog: CatalogModel by viewModels()

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val page = if (BuildConfig.DEBUG) snapshotPage() else null
        if (BuildConfig.DEBUG && savedInstanceState == null) intent.getStringExtra("build")?.let { names ->
            catalog.choose(names.split(',').map(Platform::valueOf).toSet())
            catalog.download()
        }
        setContent {
            ColleciumTheme {
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    val isSetUp by catalog.isSetUp.collectAsStateWithLifecycle()
                    var showsCatalog by rememberSaveable { mutableStateOf(page == "catalog") }
                    BackHandler(showsCatalog) { showsCatalog = false }
                    when {
                        page == "setup" || (!isSetUp && page == null) -> CatalogScreen(catalog, onBack = null, onDone = catalog::finishSetup)
                        showsCatalog -> CatalogScreen(catalog, onBack = { showsCatalog = false }, onDone = {})
                        else -> HomeScreen(catalog, onCatalog = { showsCatalog = true })
                    }
                }
            }
        }
    }

    /** tools/snap-android.sh opens a page by name, in light or dark for this copy alone. */
    private fun snapshotPage(): String? {
        intent.getStringExtra("night")?.let {
            getSystemService(UiModeManager::class.java)
                .setApplicationNightMode(if (it == "yes") UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO)
        }
        return intent.getStringExtra("page")
    }
}
