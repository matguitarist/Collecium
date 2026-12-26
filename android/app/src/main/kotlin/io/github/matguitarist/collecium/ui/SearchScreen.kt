package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.data.Found
import io.github.matguitarist.collecium.data.FoundBook
import io.github.matguitarist.collecium.data.FoundMovie
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.movies.MovieTitle
import io.github.matguitarist.collecium.scanning.ProductTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a search for one [kind] gave. Both are null without a catalog, or when the service can't be reached. */
private class Results(val kind: ItemKind, val games: List<CatalogHit>? = null, val online: List<Found>? = null) {
    val count: Int? get() = (games ?: online)?.size
}

/**
 * Pick a game of the catalog by its title. The search starts from [startsWith], or from [name], as a shop or another app
 * wrote it. Games on [platform] come first. With [isBox], the platform is read from the name, and a game the catalog only
 * has on others is offered for it: [onPick] then gets that platform. [onByHand] gets what was typed. With [onPickOnline], books
 * and movies can be searched too, in Open Library and Wikipedia; [startKind] is what's searched first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    model: LibraryModel, title: Int, onBack: () -> Unit, startsWith: String = "", name: String? = null, platform: String? = null, isBox: Boolean = false,
    onByHand: ((String, ItemKind) -> Unit)? = null, startKind: ItemKind = ItemKind.Game, onPickOnline: (suspend (Found) -> Unit)? = null, onPick: suspend (CatalogHit, String?) -> Unit,
) {
    val text = rememberTextFieldState()
    var isStarted by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(startKind) }
    // The box says it, else the last one picked is the best guess.
    var format by rememberSaveable { mutableStateOf(name?.let(MovieTitle::read)?.format ?: model.movieFormat) }
    var isPicking by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        focus.requestFocus()
        if (!isStarted) text.setTextAndPlaceCursorAtEnd(name?.let {
            when (startKind) {
                ItemKind.Book -> it
                ItemKind.Movie -> MovieTitle.read(it)?.titles?.firstOrNull() ?: it
                else -> model.startOfSearch(it)
            }
        } ?: startsWith)
        isStarted = true
    }
    val typed = text.text.toString()
    val language = LocalConfiguration.current.locales[0].language
    val isOnline = kind != ItemKind.Game
    // A movie's title can be two letters: Up, It.
    val isEnough = typed.trim().length >= if (kind == ItemKind.Movie) 2 else 3
    val latest by produceState<Results?>(null, typed, kind) {
        // The catalog is on the phone. The others are asked once the typing stops.
        delay(if (isOnline) 600 else 150)
        value = when {
            typed.isBlank() -> null
            isOnline -> if (isEnough) Results(kind, online = model.searchOnline(kind, typed.trim(), language)) else null
            else -> Results(kind, games = model.search(typed))
        }
    }
    val results = latest?.takeIf { it.kind == kind }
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
            // A box nobody knows could hold anything.
            if (onPickOnline != null && (!isBox || name == null)) Chips {
                for (each in listOf(ItemKind.Game, ItemKind.Book, ItemKind.Movie)) FilterChip(
                    kind == each, { kind = each; model.searchKind = each }, { Text(stringResource(each.many)) }, Modifier.testTag("kind-${each.id}"),
                )
            }
            // On one line: the keyboard leaves little room for what's found.
            if (kind == ItemKind.Movie) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                for (each in Platform.formats) FilterChip(
                    format == each, { format = each; model.movieFormat = each }, { Text(each.label) }, Modifier.testTag("format-${each.name}"),
                )
            }
            // The box's platform, which the catalog may not have the game for yet.
            val boxed = remember(name) { if (isBox && startKind == ItemKind.Game) name?.let(ProductTitle::guesses)?.firstOrNull()?.platform?.catalogName else null }
            val hits = results?.games?.sortedByDescending { it.platform == platform }.orEmpty()
            val count = results?.count
            val says = when {
                results == null -> if (isOnline && isEnough) stringResource(R.string.scan_waiting) else null
                count == null -> stringResource(kind.pick(R.string.search_needs_catalog, R.string.books_offline, R.string.movies_offline))
                count == 0 -> stringResource(kind.pick(R.string.no_results, R.string.no_books, R.string.no_movies))
                else -> pluralStringResource(kind.pick(R.plurals.games, R.plurals.books, R.plurals.movies), count, count)
            }
            // Read aloud as it changes.
            if (says != null) Text(
                says, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = if ((count ?: 0) > 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            fun pick(hit: CatalogHit, forPlatform: String?) {
                if (isPicking) return
                isPicking = true
                scope.launch { onPick(hit, forPlatform) }
            }
            fun pick(found: Found) {
                if (isPicking || onPickOnline == null) return
                isPicking = true
                scope.launch { onPickOnline(found) }
            }
            val offer = boxed?.let { CatalogHit.toOffer(hits, typed, it) }
            LazyColumn(Modifier.testTag("hits")) {
                if (offer != null) item("offer") {
                    Hit(offer.title, boxed, platformLabel(boxed), stringResource(R.string.not_in_catalog_yet)) { pick(offer, boxed) }
                }
                items(hits, key = { it.id }) { hit ->
                    Hit(hit.title, hit.platform, platformLabel(hit.platform), hit.year?.toString()) { pick(hit, null) }
                }
                items(results?.online.orEmpty()) { found ->
                    when (found) {
                        is FoundBook -> Hit(found.title, BOOK_TILE, found.author, found.publisher, found.year?.toString()) { pick(found) }
                        is FoundMovie -> Hit(found.title, format.catalogName, found.director, found.year?.toString()) { pick(found.copy(format = format)) }
                    }
                }
                // Right under the field when nothing was found, else after the games.
                if (onByHand != null && results != null) item("by-hand") {
                    TextButton({ onByHand(typed.trim(), kind) }, Modifier.padding(horizontal = 4.dp).testTag("by-hand")) {
                        Text(stringResource(R.string.add_by_hand, typed.trim()))
                    }
                }
            }
        }
    }
}

private fun ItemKind.pick(game: Int, book: Int, movie: Int): Int = when (this) {
    ItemKind.Book -> book
    ItemKind.Movie -> movie
    else -> game
}

@Composable
private fun Chips(content: @Composable FlowRowScope.() -> Unit) = FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), content = content)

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
