package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.ShelfSort

/** What's shown of the collection, beside its platform. Nothing chosen is everything. */
data class ShelfFilter(val kinds: Set<ItemKind> = emptySet(), val completeness: Set<Completeness> = emptySet()) : java.io.Serializable {
    val isOn: Boolean get() = kinds.isNotEmpty() || completeness.isNotEmpty()
}

/** Applied at once, under the sheet. Only what the collection has can be filtered: [kinds] and [completeness]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheet(
    sort: ShelfSort, onSort: (ShelfSort) -> Unit, filter: ShelfFilter, onFilter: (ShelfFilter) -> Unit,
    kinds: Set<ItemKind>, completeness: Set<Completeness>, onClose: () -> Unit,
) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("sort-sheet")) {
        Title(R.string.sort_by)
        Column(Modifier.selectableGroup()) {
            for (each in ShelfSort.entries) Row(
                Modifier.fillMaxWidth().selectable(each == sort, role = Role.RadioButton) { onSort(each) }.heightIn(min = 48.dp).padding(horizontal = 24.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                RadioButton(each == sort, null)
                Text(stringResource(each.label), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (kinds.size > 1) Choices(R.string.kind, ItemKind.entries.filter { it in kinds }, filter.kinds, { it.many }) { onFilter(filter.copy(kinds = it)) }
        // In a book's words when only books are shown.
        val kind = (filter.kinds.ifEmpty { kinds }).singleOrNull() ?: ItemKind.Game
        if (completeness.size > 1) Choices(kind.completenessName, Completeness.entries.filter { it in completeness }, filter.completeness, { it.label(kind) }) {
            onFilter(filter.copy(completeness = it))
        }
        if (filter.isOn) TextButton({ onFilter(ShelfFilter()) }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { Text(stringResource(R.string.clear_filters)) }
    }
}

@Composable
private fun <T> Choices(title: Int, all: List<T>, chosen: Set<T>, label: (T) -> Int, onChoose: (Set<T>) -> Unit) {
    Title(title)
    FlowRow(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp)) {
        for (each in all) FilterChip(each in chosen, { onChoose(if (each in chosen) chosen - each else chosen + each) }, { Text(stringResource(label(each))) })
    }
}

@Composable
private fun Title(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

private val ShelfSort.label: Int
    get() = when (this) {
        ShelfSort.Title -> R.string.sort_title
        ShelfSort.Added -> R.string.sort_added
        ShelfSort.Value -> R.string.value
        ShelfSort.Paid -> R.string.price_paid
    }

val ItemKind.many: Int
    get() = when (this) {
        ItemKind.Game -> R.string.kind_games
        ItemKind.Console -> R.string.kind_consoles
        ItemKind.Accessory -> R.string.kind_accessories
        ItemKind.Book -> R.string.type_books
        ItemKind.Movie -> R.string.type_movies
    }
