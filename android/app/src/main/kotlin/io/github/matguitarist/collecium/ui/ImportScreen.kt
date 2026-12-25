package io.github.matguitarist.collecium.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.ImportState
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel

/** Bring a collection from another app: pick the file, see what's in it, import, and undo if it's wrong. */
@Composable
fun ImportScreen(model: LibraryModel, step: Pair<Int, Int>?, onBack: () -> Unit, onDone: () -> Unit) {
    val state by model.import.collectAsStateWithLifecycle()
    // Any type: phones disagree on what a .csv is.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::open) }
    fun finish() {
        model.closeImport()
        onDone()
    }
    SetupFrame(
        stringResource(if (state is ImportState.Done) R.string.import_done_title else R.string.import_title), step,
        onBack = { if (state is ImportState.Preview) model.closeImport() else { model.closeImport(); onBack() } },
        buttons = {
            when (val now = state) {
                is ImportState.Preview -> Button(model::importNow, Modifier.testTag("import")) {
                    val count = now.export.copies.size
                    Text(pluralStringResource(R.plurals.import_items, count, count))
                }
                is ImportState.Done -> {
                    if (now.result.added > 0) TextButton(model::undoImport) { Text(stringResource(R.string.import_undo)) }
                    Button(::finish, Modifier.testTag("finish")) { Text(stringResource(R.string.see_collection)) }
                }
                else -> if (step != null) TextButton(::finish, Modifier.testTag("finish")) { Text(stringResource(R.string.start_empty)) }
            }
        },
    ) {
        when (val now = state) {
            is ImportState.Preview -> preview(now, model::setCurrency)
            is ImportState.Done -> item("done") {
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    BodyText(pluralStringResource(R.plurals.import_added, now.result.added, now.result.added))
                    if (now.result.already > 0) {
                        BodyText(pluralStringResource(R.plurals.import_already, now.result.already, now.result.already))
                    }
                    BodyText(stringResource(R.string.import_covers))
                }
            }
            else -> {
                item("about") { BodyText(stringResource(R.string.import_body)) }
                item("gameye") { Source { picker.launch(arrayOf("*/*")) } }
                if (now == ImportState.NotAnExport) item("error") {
                    Text(
                        stringResource(R.string.import_not_gameye),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun Source(onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp).testTag("gameye"),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.FileOpen, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("GAMEYE", style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.gameye_detail),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun LazyListScope.preview(state: ImportState.Preview, onCurrency: (String) -> Unit) {
    val export = state.export
    item("counts") {
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                Modifier.padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp),
            ) {
                Count(R.plurals.games, export.count(ItemKind.Game))
                Count(R.plurals.consoles, export.count(ItemKind.Console))
                Count(R.plurals.accessories, export.count(ItemKind.Accessory))
                Count(R.plurals.wanted_of_them, export.wanted)
            }
        }
    }
    if (export.unreadable.isNotEmpty()) item("unreadable") {
        BodyText(
            pluralStringResource(
                R.plurals.import_unreadable, export.unreadable.size, export.unreadable.size, export.unreadable.take(10).joinToString(", "),
            )
        )
    }
    item("currency") {
        BodyText(stringResource(R.string.prices_in))
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            for (code in (listOf(state.currency) + listOf("CAD", "USD", "EUR", "GBP")).distinct().sorted().take(5)) {
                FilterChip(code == state.currency, { onCurrency(code) }, { Text(code) })
            }
        }
    }
}

@Composable
private fun Count(plural: Int, count: Int) {
    if (count > 0) Text(pluralStringResource(plural, count, count), style = MaterialTheme.typography.titleMedium)
}
