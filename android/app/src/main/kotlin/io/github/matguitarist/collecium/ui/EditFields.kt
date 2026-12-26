package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Completeness
import io.github.matguitarist.collecium.data.Conditions
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.Part
import io.github.matguitarist.collecium.data.Region
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

/** Those offered first. */
val CURRENCIES = listOf("CAD", "USD", "EUR", "GBP", "JPY")

val ConditionsSaver = Saver<Conditions, List<Int>>(
    save = { all -> Part.entries.map { all[it] ?: 0 } },
    restore = { grades -> Part.entries.foldIndexed(Conditions()) { index, all, part -> all.with(part, grades[index].takeIf { it > 0 }) } },
)

private val Part.label: Int
    get() = when (this) {
        Part.Item -> R.string.part_item
        Part.Box -> R.string.part_box
        Part.Manual -> R.string.part_manual
        Part.Other -> R.string.part_other
    }

/** Tapping the one chosen takes it off: what came with a copy may not be known. */
@Composable
fun CompletenessChips(chosen: Completeness?, of: ItemKind, onChoose: (Completeness?) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (kind in Completeness.of(of)) {
        FilterChip(kind == chosen, { onChoose(if (kind == chosen) null else kind) }, { Text(stringResource(kind.label(of))) })
    }
}

/** One part's condition, from 1 to 5. All the way to the left it isn't graded. */
@Composable
fun Grade(part: Part, grade: Int?, onGrade: (Int?) -> Unit) {
    val name = stringResource(part.label)
    val words = grade?.let { stringResource(R.string.grade, it) } ?: stringResource(R.string.not_graded)
    Column {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(words, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            (grade ?: 0).toFloat(), { onGrade(it.roundToInt().takeIf { value -> value > 0 }) },
            Modifier.testTag("grade-${part.name}").semantics { contentDescription = name; stateDescription = words },
            valueRange = 0f..5f, steps = 4,
        )
    }
}

/** Without [onCurrency], the currency is settled. [wrongTries]: how many times Save refused this amount. Each one brings the field and what's wrong into view. */
@Composable
fun MoneyField(label: Int, amount: TextFieldState, currency: String, onCurrency: ((String) -> Unit)?, wrongTries: Int, help: Int?, tag: String) {
    val isWrong = wrongTries > 0
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(wrongTries) {
        if (wrongTries == 0) return@LaunchedEffect
        // Once the message is laid out.
        withFrameNanos {}
        withFrameNanos {}
        view.bringIntoView()
    }
    val under = if (isWrong) R.string.amount_wrong else help
    OutlinedTextField(
        amount, Modifier.fillMaxWidth().bringIntoViewRequester(view).testTag(tag), label = { Text(stringResource(label)) }, isError = isWrong,
        supportingText = under?.let { { Text(stringResource(it)) } }, trailingIcon = { if (onCurrency == null) Text(currency, Modifier.padding(end = 12.dp)) else Currency(currency, onCurrency) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), lineLimits = TextFieldLineLimits.SingleLine,
    )
}

@Composable
private fun Currency(code: String, onCurrency: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val name = stringResource(R.string.currency)
    Box {
        TextButton({ isOpen = true }, Modifier.semantics { contentDescription = name; stateDescription = code }) { Text(code) }
        DropdownMenu(isOpen, { isOpen = false }) {
            for (other in (listOf(code, Region.currency) + CURRENCIES).distinct()) {
                DropdownMenuItem({ Text(other) }, { isOpen = false; onCurrency(other) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayField(day: LocalDate?, onDay: (LocalDate?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val language = LocalConfiguration.current.locales[0]
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(R.string.added_on), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton({ isOpen = true }, Modifier.testTag("day")) {
            Icon(Icons.Rounded.CalendarMonth, null)
            Text("  " + (day?.let { Region.format(it, language) } ?: stringResource(R.string.no_date)))
        }
    }
    if (!isOpen) return
    // The picker counts in UTC days.
    val picker = rememberDatePickerState(day?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
    DatePickerDialog(
        { isOpen = false },
        confirmButton = {
            TextButton({
                isOpen = false
                onDay(picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() })
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton({ isOpen = false; onDay(null) }) { Text(stringResource(R.string.clear)) } },
    ) { DatePicker(picker) }
}
