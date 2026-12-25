package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogHit
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Scan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a search gave. [hits] is null without a catalog. */
private class Results(val hits: List<CatalogHit>?)

/** Pick a game of the catalog by its title: for [scan] when it has one, else to add it. [onPicked] gets the item added. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(model: LibraryModel, scan: Scan?, onBack: () -> Unit, onPicked: (String?) -> Unit) {
    val text = rememberTextFieldState()
    var isStarted by rememberSaveable { mutableStateOf(false) }
    var isPicking by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        focus.requestFocus()
        val name = scan?.title
        if (!isStarted && name != null) text.setTextAndPlaceCursorAtEnd(model.startOfSearch(name))
        isStarted = true
    }
    val typed = text.text.toString()
    val results by produceState<Results?>(null, typed) {
        delay(150)
        value = if (typed.isBlank()) null else Results(model.search(typed))
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(if (scan == null) R.string.add_by_title else R.string.choose_game)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            OutlinedTextField(
                text, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).testTag("title"),
                label = { Text(stringResource(R.string.game_title)) }, lineLimits = TextFieldLineLimits.SingleLine,
            )
            val hits = results?.hits
            if (results != null && hits.isNullOrEmpty()) Text(
                stringResource(if (hits == null) R.string.search_needs_catalog else R.string.no_results),
                Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.testTag("hits")) {
                items(hits.orEmpty(), key = { it.id }) { hit ->
                    Hit(hit) {
                        if (!isPicking) {
                            isPicking = true
                            scope.launch { onPicked(model.pick(hit, scan?.id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hit(hit: CatalogHit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        PlatformTile(hit.platform)
        Column(Modifier.weight(1f)) {
            Text(hit.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(platformLabel(hit.platform), hit.year?.toString()).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
