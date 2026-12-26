package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogHit
import io.github.matguitarist.collecium.data.FoundBook
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.scanning.ProductTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a search gave: [found] is null without a catalog, or when Open Library can't be reached. */
private sealed interface Results {
    val found: List<Any>?

    class Games(override val found: List<CatalogHit>?) : Results
    class Books(override val found: List<FoundBook>?) : Results
}

/**
 * Pick a game of the catalog by its title. The search starts from [startsWith], or from [name], as a shop or another app
 * wrote it. Games on [platform] come first. With [isBox], the platform is read from the name, and a game the catalog only
 * has on others is offered for it: [onPick] then gets that platform. [onByHand] gets what was typed. With [onPickBook], books
 * can be searched too, in Open Library; [isBook]: they are what's searched first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    model: LibraryModel, title: Int, onBack: () -> Unit, startsWith: String = "", name: String? = null, platform: String? = null, isBox: Boolean = false,
    onByHand: ((String, ItemKind) -> Unit)? = null, isBook: Boolean = false, onPickBook: (suspend (FoundBook) -> Unit)? = null, onPick: suspend (CatalogHit, String?) -> Unit,
) {
    val text = rememberTextFieldState()
    var isStarted by rememberSaveable { mutableStateOf(false) }
    var showsBooks by rememberSaveable { mutableStateOf(isBook) }
    var isPicking by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        focus.requestFocus()
        if (!isStarted) text.setTextAndPlaceCursorAtEnd(name?.let { if (isBook) it else model.startOfSearch(it) } ?: startsWith)
        isStarted = true
    }
    val typed = text.text.toString()
    val language = LocalConfiguration.current.locales[0].language
    val latest by produceState<Results?>(null, typed, showsBooks) {
        // The catalog is on the phone. Open Library is asked once the typing stops.
        delay(if (showsBooks) 600 else 150)
        value = when {
            typed.isBlank() -> null
            showsBooks -> if (typed.trim().length < 3) null else Results.Books(model.searchBooks(typed.trim(), language))
            else -> Results.Games(model.search(typed))
        }
    }
    val results = latest?.takeIf { it is Results.Books == showsBooks }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(title)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            OutlinedTextField(
                text, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).testTag("title"),
                label = { Text(stringResource(R.string.game_title)) }, lineLimits = TextFieldLineLimits.SingleLine,
            )
            if (onPickBook != null && !isBox) FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                for (books in listOf(false, true)) FilterChip(
                    showsBooks == books, { showsBooks = books; model.searchesBooks = books }, { Text(stringResource(if (books) R.string.type_books else R.string.kind_games)) },
                    Modifier.testTag(if (books) "books" else "games"),
                )
            }
            // The box's platform, which the catalog may not have the game for yet.
            val boxed = remember(name) { if (isBox && !isBook) name?.let(ProductTitle::guesses)?.firstOrNull()?.platform?.catalogName else null }
            val hits = (results as? Results.Games)?.found?.sortedByDescending { it.platform == platform }.orEmpty()
            val books = (results as? Results.Books)?.found.orEmpty()
            val count = hits.size + books.size
            val says = when {
                results == null -> if (showsBooks && typed.trim().length >= 3) stringResource(R.string.scan_waiting) else null
                results.found == null -> stringResource(if (showsBooks) R.string.books_offline else R.string.search_needs_catalog)
                count == 0 -> stringResource(if (showsBooks) R.string.no_books else R.string.no_results)
                else -> pluralStringResource(if (showsBooks) R.plurals.books else R.plurals.games, count, count)
            }
            // Read aloud as it changes.
            if (says != null) Text(
                says, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = if (count > 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            fun pick(hit: CatalogHit, forPlatform: String?) {
                if (isPicking) return
                isPicking = true
                scope.launch { onPick(hit, forPlatform) }
            }
            fun pick(book: FoundBook) {
                if (isPicking || onPickBook == null) return
                isPicking = true
                scope.launch { onPickBook(book) }
            }
            val offer = boxed?.let { CatalogHit.toOffer(hits, typed, it) }
            LazyColumn(Modifier.testTag("hits")) {
                if (offer != null) item("offer") {
                    Hit(offer.title, boxed, platformLabel(boxed), stringResource(R.string.not_in_catalog_yet)) { pick(offer, boxed) }
                }
                items(hits, key = { it.id }) { hit ->
                    Hit(hit.title, hit.platform, platformLabel(hit.platform), hit.year?.toString()) { pick(hit, null) }
                }
                items(books) { book -> Hit(book.title, BOOK_TILE, book.author, book.publisher, book.year?.toString()) { pick(book) } }
                // Right under the field when nothing was found, else after the games.
                if (onByHand != null && results != null) item("by-hand") {
                    TextButton({ onByHand(typed.trim(), if (showsBooks) ItemKind.Book else ItemKind.Game) }, Modifier.padding(horizontal = 4.dp).testTag("by-hand")) {
                        Text(stringResource(R.string.add_by_hand, typed.trim()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Hit(title: String, tile: String, vararg details: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        PlatformTile(tile)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                details.filterNotNull().joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
