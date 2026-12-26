package io.github.matguitarist.collecium.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Amount
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.Conditions
import io.github.matguitarist.collecium.data.CopyDetail
import io.github.matguitarist.collecium.data.CopyEdit
import io.github.matguitarist.collecium.data.CopyStatus
import io.github.matguitarist.collecium.data.ItemDetail
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Money
import io.github.matguitarist.collecium.data.Part
import io.github.matguitarist.collecium.data.Region
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Everything about one copy, or about one more of the same item when [copyId] is null. Nothing is kept before Save. */
@Composable
fun EditCopyScreen(model: LibraryModel, itemId: String, copyId: String?, onDone: () -> Unit, onDelete: (String) -> Unit) {
    val item by produceState<ItemDetail?>(null, itemId) { value = model.item(itemId) }
    val now = item ?: return
    val copy = now.copies.firstOrNull { it.id == copyId }
    if (copyId == null || copy != null) Form(model, now, copy, onDone, onDelete)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Form(model: LibraryModel, item: ItemDetail, copy: CopyDetail?, onDone: () -> Unit, onDelete: (String) -> Unit) {
    val language = LocalConfiguration.current.locales[0]
    fun valueText(kind: Completeness?) = item.values[kind]?.let { Amount.text(it.money.cents, language) }.orEmpty()
    fun valueCurrency(kind: Completeness?) = item.values[kind]?.money?.currency ?: copy?.paid?.currency ?: Region.currency
    val firstDay = if (copy == null) LocalDate.now() else copy.addedOn
    val firstPaid = copy?.paid?.let { Amount.text(it.cents, language) }.orEmpty()
    val isSold = copy?.status == CopyStatus.Sold
    val firstSold = copy?.sold?.takeIf { isSold }?.let { Amount.text(it.cents, language) }.orEmpty()
    // Both prices of a copy are in one currency.
    val firstPaidCurrency = (copy?.paid ?: copy?.sold)?.currency ?: Region.currency

    var completeness by rememberSaveable { mutableStateOf(copy?.completeness) }
    var conditions by rememberSaveable(stateSaver = ConditionsSaver) { mutableStateOf(copy?.conditions ?: Conditions()) }
    val paid = rememberTextFieldState(firstPaid)
    val sold = rememberTextFieldState(firstSold)
    var paidCurrency by rememberSaveable { mutableStateOf(firstPaidCurrency) }
    val value = rememberTextFieldState(valueText(completeness))
    var valueCurrency by rememberSaveable { mutableStateOf(valueCurrency(completeness)) }
    var addedOn by rememberSaveable { mutableStateOf(firstDay) }
    val place = rememberTextFieldState(copy?.place.orEmpty())
    val tags = rememberTextFieldState(copy?.tags.orEmpty())
    val notes = rememberTextFieldState(copy?.notes.orEmpty())
    // How many times Save was tried: what's wrong shows from the first.
    var tries by rememberSaveable { mutableIntStateOf(0) }
    var isAsking by rememberSaveable { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // An untouched value isn't written again: it keeps its source and its date.
    val isValueChanged = completeness != null && (value.typed != valueText(completeness) || (value.typed.isNotEmpty() && valueCurrency != valueCurrency(completeness)))
    val isPaidChanged = paid.typed != firstPaid || (paid.typed.isNotEmpty() && paidCurrency != firstPaidCurrency)
    val isSoldChanged = sold.typed != firstSold || (sold.typed.isNotEmpty() && paidCurrency != firstPaidCurrency)
    val isChanged = completeness != copy?.completeness || conditions != (copy?.conditions ?: Conditions()) || isPaidChanged || isSoldChanged || isValueChanged ||
        addedOn != firstDay || place.typed != copy?.place.orEmpty() || tags.typed != copy?.tags.orEmpty() || notes.typed != copy?.notes.orEmpty()
    val isPaidWrong = paid.typed.isNotEmpty() && Amount.cents(paid.typed) == null
    val isSoldWrong = sold.typed.isNotEmpty() && Amount.cents(sold.typed) == null
    val isValueWrong = completeness != null && value.typed.isNotEmpty() && Amount.cents(value.typed) == null

    fun choose(kind: Completeness?) {
        // The value is of a copy like this one: another completeness has its own, unless one was just typed.
        if (!isValueChanged) {
            value.setTextAndPlaceCursorAtEnd(valueText(kind))
            valueCurrency = valueCurrency(kind)
        }
        completeness = kind
    }
    fun save() {
        tries++
        if (isPaidWrong || isSoldWrong || isValueWrong || isSaving) return
        isSaving = true
        val edit = CopyEdit(
            completeness, if (completeness == copy?.completeness) conditions else conditions.only(Part.of(completeness, item.kind)),
            Amount.cents(paid.typed)?.let { Money(it, paidCurrency) }, addedOn, place.typed, tags.typed, notes.typed,
            sold = Amount.cents(sold.typed)?.let { Money(it, paidCurrency) }, isSold = isSold,
        )
        scope.launch {
            model.save(item.id, copy?.id, edit, Amount.cents(value.typed)?.let { Money(it, valueCurrency) }, isValueChanged)
            onDone()
        }
    }
    fun leave() = if (isChanged) isAsking = true else onDone()
    BackHandler(isChanged) { isAsking = true }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(if (copy == null) R.string.one_more else R.string.edit)) },
            navigationIcon = { IconButton(::leave, Modifier.testTag("close")) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
            actions = { TextButton(::save, Modifier.testTag("save")) { Text(stringResource(R.string.save)) } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(item.title, style = MaterialTheme.typography.titleLarge)
                originOf(item.kind, item.platform, item.author)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Column {
                Title(item.kind.completenessName)
                CompletenessChips(completeness, item.kind, ::choose)
            }
            // Only what comes with it, and what was graded before.
            val parts = Part.entries.filter { it in Part.of(completeness, item.kind) || conditions[it] != null }
            if (parts.isNotEmpty()) Column {
                Title(R.string.condition)
                for (part in parts) Grade(part, conditions[part]) { conditions = conditions.with(part, it) }
            }
            MoneyField(R.string.price_paid, paid, paidCurrency, { paidCurrency = it }, tries.takeIf { isPaidWrong } ?: 0, null, "paid")
            if (isSold) MoneyField(R.string.price_sold, sold, paidCurrency, { paidCurrency = it }, tries.takeIf { isSoldWrong } ?: 0, null, "sold")
            // A value is for copies like this one, so what came with it has to be known.
            if (completeness == null) Text(stringResource(R.string.value_needs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else MoneyField(R.string.value, value, valueCurrency, { valueCurrency = it }, tries.takeIf { isValueWrong } ?: 0, R.string.value_help, "value")
            DayField(addedOn) { addedOn = it }
            Line(place, R.string.place, "place")
            Line(tags, R.string.tags, "tags", R.string.tags_help)
            OutlinedTextField(notes, Modifier.fillMaxWidth().testTag("notes"), label = { Text(stringResource(R.string.notes)) }, lineLimits = TextFieldLineLimits.MultiLine(3, 10))
            if (copy != null) TextButton(
                { onDelete(copy.id) }, Modifier.testTag("delete"), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.delete_copy)) }
        }
    }
    if (isAsking) AlertDialog(
        { isAsking = false }, title = { Text(stringResource(R.string.discard_title)) },
        confirmButton = { TextButton({ isAsking = false; onDone() }) { Text(stringResource(R.string.discard)) } },
        dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.keep_editing)) } },
    )
}

private val TextFieldState.typed: String get() = text.toString().trim()

@Composable
private fun Title(text: Int) = Text(
    stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Line(state: TextFieldState, label: Int, tag: String, help: Int? = null) = OutlinedTextField(
    state, Modifier.fillMaxWidth().testTag(tag), label = { Text(stringResource(label)) },
    supportingText = help?.let { { Text(stringResource(it)) } }, lineLimits = TextFieldLineLimits.SingleLine,
)
