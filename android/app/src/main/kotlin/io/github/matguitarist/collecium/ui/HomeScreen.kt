package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.ScanState
import io.github.matguitarist.collecium.data.ShelfCopy

/** The key of the wishlist among the filters, where the others are platforms. */
private const val WISHLIST = "*wishlist"

/** The collection as covers, with a tile per platform to filter it. [sample] stands in for the catalog's state in snapshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    catalog: CatalogModel, library: LibraryModel, sample: CatalogState?, onCatalog: () -> Unit, onImport: () -> Unit,
    onScan: () -> Unit, onSearch: () -> Unit, onItem: (String) -> Unit,
) {
    val realState by catalog.state.collectAsStateWithLifecycle()
    val state = sample ?: realState
    val info by catalog.info.collectAsStateWithLifecycle()
    val scans by library.scans.collectAsStateWithLifecycle()
    val shelf by library.shelf.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.collection)) }, actions = { More(onCatalog, onImport, onSearch) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                { Text(stringResource(R.string.scan)) }, { Icon(Icons.Rounded.QrCodeScanner, null) }, onScan, Modifier.testTag("scan"),
            )
        },
    ) { padding ->
        val copies = shelf ?: return@Scaffold
        val status: @Composable () -> Unit = {
            CatalogStatus(state, info.takeIf { copies.isEmpty() }, catalog::cancel, onRetry = onCatalog)
        }
        if (copies.isEmpty()) {
            Column(Modifier.padding(padding).padding(horizontal = 16.dp).fillMaxSize()) {
                status()
                Empty(Modifier.weight(1f).fillMaxWidth(), onCatalog, onImport)
            }
            return@Scaffold
        }
        val owned = copies.filter { it.status == CopyStatus.Owned }
        val wanted = copies.filter { it.status == CopyStatus.Wanted }
        val platforms = owned.groupingBy { it.platform.orEmpty() }.eachCount().entries.sortedByDescending { it.value }
        // A filter whose last copy is gone shows everything.
        val current = filter?.takeIf { (it == WISHLIST && wanted.isNotEmpty()) || platforms.any { entry -> entry.key == it } }
        val shown = when (current) {
            null -> owned
            WISHLIST -> wanted
            else -> owned.filter { it.platform.orEmpty() == current }
        }
        val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            GridCells.Adaptive(92.dp), Modifier.testTag("covers"),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 88.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item("filters", span = whole) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    item("all") {
                        FilterTile(stringResource(R.string.filter_all), owned.size, current == null, { filter = null }) {
                            Icon(Icons.Rounded.Apps, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(platforms, key = { it.key }) { (platform, count) ->
                        FilterTile(platformLabel(platform), count, current == platform, { filter = platform }) { PlatformTile(platform) }
                    }
                    if (wanted.isNotEmpty()) item(WISHLIST) {
                        FilterTile(stringResource(R.string.wishlist), wanted.size, current == WISHLIST, { filter = WISHLIST }) {
                            Icon(Icons.Rounded.Favorite, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            val toReview = scans.count { it.state == ScanState.Review }
            if (toReview > 0) item("review", span = whole) {
                Surface(onScan, Modifier.testTag("review"), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(pluralStringResource(R.plurals.to_review, toReview, toReview), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (state != CatalogState.Idle) item("status", span = whole) { status() }
            val lost = copies.filter { it.kind == ItemKind.Game && !it.isMatched }.distinctBy { it.itemId }.size
            if (lost > 0 && info != null && state == CatalogState.Idle) item("lost", span = whole) {
                Text(
                    pluralStringResource(R.plurals.not_found, lost, lost),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(shown, key = { it.id }) { CoverCell(it, library.covers) { onItem(it.itemId) } }
        }
    }
}

@Composable
private fun More(onCatalog: () -> Unit, onImport: () -> Unit, onSearch: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }, Modifier.testTag("more")) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(isOpen, { isOpen = false }) {
        DropdownMenuItem({ Text(stringResource(R.string.add_by_title)) }, { isOpen = false; onSearch() })
        DropdownMenuItem({ Text(stringResource(R.string.import_title)) }, { isOpen = false; onImport() })
        DropdownMenuItem({ Text(stringResource(R.string.catalog_title)) }, { isOpen = false; onCatalog() })
    }
}

@Composable
private fun Empty(modifier: Modifier, onCatalog: () -> Unit, onImport: () -> Unit) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Button(onImport, Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.import_title)) }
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
            Text("$count", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The covers keep their shapes and stand on one line, like boxes on a shelf. */
@Composable
private fun CoverCell(copy: ShelfCopy, covers: Covers, onClick: () -> Unit) {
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
        copy.platform?.let {
            Text(
                platformLabel(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** For a console, or a game with no cover: its platform's tile. The title is right below. */
@Composable
private fun PlainCover(copy: ShelfCopy) {
    Surface(Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(4.dp), MaterialTheme.colorScheme.surfaceContainerHighest) {
        Box(contentAlignment = Alignment.Center) { PlatformTile(copy.platform, size = 48.dp) }
    }
}
