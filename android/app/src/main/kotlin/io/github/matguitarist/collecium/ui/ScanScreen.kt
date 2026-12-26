package io.github.matguitarist.collecium.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.matguitarist.androidlib.barcode.BarcodeCamera
import io.github.matguitarist.androidlib.barcode.Gtin
import io.github.matguitarist.collecium.R
import io.github.matguitarist.collecium.data.LibraryModel
import io.github.matguitarist.collecium.data.Scan
import io.github.matguitarist.collecium.scanning.Lookups
import java.util.Date

/**
 * Box after box in front of the camera, each added on its own; what became of them is listed below. [showsCamera] is
 * false in snapshots, which never film the room.
 */
@Composable
fun ScanScreen(model: LibraryModel, showsCamera: Boolean, onBack: () -> Unit, onItem: (String) -> Unit, onFind: (Scan) -> Unit, onSearch: (String) -> Unit) {
    val isChecking by model.isChecking.collectAsStateWithLifecycle()
    val check by model.check.collectAsStateWithLifecycle()
    fun onCode(code: String) = if (isChecking) model.check(code) else model.scan(code)
    val context = LocalContext.current
    val touch = LocalHapticFeedback.current
    val scans by model.scans.collectAsStateWithLifecycle()
    fun isAllowed() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var isCameraAllowed by remember { mutableStateOf(isAllowed()) }
    var isTyping by rememberSaveable { mutableStateOf(false) }
    var isLightOn by remember { mutableStateOf(false) }
    var wasAsked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isCameraAllowed = it; wasAsked = true }
    LaunchedEffect(Unit) { if (showsCamera && !isCameraAllowed && !wasAsked) ask.launch(Manifest.permission.CAMERA) }
    // Back from Settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isCameraAllowed = isAllowed() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            if (!showsCamera) Unit
            else if (isCameraAllowed) BarcodeCamera({ code ->
                touch.performHapticFeedback(HapticFeedbackType.Confirm)
                onCode(code)
            }, Modifier.fillMaxSize(), isLightOn)
            else if (wasAsked) CameraNeeded { ask.launch(Manifest.permission.CAMERA) }
            Column(Modifier.statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Box(Modifier.weight(1f))
                    if (isCameraAllowed || !showsCamera) FilledTonalIconButton({ isLightOn = !isLightOn }) {
                        if (isLightOn) Icon(Icons.Rounded.FlashOff, stringResource(R.string.light_off))
                        else Icon(Icons.Rounded.FlashOn, stringResource(R.string.light_on))
                    }
                    FilledTonalIconButton({ isTyping = true }, Modifier.testTag("type")) { Icon(Icons.Rounded.Keyboard, stringResource(R.string.type_barcode)) }
                }
                SingleChoiceSegmentedButtonRow {
                    val colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surface)
                    SegmentedButton(!isChecking, { model.setChecking(false) }, SegmentedButtonDefaults.itemShape(0, 2), Modifier.testTag("mode-add"), colors = colors) {
                        Text(stringResource(R.string.mode_add))
                    }
                    SegmentedButton(isChecking, { model.setChecking(true) }, SegmentedButtonDefaults.itemShape(1, 2), Modifier.testTag("mode-check"), colors = colors) {
                        Text(stringResource(R.string.mode_check))
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth().then(if (if (isChecking) check == null else scans.isEmpty()) Modifier else Modifier.weight(1f))) {
            if (isChecking) CheckPanel(check, model, onItem, onSearch)
            else if (scans.isEmpty()) Text(
                stringResource(R.string.scan_hint), Modifier.navigationBarsPadding().padding(24.dp), style = MaterialTheme.typography.titleMedium,
            ) else Scans(model, scans, onItem, onFind)
        }
    }
    if (isTyping) TypeBarcode({ isTyping = false }) { isTyping = false; onCode(it) }
}

@Composable
private fun Scans(model: LibraryModel, scans: List<Scan>, onItem: (String) -> Unit, onFind: (Scan) -> Unit) {
    val context = LocalContext.current
    val isOnline = isOnline()
    val waiting = if (!isOnline) stringResource(R.string.scan_offline) else Lookups.pausedUntil(context)?.let {
        stringResource(R.string.scan_paused, DateFormat.getTimeFormat(context).format(Date(it)))
    } ?: stringResource(R.string.scan_waiting)
    val list = rememberLazyListState()
    // The last box scanned is the one looked for.
    LaunchedEffect(scans.first().id) { list.animateScrollToItem(0) }
    LazyColumn(
        Modifier.navigationBarsPadding().testTag("scans"), list,
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(scans, key = { it.id }) { scan -> ScanCard(scan, model, waiting, isLast = scan == scans.first(), onItem, onFind) }
    }
}

@Composable
private fun CameraNeeded(onAsk: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // Refused for good: Android doesn't ask any more, only Settings can change it.
    val canAsk = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(stringResource(R.string.camera_needed), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        if (canAsk) Button(onAsk) { Text(stringResource(R.string.allow_camera)) }
        else Button({
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }) { Text(stringResource(R.string.open_settings)) }
    }
}

@Composable
private fun TypeBarcode(onClose: () -> Unit, onCode: (String) -> Unit) {
    val text = rememberTextFieldState()
    // The number refused, until it's changed.
    var refused by rememberSaveable { mutableStateOf<String?>(null) }
    val isWrong = refused == text.text.toString()
    AlertDialog(
        onClose, title = { Text(stringResource(R.string.type_barcode)) },
        text = {
            OutlinedTextField(
                text, Modifier.testTag("barcode"), label = { Text(stringResource(R.string.barcode)) }, lineLimits = TextFieldLineLimits.SingleLine,
                isError = isWrong, supportingText = if (isWrong) ({ Text(stringResource(R.string.barcode_wrong)) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton({ Gtin.normalized(text.text.toString())?.let(onCode) ?: run { refused = text.text.toString() } }, Modifier.testTag("lookup")) { Text(stringResource(R.string.look_up)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun isOnline(): Boolean {
    val manager = LocalContext.current.getSystemService(ConnectivityManager::class.java)
    var isOnline by remember { mutableStateOf(manager.activeNetwork != null) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { isOnline = true }
            override fun onLost(network: Network) { isOnline = false }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return isOnline
}
