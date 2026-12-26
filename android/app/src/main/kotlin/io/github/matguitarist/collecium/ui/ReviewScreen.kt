package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.CollectionType
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Scan
import io.github.matguitarist.collecium.data.ScanState
import io.github.matguitarist.collecium.data.ShelfCopy
import io.github.matguitarist.collecium.data.Started

/** The games the catalog wasn't sure of, once each: the person picks. */
fun List<ShelfCopy>.toReview(): List<ShelfCopy> = filter { it.kind == ItemKind.Game && !it.isMatched && !it.isLeft && it.status != CopyStatus.Sold }.distinctBy { it.itemId }

/** Barcodes and imported games waiting for the person to say which they are: those told on the page of [type], or all of them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(model: LibraryModel, type: CollectionType?, onBack: () -> Unit, onScan: (Scan) -> Unit, onGame: (ShelfCopy) -> Unit, onLeave: (ShelfCopy) -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val scans by model.scans.collectAsStateWithLifecycle()
    val started by model.started.collectAsStateWithLifecycle()
    val copies = shelf ?: return
    val pages = Started.all(started, copies).sorted()
    fun isHere(other: CollectionType) = type == null || Started.pageOf(other, pages) == type
    val codes = scans.filter { it.state == ScanState.Review && isHere(it.type.type) }
    val games = if (isHere(CollectionType.Games)) copies.toReview() else emptyList()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.review)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        LazyColumn(Modifier.testTag("review-list"), contentPadding = padding) {
            if (codes.isEmpty() && games.isEmpty()) item("done") {
                Text(
                    stringResource(R.string.review_done), Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (codes.isNotEmpty()) item("codes") { SettingsHeading(R.string.review_codes) }
            items(codes, key = { it.id }) { scan ->
                Unsure(scan.title ?: scan.code, stringResource(if (scan.title == null) R.string.scan_unknown else R.string.choose_item), tileOf(scan.type, null), R.string.remove, { onScan(scan) }) {
                    model.undoScan(scan)
                }
            }
            if (games.isNotEmpty()) item("games") {
                SettingsHeading(R.string.review_games)
                BodyText(stringResource(R.string.review_games_detail))
            }
            items(games, key = { it.itemId }) { game ->
                val wanted = if (game.status == CopyStatus.Wanted) stringResource(R.string.wishlist) else null
                Unsure(
                    game.title, listOfNotNull(game.platform?.let(::platformLabel), wanted).joinToString(" · "), game.platform, R.string.leave_it, { onGame(game) },
                ) { onLeave(game) }
            }
        }
    }
}

/** Tapped, it opens the search for its game. [action] is for when there's none to find. */
@Composable
private fun Unsure(title: String, detail: String, platform: String?, action: Int, onFind: () -> Unit, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.find_it), role = Role.Button, onClick = onFind)
                .heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            PlatformTile(platform)
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onAction, Modifier.testTag("review-action")) { Text(stringResource(action)) }
    }
}
