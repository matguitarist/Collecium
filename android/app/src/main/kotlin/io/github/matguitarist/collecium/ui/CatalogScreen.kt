package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogModel
import io.github.matguitarist.collecium.catalog.CatalogWorker
import io.github.matguitarist.collecium.catalog.Maker
import io.github.matguitarist.collecium.catalog.Platform

/** Which platforms the catalog covers: the first screen, and later the catalog's own page. [onBack] is null at first launch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(model: CatalogModel, onBack: (() -> Unit)?, onDone: () -> Unit) {
    val chosen by model.chosen.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val info by model.info.collectAsStateWithLifecycle()
    var asks by rememberSaveable { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    fun start(onMobileData: Boolean = false) {
        asks = false
        model.download(onMobileData)
        onDone()
    }
    fun download() = if (model.asksBeforeDownloading()) asks = true else start()

    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(if (onBack == null) R.string.setup_title else R.string.catalog_title)) },
                navigationIcon = {
                    if (onBack != null) IconButton(onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                    }
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    if (onBack == null) {
                        TextButton(onDone) { Text(stringResource(R.string.skip)) }
                    } else {
                        Text(
                            pluralStringResource(R.plurals.platforms_chosen, chosen.size, chosen.size),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(::download, Modifier.weight(1f).testTag("download"), enabled = chosen.isNotEmpty() && !state.isBusy) {
                        Text(stringResource(if (info == null) R.string.catalog_download else R.string.catalog_update))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = padding) {
            item("about") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.setup_body), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.catalog_size, size(CatalogWorker.DOWNLOAD_BYTES)),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CatalogStatus(state, info, model::cancel, ::download)
                }
            }
            for ((maker, platforms) in Platform.entries.groupBy { it.maker }) {
                item(maker.name) { MakerTitle(maker) }
                items(platforms, key = { it.name }) { platform ->
                    PlatformRow(platform, platform in chosen) { model.toggle(platform) }
                }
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
private fun MakerTitle(maker: Maker) = Text(
    maker.label ?: stringResource(R.string.maker_other),
    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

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
