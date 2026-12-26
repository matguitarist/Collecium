package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Paid
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.CollectionType

/** First step: what the person collects. The steps after it are the ones those types need. */
@Composable
fun KindsStep(step: Pair<Int, Int>, chosen: Set<CollectionType>, onToggle: (CollectionType) -> Unit, onNext: () -> Unit) {
    SetupFrame(
        stringResource(R.string.kinds_title), step, onBack = null,
        buttons = {
            Button(onNext, Modifier.testTag("next"), enabled = chosen.isNotEmpty()) { Text(stringResource(R.string.next)) }
        },
    ) {
        item("about") { BodyText(stringResource(R.string.kinds_body)) }
        items(CollectionType.entries, key = { it.name }) { type ->
            val isChosen = type in chosen
            TypeCard(
                type, type.detail, isChosen,
                Modifier.toggleable(isChosen, enabled = type.isReady, role = Role.Checkbox, onValueChange = { onToggle(type) }),
            ) { if (type.isReady) Checkbox(isChosen, onCheckedChange = null) }
        }
    }
}

/** Start a collection after the setup: a tap on its type is enough. There's one of each, so those in [started] are only shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewCollectionScreen(started: Set<CollectionType>, onBack: () -> Unit, onStart: (CollectionType) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.new_collection)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        LazyColumn(Modifier.testTag("types"), contentPadding = padding) {
            item("about") { BodyText(stringResource(R.string.new_collection_body)) }
            items(CollectionType.entries, key = { it.name }) { type ->
                val isStarted = type in started
                TypeCard(
                    type, if (isStarted) stringResource(R.string.already_started) else type.detail, isChosen = false,
                    Modifier.clickable(enabled = type.isReady && !isStarted, role = Role.Button) { onStart(type) },
                ) { if (isStarted) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun TypeCard(type: CollectionType, detail: String, isChosen: Boolean, action: Modifier, end: @Composable () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        color = if (isChosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (isChosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            action.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp).testTag("type-${type.name}"),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Icon(type.icon, null, Modifier.size(28.dp), tint = if (type.isReady) MaterialTheme.colorScheme.primary else quiet)
            Column(Modifier.weight(1f)) {
                Text(type.label, style = MaterialTheme.typography.titleMedium, color = if (type.isReady) Color.Unspecified else quiet)
                Text(
                    if (type.isReady) detail else stringResource(R.string.coming_later),
                    style = MaterialTheme.typography.bodyMedium, color = if (isChosen) MaterialTheme.colorScheme.onPrimaryContainer else quiet,
                )
            }
            end()
        }
    }
}

val CollectionType.icon: ImageVector
    get() = when (this) {
        CollectionType.Games -> Icons.Rounded.SportsEsports
        CollectionType.Books -> Icons.AutoMirrored.Rounded.MenuBook
        CollectionType.Movies -> Icons.Rounded.Movie
        CollectionType.Coins -> Icons.Rounded.Paid
    }

val CollectionType.label: String
    @Composable get() = stringResource(
        when (this) {
            CollectionType.Games -> R.string.type_games
            CollectionType.Books -> R.string.type_books
            CollectionType.Movies -> R.string.type_movies
            CollectionType.Coins -> R.string.type_coins
        }
    )

private val CollectionType.detail: String
    @Composable get() = when (this) {
        CollectionType.Games -> stringResource(R.string.type_games_detail)
        CollectionType.Books -> stringResource(R.string.type_books_detail)
        CollectionType.Movies -> stringResource(R.string.type_movies_detail)
        else -> ""
    }
