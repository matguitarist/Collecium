package io.github.matguitarist.collecium.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.matguitarist.collecium.R

enum class Tab { Collection, Scan, Wishlist }

/** Where people come back to. Scan opens the camera over everything, so it's never the one chosen. */
@Composable
fun Tabs(current: Tab, onTab: (Tab) -> Unit) = NavigationBar {
    for (tab in Tab.entries) {
        val (icon, label) = when (tab) {
            Tab.Collection -> Icons.Rounded.Apps to R.string.collection
            Tab.Scan -> Icons.Rounded.QrCodeScanner to R.string.scan
            Tab.Wishlist -> Icons.Rounded.Favorite to R.string.tab_wishlist
        }
        NavigationBarItem(
            tab == current, { if (tab != current) onTab(tab) }, { Icon(icon, null) }, Modifier.testTag("tab-${tab.name}"), label = { Text(stringResource(label)) },
        )
    }
}
