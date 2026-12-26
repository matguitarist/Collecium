package io.github.matguitarist.collecium.ui

import android.content.ClipData
import android.content.ClipDescription
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.matguitarist.androidlib.sync.SyncBucketKey
import io.github.matguitarist.androidlib.sync.SyncKeeper
import io.github.matguitarist.androidlib.sync.SyncKeeper.Place
import io.github.matguitarist.androidlib.sync.SyncKeeper.Status
import io.github.matguitarist.androidlib.sync.SyncProblem
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.Region
import kotlinx.coroutines.launch

/** What the page asks for. */
class SyncActions(
    val onSignIn: () -> Unit, val onCheck: (SyncBucketKey) -> Unit, val onFinish: (String) -> Unit, val onCancel: () -> Unit, val onSync: () -> Unit,
    val onTurnOff: () -> Unit,
)

/** One collection on all the person's devices. [offersDrive]: with their Google account, which needs nothing else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(state: SyncKeeper.State, offersDrive: Boolean, actions: SyncActions, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.sync)) },
            navigationIcon = { IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp).testTag("sync"),
            Arrangement.spacedBy(16.dp),
        ) {
            if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.problem?.let {
                Text(words(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
            }
            if (state.isOn) SyncOn(state, actions) else SyncOff(state, offersDrive, actions)
        }
    }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun Detail(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun SyncOff(state: SyncKeeper.State, offersDrive: Boolean, actions: SyncActions) {
    if (offersDrive && state.setup == null) Group {
        Text(stringResource(R.string.sync_drive), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.sync_drive_detail), style = MaterialTheme.typography.bodyLarge)
        Detail(stringResource(R.string.sync_drive_privacy))
        Button(actions.onSignIn, Modifier.testTag("sign-in"), enabled = !state.isWorking) { Text(stringResource(R.string.sync_sign_in)) }
    }
    // The only choice is open. After Google Drive, it's for those who look for it.
    var isOpen by rememberSaveable { mutableStateOf(!offersDrive) }
    val setup = state.setup
    when {
        setup != null -> Passphrase(setup.isNew, state.isWorking, actions)
        isOpen -> Bucket(state.isWorking, actions)
        else -> TextButton({ isOpen = true }, Modifier.testTag("own-storage")) { Text(stringResource(R.string.sync_own)) }
    }
}

@Composable
private fun Field(state: TextFieldState, label: Int, tag: String, detail: Int? = null) = OutlinedTextField(
    state, Modifier.fillMaxWidth().testTag(tag), label = { Text(stringResource(label)) }, lineLimits = TextFieldLineLimits.SingleLine,
    supportingText = detail?.let { { Text(stringResource(it)) } },
)

@Composable
private fun Bucket(isWorking: Boolean, actions: SyncActions) {
    // Secrets, both: they aren't kept with the page's state.
    val key = remember { TextFieldState() }
    val secret = remember { TextFieldState() }
    val address = rememberTextFieldState()
    val bucket = rememberTextFieldState()
    val accessKey = rememberTextFieldState()
    fun text(field: TextFieldState) = field.text.toString()
    // One that can't be read is one that can't be used, and says so.
    val typed = SyncBucketKey.parse(text(key)) ?: SyncBucketKey.make(text(address), bucket = text(bucket), accessKey = text(accessKey), secret = text(secret))
    Text(stringResource(R.string.sync_own), style = MaterialTheme.typography.titleMedium)
    Detail(stringResource(R.string.sync_own_detail))
    Field(key, R.string.sync_key, "sync-key", R.string.sync_key_from)
    if (key.text.isEmpty()) {
        Field(address, R.string.sync_address, "sync-address")
        Field(bucket, R.string.sync_bucket, "sync-bucket")
        Field(accessKey, R.string.sync_access_key, "sync-access-key")
        OutlinedSecureTextField(secret, Modifier.fillMaxWidth().testTag("sync-secret"), label = { Text(stringResource(R.string.sync_secret)) })
    }
    Button({ actions.onCheck(typed) }, Modifier.testTag("continue"), enabled = !isWorking && (key.text.isNotEmpty() || typed.isUsable)) { Text(stringResource(R.string.sync_continue)) }
}

@Composable
private fun Passphrase(isNew: Boolean, isWorking: Boolean, actions: SyncActions) {
    val first = remember { TextFieldState() }
    val again = remember { TextFieldState() }
    OutlinedSecureTextField(
        first, Modifier.fillMaxWidth().testTag("passphrase"), label = { Text(stringResource(if (isNew) R.string.sync_new_passphrase else R.string.sync_passphrase)) },
    )
    if (isNew) OutlinedSecureTextField(again, Modifier.fillMaxWidth().testTag("again"), label = { Text(stringResource(R.string.sync_again)) })
    Detail(if (isNew) stringResource(R.string.sync_new_passphrase_detail, SyncKeeper.SHORTEST_PASSPHRASE) else stringResource(R.string.sync_passphrase_detail))
    val typed = first.text.toString()
    val isReady = if (isNew) typed.length >= SyncKeeper.SHORTEST_PASSPHRASE && typed == again.text.toString() else typed.isNotEmpty()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ actions.onFinish(typed) }, Modifier.testTag("turn-on"), enabled = isReady && !isWorking) { Text(stringResource(R.string.sync_turn_on)) }
        TextButton(actions.onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun SyncOn(state: SyncKeeper.State, actions: SyncActions) {
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val key = (state.place as? Place.Bucket)?.key
    val needsSignIn = key == null && state.status == Status.Stopped(SyncProblem.SignedOut)
    Group {
        Text(key?.displayName ?: stringResource(R.string.sync_drive), style = MaterialTheme.typography.titleMedium)
        Text(
            words(state.status), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge,
            color = if (state.status is Status.Stopped) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (needsSignIn) Button(actions.onSignIn, Modifier.testTag("sign-in"), enabled = !state.isWorking) { Text(stringResource(R.string.sync_sign_in)) }
        else Button(actions.onSync, Modifier.testTag("sync-now"), enabled = state.status != Status.Syncing) { Text(stringResource(R.string.sync_now)) }
    }
    if (key != null) Group {
        Text(stringResource(R.string.sync_key), style = MaterialTheme.typography.titleMedium)
        Detail(stringResource(R.string.sync_key_detail))
        TextButton({
            scope.launch {
                // Marked as a secret, Android doesn't show it as it's copied.
                val clip = ClipData.newPlainText("", key.text)
                clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                clipboard.setClipEntry(ClipEntry(clip))
            }
        }, Modifier.testTag("copy-key")) { Text(stringResource(R.string.sync_copy)) }
    }
    TextButton({ isLeaving = true }, Modifier.testTag("turn-off")) { Text(stringResource(R.string.sync_turn_off)) }
    if (isLeaving) AlertDialog(
        { isLeaving = false }, title = { Text(stringResource(R.string.sync_turn_off_title)) }, text = { Text(stringResource(R.string.sync_turn_off_body)) },
        confirmButton = { TextButton({ isLeaving = false; actions.onTurnOff() }, Modifier.testTag("confirm")) { Text(stringResource(R.string.sync_turn_off)) } },
        dismissButton = { TextButton({ isLeaving = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun words(status: Status): String = when (status) {
    Status.Off -> ""
    Status.Syncing -> stringResource(R.string.sync_syncing)
    is Status.UpToDate -> stringResource(R.string.sync_up_to_date, Region.format(status.at, LocalConfiguration.current.locales[0]))
    Status.Waiting -> stringResource(R.string.sync_waiting)
    is Status.Stopped -> words(status.problem)
}

@Composable
private fun words(problem: SyncProblem): String = when (problem) {
    SyncProblem.Offline -> stringResource(R.string.sync_offline)
    SyncProblem.SignedOut -> stringResource(R.string.sync_signed_out)
    SyncProblem.WrongPassphrase -> stringResource(R.string.sync_wrong_passphrase)
    SyncProblem.WrongKey -> stringResource(R.string.sync_wrong_key)
    SyncProblem.NotAllowed -> stringResource(R.string.sync_not_allowed)
    SyncProblem.NoBucket -> stringResource(R.string.sync_no_bucket)
    SyncProblem.ClockOff -> stringResource(R.string.sync_clock_off)
    SyncProblem.Full -> stringResource(R.string.sync_full)
    SyncProblem.AlreadyThere -> stringResource(R.string.sync_already_there)
    SyncProblem.NoVault -> stringResource(R.string.sync_no_vault)
    is SyncProblem.UnreadableFile -> stringResource(R.string.sync_unreadable)
    SyncProblem.NewerFormat -> stringResource(R.string.sync_newer)
    is SyncProblem.Unexpected -> stringResource(R.string.sync_unexpected, problem.status, problem.reason)
}
