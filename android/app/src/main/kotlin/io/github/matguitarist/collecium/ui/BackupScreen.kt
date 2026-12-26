package io.github.matguitarist.collecium.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.backup.BackupModel
import io.github.matguitarist.collecium.backup.BackupNews
import io.github.matguitarist.collecium.backup.BackupState
import io.github.matguitarist.collecium.data.Region
import java.time.LocalDate

/** Where choosing a folder starts: Android refuses Download and the top of the storage. */
private val DOCUMENTS = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

/** Keep the collection somewhere, and bring it back. [onRestored] runs once another collection is in place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(model: BackupModel, onBack: () -> Unit, onRestored: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val language = LocalConfiguration.current.locales[0]
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(model::choose) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::save) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(model::export) }
    // Any type: phones disagree on what a .json is.
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::open) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.backup)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        if (!state.isLoaded) return@Scaffold
        val list = rememberLazyListState()
        // What was just done is said at the top.
        LaunchedEffect(state.news) { if (state.news != null) list.animateScrollToItem(0) }
        LazyColumn(Modifier.testTag("backup"), list, contentPadding = padding) {
            state.news?.let { news -> item("news") { News(news, model::undoRestore) } }
            item("folder") { FolderCard(state, folder, model::backUp) }
            item("elsewhere") {
                Heading(R.string.backup_elsewhere)
                Row(stringResource(R.string.backup_save), stringResource(R.string.backup_save_detail), "save-copy") { save.launch("Collecium Backup ${LocalDate.now()}.json") }
                Row(stringResource(R.string.backup_csv), stringResource(R.string.backup_csv_detail), "csv") { export.launch("Collecium ${LocalDate.now()}.csv") }
            }
            item("restore") {
                Heading(R.string.restore)
                Row(stringResource(R.string.restore_file), null, "restore-file") { file.launch(arrayOf("*/*")) }
            }
            items(state.copies, key = { it.uri.toString() }) { Row(Region.format(it.day, language), it.name, "restore-copy") { model.open(it.uri) } }
        }
    }
    state.toRestore?.let { backup ->
        AlertDialog(
            model::dismiss, title = { Text(stringResource(R.string.restore_title, Region.format(backup.createdAt, language))) },
            text = {
                val here = if (state.here == 0) "" else " " + pluralStringResource(R.plurals.restore_here, state.here, state.here)
                Text(pluralStringResource(R.plurals.restore_body, backup.copies, backup.copies) + here)
            },
            confirmButton = { TextButton({ model.restore(onRestored) }, Modifier.testTag("confirm")) { Text(stringResource(R.string.restore)) } },
            dismissButton = { TextButton(model::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun FolderCard(state: BackupState, folder: ManagedActivityResultLauncher<Uri?, Uri?>, onBackUp: () -> Unit) {
    val language = LocalConfiguration.current.locales[0]
    Surface(Modifier.fillMaxWidth().padding(16.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            val name = state.folderName
            Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
                when {
                    !state.hasFolder -> Text(stringResource(R.string.backup_none), style = MaterialTheme.typography.bodyLarge)
                    name == null -> Text(stringResource(R.string.backup_gone), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    else -> {
                        Text(stringResource(R.string.backup_daily, name), style = MaterialTheme.typography.titleMedium)
                        if (state.hasFailed) Text(stringResource(R.string.backup_failed), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
                state.last?.let { Text(stringResource(R.string.backup_last, Region.format(it, language)), style = MaterialTheme.typography.bodyLarge) }
                if (name != null) Text(
                    stringResource(R.string.backup_lost_phone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (name == null) Button({ folder.launch(DOCUMENTS) }, Modifier.testTag("folder")) { Text(stringResource(R.string.backup_choose)) }
                else {
                    Button(onBackUp, Modifier.testTag("now"), enabled = !state.isBusy) { Text(stringResource(R.string.backup_now)) }
                    TextButton({ folder.launch(DOCUMENTS) }, Modifier.testTag("folder")) { Text(stringResource(R.string.backup_change)) }
                }
            }
        }
    }
}

@Composable
private fun News(news: BackupNews, onUndo: () -> Unit) {
    val (text, isBad) = when (news) {
        BackupNews.BackedUp -> R.string.news_backed_up to false
        BackupNews.Saved -> R.string.news_saved to false
        BackupNews.SaveFailed -> R.string.news_save_failed to true
        BackupNews.NotABackup -> R.string.news_not_backup to true
        BackupNews.TooNew -> R.string.news_too_new to true
        BackupNews.Restored -> R.string.news_restored to false
        BackupNews.RestoreFailed -> R.string.news_restore_failed to true
        BackupNews.Undone -> R.string.news_undone to false
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium,
            color = if (isBad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        if (news == BackupNews.Restored) TextButton(onUndo, Modifier.testTag("undo-restore")) { Text(stringResource(R.string.restore_undo)) }
    }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Row(title: String, detail: String?, tag: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).testTag(tag).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
