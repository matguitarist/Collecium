package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogScope
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.catalog.Maker
import io.github.matguitarist.collecium.catalog.Platform

/** How much of the game catalog to keep: a step of the setup when [step] is set, its own page later. */
@Composable
fun CatalogScreen(model: CatalogModel, step: Pair<Int, Int>?, onBack: () -> Unit, onNext: () -> Unit) {
    val takesAll by model.takesAll.collectAsStateWithLifecycle()
    val chosen by model.chosen.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val info by model.info.collectAsStateWithLifecycle()
    var asks by rememberSaveable { mutableStateOf(false) }

    fun start(onMobileData: Boolean = false) {
        asks = false
        model.download(onMobileData)
        onNext()
    }
    fun download() = if (model.asksBeforeDownloading()) asks = true else start()

    val hasIt = info?.scope == if (takesAll) CatalogScope.Everything else CatalogScope.Only(chosen)
    SetupFrame(
        stringResource(if (step != null) R.string.setup_title else R.string.catalog_title), step, onBack,
        buttons = {
            if (step != null && !state.isBusy && !hasIt) TextButton(onNext) { Text(stringResource(R.string.skip)) }
            if (step != null && (state.isBusy || hasIt)) {
                Button(onNext, Modifier.testTag("next")) { Text(stringResource(R.string.next)) }
            } else {
                Button(::download, Modifier.testTag("download"), enabled = (takesAll || chosen.isNotEmpty()) && !state.isBusy) {
                    Text(stringResource(if (info == null) R.string.catalog_download else R.string.catalog_update))
                }
            }
        },
    ) {
        item("about") {
            BodyText(stringResource(R.string.setup_body, size(CatalogWorker.DOWNLOAD_BYTES)))
            CatalogStatus(state, info, model::cancel, ::download, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        item("scope") {
            Column(Modifier.selectableGroup()) {
                ScopeRow(
                    stringResource(R.string.scope_all), stringResource(R.string.scope_all_detail, size(CatalogWorker.EVERYTHING_BYTES)),
                    takesAll, "scope-all",
                ) { model.takeAll(true) }
                ScopeRow(stringResource(R.string.scope_some), stringResource(R.string.scope_some_detail), !takesAll, "scope-some") {
                    model.takeAll(false)
                }
            }
        }
        if (!takesAll) for ((maker, platforms) in Platform.entries.groupBy { it.maker }) {
            item(maker.name) {
                val hasAll = chosen.containsAll(platforms)
                MakerTitle(maker, hasAll) { model.choose(if (hasAll) chosen - platforms.toSet() else chosen + platforms) }
            }
            items(platforms, key = { it.name }) { platform ->
                PlatformRow(platform, platform in chosen) { model.toggle(platform) }
            }
        }
    }

    if (asks) AlertDialog(
        onDismissRequest = { asks = false },
        title = { Text(stringResource(R.string.metered_title)) },
        text = { Text(stringResource(R.string.metered_body, size(CatalogWorker.DOWNLOAD_BYTES))) },
        confirmButton = { TextButton({ start(onMobileData = true) }) { Text(stringResource(R.string.metered_use)) } },
        dismissButton = { TextButton({ start() }) { Text(stringResource(R.string.metered_wait)) } },
    )
}

@Composable
private fun ScopeRow(title: String, detail: String, isChosen: Boolean, tag: String, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        RadioButton(isChosen, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MakerTitle(maker: Maker, hasAll: Boolean, onAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text(
            maker.label ?: stringResource(R.string.maker_other), Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        )
        TextButton(onAll) { Text(stringResource(if (hasAll) R.string.select_none else R.string.select_all)) }
    }
}

@Composable
private fun PlatformRow(platform: Platform, isChosen: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(isChosen, role = Role.Checkbox, onValueChange = { onToggle() })
            .heightIn(min = 56.dp).padding(horizontal = 16.dp).testTag("platform-${platform.name}"),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        PlatformTile(platform)
        Text(platform.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Checkbox(isChosen, onCheckedChange = null)
    }
}
