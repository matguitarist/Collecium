package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.OwnCheck
import io.github.matguitarist.collecium.data.OwnCheck.State

/** The answer for the last box, in large type. Searching by title is always there: imported copies have no barcode. */
@Composable
fun CheckPanel(check: OwnCheck?, model: LibraryModel, onItem: (String) -> Unit, onSearch: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        if (check == null) Text(stringResource(R.string.check_hint), Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium)
        else Answer(check, model, onItem)
        TextButton({ onSearch("") }, Modifier.testTag("by-title")) {
            Icon(Icons.Rounded.Search, null)
            Text("  " + stringResource(R.string.search_by_title))
        }
    }
}

@Composable
private fun Answer(check: OwnCheck, model: LibraryModel, onItem: (String) -> Unit) {
    val taken = check.taken
    val (icon, words) = when {
        taken?.status == CopyStatus.Owned -> Icons.Rounded.CheckCircle to R.string.taken_owned
        taken != null -> Icons.Rounded.Favorite to R.string.taken_wanted
        else -> check.state.look
    }
    // Read as one, whatever was being said: it's the reason the box was scanned.
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }.testTag("answer"), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(words), style = MaterialTheme.typography.headlineSmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cover(check, model.covers)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(check.title ?: check.code, style = MaterialTheme.typography.titleMedium)
                check.platform?.let { Detail(platformLabel(it)) }
                if (check.isWanted && check.state != State.Wanted && taken == null) Detail(stringResource(R.string.check_wanted))
                for (copy in check.copies) listOfNotNull(copy.completeness?.let { stringResource(it.label) }, copy.place).joinToString(", ")
                    .takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                for (other in check.others) Text(
                    listOfNotNull(other.title, other.platform?.let(::platformLabel), other.completeness?.let { stringResource(it.label) }).joinToString(", "),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
    val item = check.itemId ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            taken != null -> TextButton(model::undoTake, Modifier.testTag("undo-take")) { Text(stringResource(R.string.undo)) }
            check.state == State.Owned -> OutlinedButton({ onItem(item) }, Modifier.testTag("see")) { Text(stringResource(R.string.see_it)) }
            else -> {
                Button({ model.take(CopyStatus.Owned) }, Modifier.testTag("bought")) { Text(stringResource(R.string.bought_it)) }
                if (!check.isWanted) OutlinedButton({ model.take(CopyStatus.Wanted) }, Modifier.testTag("wish")) { Text(stringResource(R.string.wish)) }
            }
        }
    }
}

private val State.look: Pair<ImageVector, Int>
    get() = when (this) {
        State.Looking -> Icons.Rounded.Search to R.string.scan_waiting
        State.Owned -> Icons.Rounded.CheckCircle to R.string.check_owned
        State.Wanted -> Icons.Rounded.Favorite to R.string.check_wanted
        State.OtherVersion -> Icons.Rounded.CopyAll to R.string.check_other
        State.NotOwned -> Icons.Rounded.RemoveCircleOutline to R.string.check_not_owned
        State.Unknown -> Icons.AutoMirrored.Rounded.HelpOutline to R.string.scan_unknown
        State.Offline -> Icons.AutoMirrored.Rounded.HelpOutline to R.string.check_offline
        State.LimitReached -> Icons.AutoMirrored.Rounded.HelpOutline to R.string.check_limit
    }

@Composable
private fun Detail(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Cover(check: OwnCheck, covers: Covers) {
    val pixels = with(LocalDensity.current) { 72.dp.roundToPx() }
    val name = check.cover
    val picture by produceState(name?.let { covers.cached(it, pixels) }, name) { value = name?.let { covers.load(it, pixels) } }
    Box(Modifier.size(72.dp), Alignment.Center) { picture?.let { Image(it, null, Modifier.size(72.dp)) } ?: PlatformTile(check.platform, size = 48.dp) }
}
