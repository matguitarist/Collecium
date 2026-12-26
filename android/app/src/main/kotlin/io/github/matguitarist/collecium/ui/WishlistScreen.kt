package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Money
import io.github.matguitarist.collecium.data.Wish

/** What's wanted, and what's already owned of it. [onBuy] gets the copy, what came with it and its price. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistScreen(
    model: LibraryModel, onTab: (Tab) -> Unit, onAdd: () -> Unit, onItem: (String) -> Unit, onBuy: (String, Completeness?, Money?) -> Unit,
) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val wishes = remember(shelf) { shelf?.let(Wish::of) }
    var buying by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.wishlist)) }, actions = {
                IconButton(onAdd, Modifier.testTag("wish-add")) { Icon(Icons.Rounded.Add, stringResource(R.string.wish_by_title)) }
            })
        },
        bottomBar = { Tabs(Tab.Wishlist, onTab) },
    ) { padding ->
        if (wishes == null) return@Scaffold
        if (wishes.isEmpty()) Column(
            Modifier.padding(padding).fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.wishlist_empty), style = MaterialTheme.typography.titleLarge)
            Button(onAdd, Modifier.testTag("wish-first")) { Text(stringResource(R.string.wish_by_title)) }
        }
        LazyColumn(
            Modifier.padding(padding).testTag("wishes"), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val groups = wishes.groupBy { it.copy.kind.type }.toSortedMap()
            for ((type, group) in groups) {
                if (groups.size > 1) item(type.name) {
                    Text(
                        type.label, Modifier.padding(top = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(group, key = { it.copy.id }) { wish -> WishCard(wish, model.covers, { onItem(wish.copy.itemId) }) { buying = wish.copy.id } }
            }
        }
    }
    wishes?.firstOrNull { it.copy.id == buying }?.copy?.let { copy ->
        BoughtSheet(copy.title, copy.kind, copy.completeness, { buying = null }) { completeness, paid -> onBuy(copy.id, completeness, paid) }
    }
}

@Composable
private fun WishCard(wish: Wish, covers: Covers, onOpen: () -> Unit, onBuy: () -> Unit) {
    val copy = wish.copy
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallCover(copy.cover, copy.tile, covers, 72.dp)
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(copy.title, style = MaterialTheme.typography.titleMedium)
                    val facts = listOfNotNull(copy.origin, copy.completeness?.let { stringResource(it.label(copy.kind)) })
                    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val owned = when {
                        wish.isOwned -> stringResource(R.string.check_owned)
                        wish.other != null -> listOfNotNull(stringResource(R.string.check_other), wish.other.origin).joinToString(" · ")
                        else -> null
                    }
                    owned?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                }
            }
            TextButton(onBuy, Modifier.align(Alignment.End).testTag("wish-bought")) { Text(stringResource(R.string.bought_it)) }
        }
    }
}
