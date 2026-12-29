package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import io.github.matguitarist.collecium.books.BookCandidate
import java.io.IOException
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.books.BookFacts
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.CopyDetail
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.Covers
import io.github.matguitarist.collecium.data.ItemDetail
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.ItemValue
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Money
import io.github.matguitarist.collecium.data.Region
import io.github.matguitarist.collecium.data.isSealed
import kotlinx.coroutines.launch

/** One item: its cover, your copies, then what the catalog knows. What isn't known isn't shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemScreen(
    model: LibraryModel, id: String, onBack: () -> Unit, onBuy: (String, Completeness?, Money?) -> Unit,
    onSell: (String, Money?) -> Unit, onKeep: (String) -> Unit, onFind: () -> Unit, onEditItem: () -> Unit, onLookUp: () -> Unit,
    /** Beside the covers, on a wide display: closed rather than gone back from. */
    isPane: Boolean = false,
    onEdit: (String?) -> Unit,
) {
    var buying by rememberSaveable { mutableStateOf<String?>(null) }
    var selling by rememberSaveable { mutableStateOf<String?>(null) }
    var isCovering by rememberSaveable { mutableStateOf(false) }
    var isPickingEdition by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    val changes by model.changes.collectAsStateWithLifecycle()
    val lookingUp by model.books.running.collectAsStateWithLifecycle()
    val detail by produceState<ItemDetail?>(null, id, changes) { value = model.item(id) }
    val summary by produceState<String?>(null, detail?.catalogId) { value = detail?.catalogId?.let { model.summary(it) } }
    Scaffold(topBar = {
        TopAppBar(title = {}, navigationIcon = {
            IconButton(onBack, Modifier.testTag("back")) {
                if (isPane) Icon(Icons.Rounded.Close, stringResource(R.string.close)) else Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
            }
        })
    }) { padding ->
        val item = detail ?: return@Scaffold
        LazyColumn(Modifier.fillMaxWidth().testTag("item"), contentPadding = padding) {
            item("head") { Head(item, model.covers) }
            val owned = item.copies.filter { it.status == CopyStatus.Owned }
            val wanted = item.copies.filter { it.status == CopyStatus.Wanted }
            val sold = item.copies.filter { it.status == CopyStatus.Sold }
            if (owned.isNotEmpty()) item("owned") { Heading(if (owned.size == 1) R.string.your_copy else R.string.your_copies) }
            items(owned, key = { it.id }) { copy ->
                // A digital copy can't be sold.
                Copy(copy, item.kind, item.values[copy.completeness], onSell = { selling = copy.id }.takeIf { copy.completeness != Completeness.Digital }) { onEdit(copy.id) }
            }
            if (wanted.isNotEmpty()) item("wanted") { Heading(R.string.on_wishlist) }
            items(wanted, key = { it.id }) { Copy(it, item.kind, item.values[it.completeness], onBuy = { buying = it.id }) { onEdit(it.id) } }
            if (sold.isNotEmpty()) item("sold") { Heading(R.string.sold) }
            // What it's worth now is no longer theirs.
            items(sold, key = { it.id }) { Copy(it, item.kind, value = null, onKeep = { onKeep(it.id) }) { onEdit(it.id) } }
            item("another") {
                FlowRow(Modifier.padding(horizontal = 8.dp)) {
                    TextButton({ onEdit(null) }, Modifier.testTag("another")) { Text(stringResource(R.string.another_copy)) }
                    TextButton({ isCovering = true }, Modifier.testTag("cover")) { Text(stringResource(if (item.cover == null) R.string.cover_add else R.string.cover_change)) }
                }
            }
            // The catalog's facts aren't the person's to change; what they or another app wrote is.
            if (item.catalogId == null) item("item") {
                FlowRow(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onEditItem, Modifier.testTag("edit-item")) { Text(stringResource(R.string.edit_item)) }
                    if (item.kind == ItemKind.Book) (id in lookingUp).let { isRunning ->
                        TextButton(onLookUp, Modifier.testTag("look-up"), enabled = !isRunning) { Text(stringResource(if (isRunning) R.string.looking_up else R.string.look_up_again)) }
                        TextButton({ isPickingEdition = true }, Modifier.testTag("choose-edition"), enabled = !isRunning) { Text(stringResource(R.string.choose_edition)) }
                    }
                    if (item.kind == ItemKind.Game) TextButton(onFind, Modifier.testTag("find-item")) { Text(stringResource(R.string.find_in_catalog)) }
                }
            }
            val facts = listOf(
                R.string.director to item.author.takeIf { item.kind == ItemKind.Movie }, R.string.series to item.series, R.string.year to item.year?.toString(), R.string.developer to item.developer,
                R.string.publisher to item.publisher, R.string.pages to item.pages?.toString(), R.string.genres to item.genres,
            ).mapNotNull { (name, fact) -> fact?.takeIf { it.isNotBlank() }?.let { name to it } }
            val about = item.summary?.let(BookFacts::parts) ?: summary?.let { BookFacts.Parts(it, page = null) }
            if (facts.isNotEmpty() || about != null) item("about") {
                Heading(R.string.about)
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
                    for ((name, fact) in facts) Fact(name, if (name == R.string.genres && item.kind == ItemKind.Book) bookGenres(fact) else fact)
                    about?.let { Text(it.text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge) }
                    // Its licence asks for the source to be named.
                    about?.page?.let { page -> TextButton({ links.openUri(page) }, Modifier.testTag("article")) { Text(stringResource(R.string.from_wikipedia)) } }
                }
            }
        }
        if (isCovering) ModalBottomSheet({ isCovering = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                PhotoField(model, item.cover, tileOf(item.kind, item.platform), coverSearch(item.title, item.kind, item.platform), sample = null) { photo ->
                    isCovering = false
                    scope.launch { model.setCover(id, photo) }
                }
            }
        }
        if (isPickingEdition) BookMatchSheet(model, id, onDismiss = { isPickingEdition = false })
        item.copies.firstOrNull { it.id == buying }?.let { copy ->
            BoughtSheet(item.title, item.kind, copy.completeness, { buying = null }) { completeness, paid -> onBuy(copy.id, completeness, paid) }
        }
        item.copies.firstOrNull { it.id == selling }?.let { copy ->
            SoldSheet(item.title, copy.paid?.currency, { selling = null }) { price -> onSell(copy.id, price) }
        }
    }
}

@Composable
private fun Head(item: ItemDetail, covers: Covers) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        BigCover(item, covers)
        Text(
            item.title, Modifier.padding(top = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        originOf(item.kind, item.platform, item.author)?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PlatformTile(tileOf(item.kind, item.platform), size = 24.dp)
                Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The title is right below, so the picture says nothing to TalkBack. */
@Composable
private fun BigCover(item: ItemDetail, covers: Covers) {
    val isSealed = item.copies.any { copy -> copy.status == CopyStatus.Owned && copy.completeness.isSealed(item.kind) }
    val name = item.cover
    if (name == null) return PlainBigCover(item, isSealed)
    BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp), Alignment.Center) {
        val pixels = with(LocalDensity.current) { 300.dp.roundToPx() }
        val picture by produceState(covers.cached(name, pixels), name) { if (value == null) value = covers.load(name, pixels) }
        picture?.let {
            val ratio = it.width.toFloat() / it.height
            val height = minOf(maxHeight, maxWidth / ratio)
            Image(it, null, Modifier.height(height).aspectRatio(ratio).clip(RoundedCornerShape(6.dp)).plasticShine(isSealed))
        } ?: PlainBigCover(item, isSealed)
    }
}

@Composable
private fun PlainBigCover(item: ItemDetail, isSealed: Boolean) {
    Surface(Modifier.size(160.dp).clip(RoundedCornerShape(6.dp)).plasticShine(isSealed), RoundedCornerShape(6.dp), MaterialTheme.colorScheme.surfaceContainerHighest) {
        Box(contentAlignment = Alignment.Center) { PlatformTile(tileOf(item.kind, item.platform), size = 72.dp) }
    }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Copy(
    copy: CopyDetail, kind: ItemKind, value: ItemValue?,
    onBuy: (() -> Unit)? = null, onSell: (() -> Unit)? = null, onKeep: (() -> Unit)? = null, onEdit: () -> Unit,
) {
    val language = LocalConfiguration.current.locales[0]
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
        MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp)) {
            copy.completeness?.let { Fact(kind.completenessName, stringResource(it.label(kind))) }
            val worn = listOf(
                copy.conditions.item to R.string.condition_item, copy.conditions.box to R.string.condition_box,
                copy.conditions.manual to R.string.condition_manual, copy.conditions.other to R.string.condition_other,
            ).mapNotNull { (grade, text) -> grade?.let { stringResource(text, it) } }
            if (worn.isNotEmpty()) Fact(R.string.condition, worn.joinToString(", "))
            copy.paid?.let { Fact(R.string.price_paid, Region.format(it, language)) }
            copy.sold?.takeIf { copy.status == CopyStatus.Sold }?.let { Fact(R.string.price_sold, Region.format(it, language)) }
            value?.let { Value(it) }
            copy.place?.takeIf { it.isNotBlank() }?.let { Fact(R.string.place, it) }
            copy.addedOn?.let { Fact(R.string.added_on, Region.format(it, language)) }
            copy.tags?.takeIf { it.isNotBlank() }?.let { Fact(R.string.tags, it) }
            copy.notes?.takeIf { it.isNotBlank() }?.let { Fact(R.string.notes, it) }
            FlowRow(Modifier.fillMaxWidth(), Arrangement.End) {
                if (value == null && copy.status == CopyStatus.Owned) TextButton(onEdit) { Text(stringResource(R.string.add_value)) }
                TextButton(onEdit, Modifier.testTag("edit")) { Text(stringResource(R.string.edit)) }
                onBuy?.let { TextButton(it, Modifier.testTag("item-bought")) { Text(stringResource(R.string.bought_it)) } }
                onSell?.let { TextButton(it, Modifier.testTag("item-sold")) { Text(stringResource(R.string.sold_it)) } }
                onKeep?.let { TextButton(it, Modifier.testTag("item-keep")) { Text(stringResource(R.string.keep_it)) } }
            }
        }
    }
}

@Composable
private fun Value(value: ItemValue) {
    val language = LocalConfiguration.current.locales[0]
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.value), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(if (value.isImported) R.string.value_imported else R.string.value_typed, Region.format(value.asOf, language)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(shape = RoundedCornerShape(6.dp), color = Sticker, contentColor = OnSticker) {
            Text(
                Region.format(value.money, language), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Fact(name: Int, fact: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp)) {
        Text(stringResource(name), Modifier.weight(2f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fact, Modifier.weight(3f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
    }
}

/** The ones Collecium finds have a name in each language. Any other stays as it is. */
@Composable
private fun bookGenres(genres: String): String = genres.split("; ").map { name -> genreNames[name]?.let { stringResource(it) } ?: name }.joinToString(", ")

private val genreNames = mapOf(
    "Fantasy" to R.string.genre_fantasy, "Science Fiction" to R.string.genre_science_fiction, "Mystery" to R.string.genre_mystery, "Thriller" to R.string.genre_thriller,
    "Horror" to R.string.genre_horror, "Romance" to R.string.genre_romance, "Historical Fiction" to R.string.genre_historical_fiction, "Comics" to R.string.genre_comics,
    "Children’s Books" to R.string.genre_children, "Short Stories" to R.string.genre_short_stories, "Poetry" to R.string.genre_poetry, "Theater" to R.string.genre_theater,
    "Humor" to R.string.genre_humor, "Biography" to R.string.genre_biography, "History" to R.string.genre_history, "Science" to R.string.genre_science,
    "Philosophy" to R.string.genre_philosophy, "Psychology" to R.string.genre_psychology, "Religion" to R.string.genre_religion, "Art" to R.string.genre_art,
    "Cooking" to R.string.genre_cooking, "Travel" to R.string.genre_travel, "Business" to R.string.genre_business, "Self-Help" to R.string.genre_self_help,
    "Computers" to R.string.genre_computers,
)

fun Completeness.label(kind: ItemKind): Int = when (this) {
    Completeness.Loose -> R.string.loose
    Completeness.Complete -> if (kind == ItemKind.Book) R.string.used else R.string.complete
    Completeness.New -> R.string.new_copy
    Completeness.Digital -> if (kind == ItemKind.Book) R.string.ebook else R.string.digital
}

/** What [Completeness] is called: a book is new or used. */
val ItemKind.completenessName: Int get() = if (this == ItemKind.Book) R.string.new_or_used else R.string.completeness

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookMatchSheet(model: LibraryModel, itemId: String, onDismiss: () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf<List<BookCandidate>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(itemId) {
        try {
            candidates = model.books.candidates(itemId, language)
        } catch (_: IOException) {
            failed = true
        }
        isLoading = false
    }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.choose_edition_title), style = MaterialTheme.typography.titleLarge)
            when {
                isLoading -> Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.looking_up_editions), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                failed -> Text(stringResource(R.string.book_services_offline), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                candidates.isEmpty() -> Text(stringResource(R.string.no_matching_editions), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                else -> LazyColumn(Modifier.fillMaxWidth().height(420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(candidates, key = { it.id }) { candidate ->
                        Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
                                CandidateCover(candidate.cover, model.covers)
                                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                                    Text(candidate.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val meta = listOfNotNull(candidate.author, candidate.publisher, candidate.year?.toString(), candidate.pages?.let { "$it p." }, candidate.source).joinToString(" · ")
                                    if (meta.isNotEmpty()) {
                                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    candidate.summary?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button({
                                            scope.launch {
                                                model.books.apply(itemId, candidate, coverOnly = false)
                                                onDismiss()
                                            }
                                        }) { Text(stringResource(R.string.use_edition)) }
                                        if (candidate.cover != null) {
                                            OutlinedButton({
                                                scope.launch {
                                                    model.books.apply(itemId, candidate, coverOnly = true)
                                                    onDismiss()
                                                }
                                            }) { Text(stringResource(R.string.cover_only)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateCover(name: String?, covers: Covers) {
    val picture by produceState(name?.let { covers.cached(it, 160) }, name) {
        if (value == null && name != null) value = covers.load(name, 160)
    }
    Box(Modifier.size(width = 56.dp, height = 82.dp).clip(RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        val loaded = picture
        if (loaded != null) {
            Image(loaded, contentDescription = null, modifier = Modifier.size(width = 56.dp, height = 82.dp), contentScale = ContentScale.Crop)
        } else {
            Surface(Modifier.size(width = 56.dp, height = 82.dp), RoundedCornerShape(6.dp), MaterialTheme.colorScheme.surfaceVariant) {}
        }
    }
}
