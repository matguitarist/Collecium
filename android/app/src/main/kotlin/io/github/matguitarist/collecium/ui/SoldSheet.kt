package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Amount
import io.github.matguitarist.collecium.data.Money
import io.github.matguitarist.collecium.data.Region

/** What a copy was sold for, which can be left out. [paidIn]: the currency of the price paid, which a copy keeps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoldSheet(title: String, paidIn: String?, onClose: () -> Unit, onSell: (Money?) -> Unit) =
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val price = rememberTextFieldState()
        var currency by rememberSaveable { mutableStateOf(paidIn ?: Region.currency) }
        var tries by rememberSaveable { mutableIntStateOf(0) }
        val typed = price.text.toString().trim()
        val cents = Amount.cents(typed)
        val isWrong = typed.isNotEmpty() && cents == null
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp).testTag("sold-sheet"),
            Arrangement.spacedBy(16.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            MoneyField(
                R.string.price_sold, price, currency, if (paidIn == null) { { currency = it } } else null, tries.takeIf { isWrong } ?: 0,
                R.string.sold_help, "sold-price",
            )
            Button({
                tries++
                if (!isWrong) {
                    onClose()
                    onSell(cents?.let { Money(it, currency) })
                }
            }, Modifier.fillMaxWidth().testTag("sell")) { Text(stringResource(R.string.mark_sold)) }
        }
    }
