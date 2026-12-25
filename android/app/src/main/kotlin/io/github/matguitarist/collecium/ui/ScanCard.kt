package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Scan
import io.github.matguitarist.collecium.data.ScanState
import kotlinx.coroutines.launch

/** What became of one box, and what can be done about it. The [isLast] one is read aloud when it changes. */
@Composable
fun ScanCard(scan: Scan, model: LibraryModel, waiting: String, isLast: Boolean, onItem: (String) -> Unit, onFind: (Scan) -> Unit) {
    val scope = rememberCoroutineScope()
    val item = scan.itemId
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().then(if (item == null) Modifier else Modifier.clickable { onItem(item) })) {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    .semantics(mergeDescendants = true) { if (isLast) liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Thumbnail(scan, model.covers)
                Column(Modifier.weight(1f)) {
                    Text(scan.title ?: scan.code, style = MaterialTheme.typography.titleMedium)
                    scan.platform?.let {
                        Text(platformLabel(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        when (scan.state) {
                            ScanState.Waiting -> waiting
                            ScanState.Added -> stringResource(R.string.scan_added)
                            ScanState.Owned -> stringResource(R.string.scan_owned)
                            ScanState.Wanted -> stringResource(R.string.scan_wanted)
                            ScanState.Bought -> stringResource(R.string.scan_bought)
                            ScanState.Review -> stringResource(if (scan.title == null) R.string.scan_unknown else R.string.scan_which)
                        },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) {
                if (item != null) Action(R.string.wrong_game) { scope.launch { model.refuse(scan); onFind(scan) } }
                when (scan.state) {
                    ScanState.Added, ScanState.Bought -> Action(R.string.undo) { model.undoScan(scan) }
                    ScanState.Owned -> Action(R.string.add_another) { model.addAnother(scan) }
                    ScanState.Wanted -> Action(R.string.bought_it) { model.buy(scan) }
                    ScanState.Waiting -> Action(R.string.remove) { model.undoScan(scan) }
                    ScanState.Review -> {
                        Action(R.string.remove) { model.undoScan(scan) }
                        Action(R.string.find_it) { onFind(scan) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Action(text: Int, onClick: () -> Unit) = TextButton(onClick) { Text(stringResource(text)) }

@Composable
private fun Thumbnail(scan: Scan, covers: Covers) {
    val pixels = with(LocalDensity.current) { 56.dp.roundToPx() }
    val name = scan.cover
    val picture by produceState(name?.let { covers.cached(it, pixels) }, name) { value = name?.let { covers.load(it, pixels) } }
    Box(Modifier.size(56.dp), Alignment.Center) {
        picture?.let { Image(it, null, Modifier.size(56.dp)) } ?: PlatformTile(scan.platform, size = 40.dp)
    }
}
