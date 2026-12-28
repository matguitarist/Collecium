package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.books.BookLookups
import kotlinx.coroutines.launch

/** Looks every book up again, and lists the ones still without a description. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BooksScreen(books: BookLookups, onBack: () -> Unit, onItem: (String) -> Unit) {
    val now by books.all.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.books_title)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        val all = now ?: return@Scaffold
        LazyColumn(Modifier.testTag("books"), contentPadding = padding) {
            item("all") { AllCard(all, onStart = { scope.launch { books.startAll() } }, onStop = { scope.launch { books.stopAll() } }) }
            if (all.details.without.isNotEmpty()) {
                item("without") { SettingsHeading(R.string.books_without) }
                items(all.details.without, key = { it.id }) { book ->
                    SettingsRow(book.title, if (book.canBeFound) book.author else stringResource(R.string.books_cant), "book") { onItem(book.id) }
                }
            }
        }
    }
}

@Composable
private fun AllCard(all: BookLookups.All, onStart: () -> Unit, onStop: () -> Unit) {
    val details = all.details
    Surface(Modifier.fillMaxWidth().padding(16.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            if (all.isAsked) {
                val done = details.findable - details.left
                Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.books_running), style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator({ done / details.findable.coerceAtLeast(1).toFloat() }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.books_progress, done, details.findable), style = MaterialTheme.typography.bodyLarge)
                }
                Muted(if (all.isRunning) R.string.catalog_leave else R.string.books_waiting)
                OutlinedButton(onStop, Modifier.testTag("stop")) { Text(stringResource(R.string.books_stop)) }
            } else {
                Text(stringResource(R.string.books_have, details.all - details.without.size, details.all), style = MaterialTheme.typography.titleMedium)
                Muted(R.string.books_body)
                Button(onStart, Modifier.testTag("start"), enabled = details.findable > 0) { Text(stringResource(R.string.books_all)) }
            }
        }
    }
}

@Composable
private fun Muted(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
