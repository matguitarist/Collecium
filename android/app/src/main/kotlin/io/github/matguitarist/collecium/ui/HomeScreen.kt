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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab as PageTab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.CollectionType
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Region
import io.github.matguitarist.collecium.data.ScanState
import io.github.matguitarist.collecium.data.ShelfCopy
import io.github.matguitarist.collecium.data.ShelfSearch
import io.github.matguitarist.collecium.data.ShelfSort
import io.github.matguitarist.collecium.data.Started
import io.github.matguitarist.collecium.data.isSealed
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** A page per collection, side by side: a tab or a swipe goes from one to the other. [sample] stands in for the catalog's state in snapshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    catalog: CatalogModel, library: LibraryModel, sample: CatalogState?, onCatalog: () -> Unit, onImport: () -> Unit,
    onTab: (Tab) -> Unit, onAdd: (String) -> Unit, onBackup: () -> Unit, onReview: (CollectionType) -> Unit, onSettings: () -> Unit, onItem: (String) -> Unit,
    onNew: () -> Unit, onScanInto: () -> Unit,
    /** Null while sync is off, or does its work. */
    onSyncTrouble: (() -> Unit)?,
    /** Opens on the search, once: from a check, for a box whose barcode isn't known. */
    searchesAtOnce: Boolean, onSearchOpened: () -> Unit,
    /** Goes to this collection, once: it was just started, or something was added to it. */
    opensOn: CollectionType?, onOpened: () -> Unit,
) {
    val realState by catalog.state.collectAsStateWithLifecycle()
    val state = sample ?: realState
    val info by catalog.info.collectAsStateWithLifecycle()
    val scans by library.scans.collectAsStateWithLifecycle()
    val shelf by library.shelf.collectAsStateWithLifecycle()
    val started by library.started.collectAsStateWithLifecycle()
    val copies = shelf ?: return Scaffold(topBar = { TopAppBar({ Text(stringResource(R.string.collection)) }) }, bottomBar = { Tabs(Tab.Collection, onTab) }) { Box(Modifier.padding(it)) }
    // Read when the page opens: a backup runs once a day.
    val backupFailed = remember { library.hasBackupFailed }
    val sort by library.sort.collectAsStateWithLifecycle()
    val types = remember(started, copies) { Started.all(started, copies).sorted() }
    val pager = rememberPagerState(types.indexOf(library.lastType).coerceAtLeast(0)) { types.size }
    val current = types.getOrNull(pager.currentPage)
    var filters by rememberSaveable { mutableStateOf(mapOf<CollectionType, ShelfFilter>()) }
    val only = filters[current] ?: ShelfFilter()
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var isSorting by rememberSaveable { mutableStateOf(false) }
    val text = rememberTextFieldState()
    val typed = text.text.toString().trim()
    val scope = rememberCoroutineScope()
    fun closeSearch() {
        text.clearText()
        isSearching = false
    }
    /** What's added from a collection's page is looked for among its own first. */
    fun add(title: String) {
        current?.let { library.searchKind = it.mainKind }
        onAdd(title)
    }
    LaunchedEffect(searchesAtOnce) {
        if (!searchesAtOnce) return@LaunchedEffect
        text.clearText()
        isSearching = true
        onSearchOpened()
    }
    LaunchedEffect(opensOn, types) {
        // The collection may not be there yet: what was added is read again in the background.
        val page = types.indexOf(opensOn ?: return@LaunchedEffect)
        if (page < 0) return@LaunchedEffect
        closeSearch()
        pager.scrollToPage(page)
        onOpened()
    }
    LaunchedEffect(pager.settledPage, types) { types.getOrNull(pager.settledPage)?.let { library.lastType = it } }
    BackHandler(isSearching, ::closeSearch)
    Scaffold(
        topBar = {
            if (isSearching) SearchBar(text, ::closeSearch)
            else TopAppBar(title = { Text(stringResource(R.string.collection)) }, actions = {
                if (copies.isNotEmpty()) {
                    IconButton({ isSearching = true }, Modifier.testTag("search")) { Icon(Icons.Rounded.Search, stringResource(R.string.search_collection)) }
                    IconButton({ isSorting = true }, Modifier.testTag("sort")) {
                        BadgedBox({ if (only.isOn) Badge() }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(if (only.isOn) R.string.sort_filter_on else R.string.sort_filter))
                        }
                    }
                }
                IconButton({ add("") }, Modifier.testTag("add")) { Icon(Icons.Rounded.Add, stringResource(R.string.add_by_title)) }
                More(onSettings, onNew)
            })
        },
        bottomBar = { if (!isSearching) Tabs(Tab.Collection, onTab) },
    ) { padding ->
        val status: @Composable () -> Unit = {
            CatalogStatus(state, info.takeIf { copies.isEmpty() }, catalog::cancel, onRetry = onCatalog)
        }
        if (current == null && !isSearching) {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp).fillMaxSize()) {
                status()
                Empty(Modifier.weight(1f).fillMaxWidth(), onNew, onCatalog, onImport, onBackup)
            }
            return@Scaffold
        }
        val places = rememberSaveableStateHolder()
        val search = remember(copies) { ShelfSearch(copies) }
        Column(Modifier.padding(padding).consumeWindowInsets(padding)) {
            if (typed.isNotEmpty()) {
                val found = remember(search, typed, sort) { sort.of(search.find(typed)) }
                Found(found, types, current, sort, library.covers, onItem) { Nothing(stringResource(R.string.no_match, typed), R.string.add_it) { add(typed) } }
                return@Column
            }
            if (types.size > 1) PrimaryScrollableTabRow(pager.currentPage.coerceAtMost(types.lastIndex), edgePadding = 0.dp) {
                for ((index, type) in types.withIndex()) {
                    val count = copies.count { it.status == CopyStatus.Owned && it.kind.type == type }
                    val words = pluralStringResource(R.plurals.filter_copies, count, type.label, count)
                    PageTab(
                        index == pager.currentPage, { scope.launch { pager.animateScrollToPage(index) } }, Modifier.testTag("collection-${type.name}"),
                        text = {
                            Text(
                                "${type.label}  ${NumberFormat.getIntegerInstance(LocalLocale.current.platformLocale).format(count)}",
                                Modifier.semantics { contentDescription = words }, maxLines = 1,
                            )
                        },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Kept while a search stands in its place.
            places.SaveableStateProvider("pages") {
                HorizontalPager(pager, Modifier.weight(1f).testTag("collections"), key = { types[it].name }, verticalAlignment = Alignment.Top) { index ->
                    val type = types[index]
                    val owned = copies.filter { it.status == CopyStatus.Owned && it.kind.type == type }
                    // Games are only missing once there's a whole catalog to look in.
                    val games = if (type == Started.pageOf(CollectionType.Games, types) && info != null && state == CatalogState.Idle) copies.toReview().size else 0
                    CollectionPage(
                        owned, sort, filters[type] ?: ShelfFilter(), library.covers, onItem, onClear = { filters = filters - type },
                        notices = {
                            val toReview = games + scans.count { it.state == ScanState.Review && Started.pageOf(it.type.type, types) == type }
                            if (toReview > 0) Surface({ onReview(type) }, Modifier.fillMaxWidth().testTag("review"), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Text(pluralStringResource(R.plurals.to_review, toReview, toReview), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                            }
                            onSyncTrouble?.let { onSync ->
                                Surface(onSync, Modifier.fillMaxWidth().testTag("sync-trouble"), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                                    Text(stringResource(R.string.sync_trouble), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            if (backupFailed) Surface(onBackup, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                                Text(stringResource(R.string.backup_trouble), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                            }
                            if (type == CollectionType.Games && state != CatalogState.Idle) status()
                        },
                    ) {
                        FirstOf(
                            type, onScanInto, onAdd = { add("") }, onImport = onImport.takeIf { type == CollectionType.Games },
                            onRestore = onBackup.takeIf { copies.isEmpty() }, onRemove = { library.forget(type) },
                        )
                    }
                }
            }
        }
        if (isSorting) {
            val own = copies.filter { it.status == CopyStatus.Owned && it.kind.type == current }
            SortSheet(
                sort, library::sortBy, only, { chosen -> current?.let { filters = filters + (it to chosen) } },
                own.map { it.kind }.toSet(), own.mapNotNull { it.completeness }.toSet(), onClose = { isSorting = false },
            )
        }
    }
}

private val ShelfCopy.isSealed: Boolean get() = status == CopyStatus.Owned && completeness.isSealed(kind)

private val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

@Composable
private fun CoverGrid(tag: String, state: LazyGridState, content: LazyGridScope.() -> Unit) = LazyVerticalGrid(
    GridCells.Adaptive(92.dp), Modifier.fillMaxSize().imePadding().testTag(tag), state,
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content,
)

/** One collection, [owned], with a tile per platform when there are several. [notices] stand above the covers, [first] in the place of none. */
@Composable
private fun CollectionPage(
    owned: List<ShelfCopy>, sort: ShelfSort, only: ShelfFilter, covers: Covers, onItem: (String) -> Unit, onClear: () -> Unit,
    notices: @Composable () -> Unit, first: @Composable () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()
    val platforms = remember(owned) { owned.groupingBy { it.tile.orEmpty() }.eachCount().entries.sortedByDescending { it.value } }
    // A filter whose last copy is gone shows everything.
    val current = filter?.takeIf { platforms.any { entry -> entry.key == it } }
    val shown = remember(owned, current, only, sort) {
        sort.of(owned.filter {
            (current == null || it.tile.orEmpty() == current) && (only.kinds.isEmpty() || it.kind in only.kinds) && (only.completeness.isEmpty() || it.completeness in only.completeness)
        })
    }
    var last by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(current, only, sort) {
        // Not when coming back from an item: it's the same list, at the same place.
        val now = "$current|$only|$sort"
        if (last.isNotEmpty() && last != now) grid.scrollToItem(0)
        last = now
    }
    CoverGrid("covers", grid) {
        if (platforms.size > 1) item("filters", span = whole) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                item("all") {
                    FilterTile(stringResource(R.string.filter_all), owned.size, current == null, { filter = null }) {
                        Icon(Icons.Rounded.Apps, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                items(platforms, key = { it.key }) { (platform, count) ->
                    val name = if (platform.isEmpty()) stringResource(R.string.without_platform) else platformLabel(platform)
                    FilterTile(name, count, current == platform, { filter = platform }) { PlatformTile(platform) }
                }
            }
        }
        item("notices", span = whole) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { notices() } }
        if (owned.isEmpty()) item("first", span = whole) { first() }
        else if (shown.isEmpty()) item("none", span = whole) { Nothing(stringResource(R.string.no_filter_match), R.string.clear_filters, onClear) }
        items(shown, key = { it.id }) { CoverCell(it, line(it, sort, isSearch = false), covers) { onItem(it.itemId) } }
    }
}

/** A search looks in every collection, the wishlist too, whatever is filtered. The one on screen comes first, each under its name. */
@Composable
private fun Found(found: List<ShelfCopy>, types: List<CollectionType>, current: CollectionType?, sort: ShelfSort, covers: Covers, onItem: (String) -> Unit, none: @Composable () -> Unit) {
    val groups = remember(found, current) { found.groupBy { it.kind.type }.toSortedMap(compareBy({ it != current }, { it })) }
    CoverGrid("found", rememberLazyGridState()) {
        if (found.isEmpty()) item("none", span = whole) { none() }
        for ((type, copies) in groups) {
            if (types.size > 1 || groups.size > 1) item(type.name, span = whole) {
                Text(type.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            items(copies, key = { it.id }) { CoverCell(it, line(it, sort, isSearch = true), covers) { onItem(it.itemId) } }
        }
    }
}

/** Under a title: what the covers are sorted by, else the platform. A search says what's only wanted, or was sold. */
@Composable
private fun line(copy: ShelfCopy, sort: ShelfSort, isSearch: Boolean): String? {
    val language = LocalConfiguration.current.locales[0]
    if (isSearch && copy.status == CopyStatus.Wanted) return stringResource(R.string.wishlist)
    if (isSearch && copy.status == CopyStatus.Sold) return stringResource(R.string.sold)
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
private fun More(onSettings: () -> Unit, onNew: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }, Modifier.testTag("more")) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(isOpen, { isOpen = false }) {
        DropdownMenuItem({ Text(stringResource(R.string.new_collection)) }, { isOpen = false; onNew() }, Modifier.testTag("to-new"))
        DropdownMenuItem({ Text(stringResource(R.string.settings)) }, { isOpen = false; onSettings() }, Modifier.testTag("to-settings"))
    }
}

/** A collection just started: how its first item gets in. */
@Composable
private fun FirstOf(type: CollectionType, onScan: () -> Unit, onAdd: () -> Unit, onImport: (() -> Unit)?, onRestore: (() -> Unit)?, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text(type.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.empty_title), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onScan, Modifier.testTag("first-scan")) { Text(stringResource(R.string.scan)) }
        OutlinedButton(onAdd, Modifier.testTag("first-add")) { Text(stringResource(R.string.add_by_title)) }
        onImport?.let { OutlinedButton(it, Modifier.testTag("import")) { Text(stringResource(R.string.import_title)) } }
        onRestore?.let { OutlinedButton(it, Modifier.testTag("restore")) { Text(stringResource(R.string.restore_file)) } }
        TextButton(onRemove, Modifier.testTag("first-remove")) { Text(stringResource(R.string.remove_collection)) }
    }
}

@Composable
private fun Empty(modifier: Modifier, onNew: () -> Unit, onCatalog: () -> Unit, onImport: () -> Unit, onBackup: () -> Unit) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Button(onNew, Modifier.padding(top = 16.dp).testTag("new")) { Text(stringResource(R.string.new_collection)) }
        OutlinedButton(onImport, Modifier.padding(top = 4.dp).testTag("import")) { Text(stringResource(R.string.import_title)) }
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

/** A copy in the grid. TalkBack also says what came with it, which only the plastic shows. */
@Composable
private fun CoverCell(copy: ShelfCopy, line: String?, covers: Covers, onClick: () -> Unit) {
    val words = listOfNotNull(copy.title, copy.origin, copy.completeness?.let { stringResource(it.label(copy.kind)) }, line.takeIf { it != copy.origin }).joinToString(", ")
    Box(Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = words }) { Cover(copy, line, covers) }
}

/** The covers keep their shapes and stand on one line, like boxes on a shelf. */
@Composable
private fun Cover(copy: ShelfCopy, line: String?, covers: Covers) {
    Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(2.dp)) {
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
                Image(picture, null, Modifier.width(width).aspectRatio(ratio).clip(RoundedCornerShape(4.dp)).plasticShine(copy.isSealed))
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
    Surface(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(4.dp)).plasticShine(copy.isSealed), RoundedCornerShape(4.dp), MaterialTheme.colorScheme.surfaceContainerHighest) {
        Box(contentAlignment = Alignment.Center) { PlatformTile(copy.tile, size = 48.dp) }
    }
}
