package io.github.matguitarist.collecium.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Region
import io.github.matguitarist.collecium.data.ScanState
import io.github.matguitarist.collecium.data.ShelfCopy
import io.github.matguitarist.collecium.data.ShelfSearch
import io.github.matguitarist.collecium.data.ShelfSort

/** The collection as covers, with a tile per platform to filter it. [sample] stands in for the catalog's state in snapshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    catalog: CatalogModel, library: LibraryModel, sample: CatalogState?, onCatalog: () -> Unit, onImport: () -> Unit,
    onTab: (Tab) -> Unit, onAdd: (String) -> Unit, onBackup: () -> Unit, onReview: () -> Unit, onSettings: () -> Unit, onItem: (String) -> Unit,
    /** Opens on the search, once: from a check, for a box whose barcode isn't known. */
    searchesAtOnce: Boolean, onSearchOpened: () -> Unit,
) {
    val realState by catalog.state.collectAsStateWithLifecycle()
    val state = sample ?: realState
    val info by catalog.info.collectAsStateWithLifecycle()
    val scans by library.scans.collectAsStateWithLifecycle()
    val shelf by library.shelf.collectAsStateWithLifecycle()
    // Read when the page opens: a backup runs once a day.
    val backupFailed = remember { library.hasBackupFailed }
    val sort by library.sort.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var only by rememberSaveable { mutableStateOf(ShelfFilter()) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var isSorting by rememberSaveable { mutableStateOf(false) }
    val text = rememberTextFieldState()
    val typed = text.text.toString().trim()
    val grid = rememberLazyGridState()
    fun closeSearch() {
        text.clearText()
        isSearching = false
    }
    LaunchedEffect(searchesAtOnce) {
        if (!searchesAtOnce) return@LaunchedEffect
        text.clearText()
        isSearching = true
        onSearchOpened()
    }
    BackHandler(isSearching, ::closeSearch)
    Scaffold(
        topBar = {
            if (isSearching) SearchBar(text, ::closeSearch)
            else TopAppBar(title = { Text(stringResource(R.string.collection)) }, actions = {
                if (!shelf.isNullOrEmpty()) {
                    IconButton({ isSearching = true }, Modifier.testTag("search")) { Icon(Icons.Rounded.Search, stringResource(R.string.search_collection)) }
                    IconButton({ isSorting = true }, Modifier.testTag("sort")) {
                        BadgedBox({ if (only.isOn) Badge() }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(if (only.isOn) R.string.sort_filter_on else R.string.sort_filter))
                        }
                    }
                }
                More(onSettings) { onAdd("") }
            })
        },
        bottomBar = { if (!isSearching) Tabs(Tab.Collection, onTab) },
    ) { padding ->
        val copies = shelf ?: return@Scaffold
        val status: @Composable () -> Unit = {
            CatalogStatus(state, info.takeIf { copies.isEmpty() }, catalog::cancel, onRetry = onCatalog)
        }
        val owned = copies.filter { it.status == CopyStatus.Owned }
        if (owned.isEmpty() && !isSearching) {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp).fillMaxSize()) {
                status()
                Empty(Modifier.weight(1f).fillMaxWidth(), onCatalog, onImport, onBackup)
            }
            return@Scaffold
        }
        val platforms = owned.groupingBy { it.tile.orEmpty() }.eachCount().entries.sortedByDescending { it.value }
        // A filter whose last copy is gone shows everything.
        val current = filter?.takeIf { platforms.any { entry -> entry.key == it } }
        val search = remember(copies) { ShelfSearch(copies) }
        // A search looks everywhere, the wishlist too, whatever is filtered.
        val shown = remember(copies, typed, current, only, sort) {
            sort.of(
                if (typed.isNotEmpty()) search.find(typed)
                else when (current) {
                    null -> owned
                    else -> owned.filter { it.tile.orEmpty() == current }
                }.filter { (only.kinds.isEmpty() || it.kind in only.kinds) && (only.completeness.isEmpty() || it.completeness in only.completeness) }
            )
        }
        var last by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(typed, current, only, sort) {
            // Not when coming back from an item: it's the same list, at the same place.
            val now = "$typed|$current|$only|$sort"
            if (last.isNotEmpty() && last != now) grid.scrollToItem(0)
            last = now
        }
        if (isSorting) SortSheet(
            sort, library::sortBy, only, { only = it }, copies.map { it.kind }.toSet(), copies.mapNotNull { it.completeness }.toSet(), onClose = { isSorting = false },
        )
        val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            GridCells.Adaptive(92.dp), Modifier.consumeWindowInsets(padding).imePadding().testTag("covers"), grid,
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (typed.isEmpty()) item("filters", span = whole) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    item("all") {
                        FilterTile(stringResource(R.string.filter_all), owned.size, current == null, { filter = null }) {
                            Icon(Icons.Rounded.Apps, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(platforms, key = { it.key }) { (platform, count) ->
                        val name = when (platform) {
                            "" -> stringResource(R.string.without_platform)
                            BOOK_TILE -> stringResource(R.string.type_books)
                            else -> platformLabel(platform)
                        }
                        FilterTile(name, count, current == platform, { filter = platform }) { PlatformTile(platform) }
                    }
                }
            }
            // Games are only missing once there's a whole catalog to look in.
            val games = if (info != null && state == CatalogState.Idle) copies.toReview().size else 0
            val toReview = games + scans.count { it.state == ScanState.Review }
            if (toReview > 0 && !isSearching) item("review", span = whole) {
                Surface(onReview, Modifier.testTag("review"), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(pluralStringResource(R.plurals.to_review, toReview, toReview), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (backupFailed && !isSearching) item("backup", span = whole) {
                Surface(onBackup, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                    Text(stringResource(R.string.backup_trouble), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (state != CatalogState.Idle) item("status", span = whole) { status() }
            if (shown.isEmpty()) item("none", span = whole) {
                if (typed.isNotEmpty()) Nothing(stringResource(R.string.no_match, typed), R.string.add_it) { onAdd(typed) }
                else Nothing(stringResource(R.string.no_filter_match), R.string.clear_filters) { only = ShelfFilter() }
            }
            items(shown, key = { it.id }) { CoverCell(it, line(it, sort, typed.isNotEmpty()), library.covers) { onItem(it.itemId) } }
        }
    }
}

/** Under a title: what the covers are sorted by, else the platform. A search says what's only wanted. */
@Composable
private fun line(copy: ShelfCopy, sort: ShelfSort, isSearch: Boolean): String? {
    val language = LocalConfiguration.current.locales[0]
    if (isSearch && copy.status == CopyStatus.Wanted) return stringResource(R.string.wishlist)
    return when (sort) {
        ShelfSort.Title -> null
        ShelfSort.Added -> copy.addedOn?.let { Region.format(it, language) }
        ShelfSort.Value -> copy.value?.let { Region.format(it, language) }
        ShelfSort.Paid -> copy.paid?.let { Region.format(it, language) }
    } ?: copy.origin
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(text: TextFieldState, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    // Not again when coming back from an item: the keyboard would cover what was found.
    var wasFocused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!wasFocused) focus.requestFocus()
        wasFocused = true
    }
    TopAppBar(
        title = {
            TextField(
                text, Modifier.fillMaxWidth().focusRequester(focus).testTag("query"), lineLimits = TextFieldLineLimits.SingleLine,
                placeholder = { Text(stringResource(R.string.search_collection), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        },
        navigationIcon = { IconButton(onClose, Modifier.testTag("close-search")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        actions = { if (text.text.isNotEmpty()) IconButton({ text.clearText() }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) } },
    )
}

@Composable
private fun Nothing(text: String, action: Int, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
        Button(onAction, Modifier.testTag("none-action")) { Text(stringResource(action)) }
    }
}

@Composable
private fun More(onSettings: () -> Unit, onAdd: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }, Modifier.testTag("more")) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(isOpen, { isOpen = false }) {
        DropdownMenuItem({ Text(stringResource(R.string.add_by_title)) }, { isOpen = false; onAdd() })
        DropdownMenuItem({ Text(stringResource(R.string.settings)) }, { isOpen = false; onSettings() }, Modifier.testTag("to-settings"))
    }
}

@Composable
private fun Empty(modifier: Modifier, onCatalog: () -> Unit, onImport: () -> Unit, onBackup: () -> Unit) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Button(onImport, Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.import_title)) }
        OutlinedButton(onBackup, Modifier.padding(top = 4.dp).testTag("restore")) { Text(stringResource(R.string.restore_file)) }
        OutlinedButton(onCatalog, Modifier.padding(top = 4.dp).testTag("catalog")) { Text(stringResource(R.string.catalog_title)) }
    }
}

@Composable
private fun FilterTile(name: String, count: Int, isChosen: Boolean, onClick: () -> Unit, tile: @Composable () -> Unit) {
    val words = pluralStringResource(R.plurals.filter_copies, count, name, count)
    Surface(
        isChosen, onClick, Modifier.semantics { contentDescription = words },
        shape = MaterialTheme.shapes.medium,
        color = if (isChosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
        border = if (isChosen) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(
            Modifier.widthIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp).clearAndSetSemantics {},
            Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
        ) {
            tile()
            Text(NumberFormat.getIntegerInstance(LocalLocale.current.platformLocale).format(count), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The covers keep their shapes and stand on one line, like boxes on a shelf. */
@Composable
private fun CoverCell(copy: ShelfCopy, line: String?, covers: Covers, onClick: () -> Unit) {
    Column(Modifier.clickable(role = Role.Button, onClick = onClick), Arrangement.spacedBy(2.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1 / 1.5f).padding(bottom = 6.dp), Alignment.BottomCenter) {
            val pixels = with(LocalDensity.current) { maxWidth.roundToPx() }
            val name = copy.cover
            val image by produceState(name?.let { covers.cached(it, pixels) }, name) {
                if (value == null && name != null) value = covers.load(name, pixels)
            }
            val picture = image
            if (picture == null) {
                PlainCover(copy)
            } else {
                val ratio = picture.width.toFloat() / picture.height
                val width = minOf(maxWidth, maxHeight * ratio)
                Image(picture, null, Modifier.width(width).aspectRatio(ratio).clip(RoundedCornerShape(4.dp)))
            }
        }
        Text(copy.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        line?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** For a console, or a game with no cover: its platform's tile. The title is right below. */
@Composable
private fun PlainCover(copy: ShelfCopy) {
    Surface(Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(4.dp), MaterialTheme.colorScheme.surfaceContainerHighest) {
        Box(contentAlignment = Alignment.Center) { PlatformTile(copy.tile, size = 48.dp) }
    }
}
