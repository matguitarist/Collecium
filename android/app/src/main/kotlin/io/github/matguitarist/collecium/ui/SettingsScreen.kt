package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.androidlib.shell.AppLanguage
import io.github.matguitarist.androidlib.shell.label
import io.github.matguitarist.collecium.BuildConfig
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Region
import io.github.matguitarist.collecium.settings.Accent
import io.github.matguitarist.collecium.settings.AppSettings
import io.github.matguitarist.collecium.settings.ThemeChoice

/** How Collecium looks and speaks, applied at once, then what's done now and then with the collection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit, onBooks: (() -> Unit)?, onNew: () -> Unit, onSync: () -> Unit, onBackup: () -> Unit, onImport: () -> Unit, onCatalog: () -> Unit) {
    val theme by settings.theme.collectAsStateWithLifecycle()
    val accent by settings.accent.collectAsStateWithLifecycle()
    val currency by settings.currency.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        LazyColumn(Modifier.testTag("settings"), contentPadding = padding) {
            item("theme") {
                SettingsHeading(R.string.theme)
                Segments(ThemeChoice.entries, theme, "theme", { stringResource(it.label) }, settings::choose)
            }
            item("accent") {
                SettingsHeading(R.string.accent)
                Swatches(accent, settings::choose)
            }
            item("language") {
                SettingsHeading(R.string.language)
                Segments(AppLanguage.entries, AppLanguage.current(context), "language", { it.label() }) { AppLanguage.apply(context, it) }
            }
            item("collection") {
                SettingsHeading(R.string.collection)
                CurrencyRow(currency ?: Region.currency, settings::chooseCurrency)
                SettingsRow(stringResource(R.string.new_collection), stringResource(R.string.new_collection_row_detail), "to-new", onNew)
                SettingsRow(stringResource(R.string.sync), stringResource(R.string.sync_row_detail), "to-sync", onSync)
                SettingsRow(stringResource(R.string.backup), stringResource(R.string.backup_row_detail), "to-backup", onBackup)
                SettingsRow(stringResource(R.string.import_title), stringResource(R.string.import_row_detail), "to-import", onImport)
                // Only for someone who has books.
                onBooks?.let { SettingsRow(stringResource(R.string.books_title), stringResource(R.string.books_row_detail), "to-books", it) }
                SettingsRow(stringResource(R.string.catalog_title), stringResource(R.string.catalog_row_detail), "to-catalog", onCatalog)
            }
            item("about") {
                SettingsHeading(R.string.about)
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.credits), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T : Enum<T>> Segments(all: List<T>, chosen: T, tag: String, label: @Composable (T) -> String, onChoose: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        for ((index, each) in all.withIndex()) SegmentedButton(
            each == chosen, { if (each != chosen) onChoose(each) }, SegmentedButtonDefaults.itemShape(index, all.size), Modifier.testTag("$tag-${each.name}"),
        ) { Text(label(each)) }
    }

/** Each color is shown as it is on this page. The name of the one chosen is written, so it never rests on color alone. */
@Composable
private fun Swatches(chosen: Accent, onChoose: (Accent) -> Unit) = Column(Modifier.padding(horizontal = 12.dp)) {
    FlowRow(Modifier.selectableGroup()) {
        for (accent in Accent.entries) {
            val name = stringResource(accent.label)
            val isWallpaper = accent == Accent.Wallpaper
            val scheme = if (isWallpaper) MaterialTheme.colorScheme else accentColors(accent)
            Box(
                Modifier.size(56.dp).clip(CircleShape).selectable(accent == chosen, role = Role.RadioButton) { onChoose(accent) }
                    .semantics { contentDescription = name }.testTag("accent-${accent.name}"), Alignment.Center,
            ) {
                val fill = if (isWallpaper) scheme.surfaceContainerHighest else scheme.primary
                val ink = if (isWallpaper) scheme.onSurface else scheme.onPrimary
                Box(Modifier.size(40.dp).clip(CircleShape).background(fill), Alignment.Center) {
                    if (accent == chosen) Icon(Icons.Rounded.Check, null, tint = ink)
                    else if (isWallpaper) Icon(Icons.Rounded.Wallpaper, null, Modifier.size(20.dp), tint = ink)
                }
            }
        }
    }
    Text(stringResource(chosen.label), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CurrencyRow(code: String, onChoose: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        SettingsRow(stringResource(R.string.new_prices), code, "currency") { isOpen = true }
        DropdownMenu(isOpen, { isOpen = false }) {
            for (each in (listOf(code) + CURRENCIES).distinct()) DropdownMenuItem({ Text(each) }, { isOpen = false; onChoose(each) })
        }
    }
}

@Composable
fun SettingsHeading(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

/** A page or an action, with a line on what it's for. */
@Composable
fun SettingsRow(title: String, detail: String?, tag: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).testTag(tag).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
