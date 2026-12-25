package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogModel

/** The collection. Empty until the first item can be added (S-002). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(model: CatalogModel, onCatalog: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val info by model.info.collectAsStateWithLifecycle()
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.collection)) }) }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp).fillMaxSize()) {
            CatalogStatus(state, info, model::cancel, onRetry = onCatalog)
            Column(Modifier.weight(1f).align(Alignment.CenterHorizontally), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onCatalog, Modifier.padding(top = 16.dp).testTag("catalog")) {
                    Text(stringResource(R.string.catalog_title))
                }
            }
        }
    }
}
