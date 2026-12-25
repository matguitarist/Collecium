package io.github.matguitarist.collecium.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.catalog.CatalogFailure
import io.github.matguitarist.collecium.catalog.CatalogInfo
import io.github.matguitarist.collecium.catalog.CatalogState
import io.github.matguitarist.collecium.catalog.CatalogWorker
import java.text.NumberFormat

@Composable
fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** What the catalog is doing, in words, with a bar when its length is known. Nothing when there's nothing to say. */
@Composable
fun CatalogStatus(state: CatalogState, info: CatalogInfo?, onCancel: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (state == CatalogState.Idle && info == null) return
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state) {
                CatalogState.Idle -> info?.let { Ready(it) }
                CatalogState.Waiting -> Title(stringResource(R.string.catalog_waiting))
                is CatalogState.Downloading -> Working(
                    stringResource(R.string.catalog_downloading), "${size(state.received)} / ${size(state.total)}",
                    state.received.toFloat() / state.total,
                )
                is CatalogState.Reading -> Working(
                    stringResource(R.string.catalog_reading),
                    NumberFormat.getPercentInstance(LocalLocale.current.platformLocale).format(state.fraction), state.fraction,
                )
                is CatalogState.Failed -> Title(
                    when (state.reason) {
                        CatalogFailure.Network -> stringResource(R.string.error_network)
                        CatalogFailure.Space -> stringResource(R.string.error_space, size(CatalogWorker.ROOM))
                        CatalogFailure.Unreadable -> stringResource(R.string.error_catalog)
                    }
                )
            }
            if (state.isBusy) TextButton(onCancel, Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            if (state is CatalogState.Failed) TextButton(onRetry, Modifier.align(Alignment.End)) { Text(stringResource(R.string.try_again)) }
        }
    }
}

@Composable
private fun Title(text: String) = Text(
    text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium,
)

@Composable
private fun Detail(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Working(title: String, detail: String, fraction: Float) {
    Title(title)
    LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    Detail(detail)
    Detail(stringResource(R.string.catalog_leave))
}

@Composable
private fun Ready(info: CatalogInfo) {
    val number = NumberFormat.getIntegerInstance(LocalLocale.current.platformLocale).format(info.games)
    Title(stringResource(R.string.catalog_ready))
    Column(Modifier.padding(bottom = 8.dp)) {
        Detail("${pluralStringResource(R.plurals.catalog_games, info.games, number)} · ${size(info.bytes)}")
    }
}
