package io.github.matguitarist.collecium.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.Platform
import io.github.matguitarist.collecium.data.ItemEdit
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Photos
import kotlinx.coroutines.launch
import java.io.File

/**
 * What the catalog doesn't have, in the person's words: a title and a kind are enough. [isNew] adds it, else [first] is corrected.
 * [sample] is a test's photo: tests open neither the camera nor the person's photos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ByHandScreen(model: LibraryModel, first: ItemEdit, isNew: Boolean, onBack: () -> Unit, sample: Uri? = null, onSave: suspend (ItemEdit) -> Unit) {
    val title = rememberTextFieldState(first.title)
    var kind by rememberSaveable { mutableStateOf(first.kind) }
    var platform by rememberSaveable { mutableStateOf(first.platform) }
    val author = rememberTextFieldState(first.author.orEmpty())
    val series = rememberTextFieldState(first.series.orEmpty())
    var cover by rememberSaveable { mutableStateOf(first.cover) }
    var isTried by rememberSaveable { mutableStateOf(false) }
    var isAsking by rememberSaveable { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val typed = title.text.toString().trim()
    val isBook = kind == ItemKind.Book
    val isMovie = kind == ItemKind.Movie
    // A game's platform isn't a movie's format, nor the other way around.
    val choices = if (isMovie) Platform.formats else Platform.games
    val shown = platform?.takeIf { chosen -> !isBook && (if (isMovie) Platform.games else Platform.formats).none { it.catalogName == chosen } }
    fun TextFieldState.unless(isHidden: Boolean) = text.toString().trim().takeIf { !isHidden && it.isNotEmpty() }
    val edit = ItemEdit(typed, kind, shown, cover, author.unless(!isBook && !isMovie), series.unless(!isBook))

    /** The photo before it was this screen's own: it goes. */
    fun show(photo: String?) {
        cover?.takeIf { it != first.cover }?.let(model::dropPhoto)
        cover = photo
    }
    fun save() {
        isTried = true
        if (typed.isEmpty() || isSaving) return
        isSaving = true
        scope.launch { onSave(edit) }
    }
    fun discard() {
        show(first.cover)
        onBack()
    }
    fun leave() = if (edit != first) isAsking = true else onBack()
    BackHandler(edit != first) { isAsking = true }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(if (isNew) R.string.by_hand else R.string.edit_item)) },
            navigationIcon = { IconButton(::leave, Modifier.testTag("close")) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
            actions = { TextButton(::save, Modifier.testTag("save")) { Text(stringResource(if (isNew) R.string.mode_add else R.string.save)) } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            val isWrong = isTried && typed.isEmpty()
            OutlinedTextField(
                title, Modifier.fillMaxWidth().testTag("hand-title"), label = { Text(stringResource(R.string.game_title)) }, isError = isWrong,
                supportingText = if (isWrong) ({ Text(stringResource(R.string.title_needed)) }) else null, lineLimits = TextFieldLineLimits.SingleLine,
            )
            Column {
                Label(R.string.kind)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (each in ItemKind.entries) FilterChip(each == kind, { kind = each }, { Text(stringResource(each.one)) })
                }
            }
            if (!isBook) PlatformField(if (isMovie) R.string.format else R.string.platform, shown, choices) { platform = it }
            if (isBook || isMovie) OutlinedTextField(
                author, Modifier.fillMaxWidth().testTag("hand-author"), label = { Text(stringResource(if (isBook) R.string.author else R.string.director)) }, lineLimits = TextFieldLineLimits.SingleLine,
            )
            if (isBook) {
                OutlinedTextField(series, Modifier.fillMaxWidth().testTag("hand-series"), label = { Text(stringResource(R.string.series)) }, lineLimits = TextFieldLineLimits.SingleLine)
            }
            PhotoField(model, cover, tileOf(kind, shown), coverSearch(typed, kind, shown), sample, ::show)
        }
    }
    if (isAsking) AlertDialog(
        { isAsking = false }, title = { Text(stringResource(R.string.discard_title)) },
        confirmButton = { TextButton({ isAsking = false; discard() }) { Text(stringResource(R.string.discard)) } },
        dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.keep_editing)) } },
    )
}

@Composable
private fun Label(text: Int) = Text(
    stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlatformField(label: Int, chosen: String?, choices: List<Platform>, onChoose: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val none = stringResource(if (label == R.string.format) R.string.no_format else R.string.no_platform)
    Column {
        Label(label)
        PlatformLine(chosen, chosen?.let(::platformLabel) ?: none, Modifier.testTag("platform")) { isOpen = true }
    }
    if (!isOpen) return
    ModalBottomSheet({ isOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn {
            item("none") { PlatformLine(null, none, Modifier.padding(horizontal = 24.dp)) { isOpen = false; onChoose(null) } }
            items(choices, key = { it.name }) { each ->
                PlatformLine(each.catalogName, each.label, Modifier.padding(horizontal = 24.dp)) { isOpen = false; onChoose(each.catalogName) }
            }
        }
    }
}

@Composable
private fun PlatformLine(platform: String?, name: String, modifier: Modifier, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).then(modifier).heightIn(min = 56.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    if (platform != null) PlatformTile(platform)
    Text(name, style = MaterialTheme.typography.bodyLarge)
}

/** The camera writes here, and the photo is made small from it. One at a time. */
private fun shot(context: Context) = File(context.cacheDir, "camera/photo.jpg")

private fun address(context: Context): Uri {
    val file = shot(context)
    file.parentFile?.mkdirs()
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

/** What to look for on the web. Null without a title. */
@Composable
fun coverSearch(title: String, kind: ItemKind, platform: String?): String? {
    val what = stringResource(when (kind) { ItemKind.Book -> R.string.search_book; ItemKind.Movie -> R.string.search_movie; else -> R.string.search_game })
    return title.takeIf { it.isNotBlank() }?.let { listOfNotNull(it, platform?.let(::platformLabel), what).joinToString(" ") }
}

/** The person's own cover: taken, chosen, or found on the web and copied there. [search] opens the browser, and only when asked. */
@Composable
fun PhotoField(model: LibraryModel, cover: String?, platform: String?, search: String?, sample: Uri?, onPhoto: (String?) -> Unit) {
    val context = LocalContext.current
    // Another app's copy is only seen from the front.
    val isInFront = LocalWindowInfo.current.isWindowFocused
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val canPaste = remember(isInFront) { clipboard.primaryClipDescription?.hasMimeType("image/*") == true }
    val scope = rememberCoroutineScope()
    var trouble by rememberSaveable { mutableStateOf<Int?>(null) }
    fun keep(uri: Uri) {
        scope.launch {
            val photo = model.keepPhoto(uri)
            shot(context).delete()
            trouble = if (photo == null) R.string.photo_unreadable else null
            if (photo != null) onPhoto(photo)
        }
    }
    LaunchedEffect(sample) { sample?.let(::keep) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::keep) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { isTaken -> if (isTaken) keep(address(context)) }
    fun open() = try {
        trouble = null
        take.launch(address(context))
    } catch (_: ActivityNotFoundException) {
        trouble = R.string.photo_no_camera
    }
    // Android asks for it before another app's camera too, since scanning uses it.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) open() else trouble = R.string.photo_no_camera }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(if (platform == BOOK_TILE) R.string.photo_book else R.string.photo)
        if (cover != null) SmallCover(cover, platform, model.covers, 160.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open() else ask.launch(Manifest.permission.CAMERA)
            }, Modifier.testTag("take-photo")) { Text(stringResource(R.string.photo_take)) }
            OutlinedButton({ choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.testTag("choose-photo")) {
                Text(stringResource(R.string.photo_choose))
            }
            if (canPaste) OutlinedButton({
                val copied = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (copied == null) trouble = R.string.photo_unreadable else keep(copied)
            }, Modifier.testTag("paste-photo")) { Text(stringResource(R.string.photo_paste)) }
            if (search != null) TextButton({
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.google.com/search?udm=2&q=${Uri.encode(search)}".toUri()))
                } catch (_: ActivityNotFoundException) {
                    trouble = R.string.no_browser
                }
            }, Modifier.testTag("search-photo")) { Text(stringResource(R.string.photo_search)) }
            if (cover != null && Photos.isPhoto(cover)) TextButton({ onPhoto(null) }, Modifier.testTag("remove-photo")) { Text(stringResource(R.string.photo_remove)) }
        }
        if (search != null) Text(stringResource(R.string.photo_search_detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        trouble?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}

private val ItemKind.one: Int
    get() = when (this) {
        ItemKind.Game -> R.string.kind_game
        ItemKind.Console -> R.string.kind_console
        ItemKind.Accessory -> R.string.kind_accessory
        ItemKind.Book -> R.string.kind_book
        ItemKind.Movie -> R.string.kind_movie
    }
