package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.matguitarist.collecium.data.Covers

/** A cover beside its title, or its platform's tile. It says nothing to TalkBack. */
@Composable
fun SmallCover(name: String?, platform: String?, covers: Covers, size: Dp) {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val picture by produceState(name?.let { covers.cached(it, pixels) }, name) { value = name?.let { covers.load(it, pixels) } }
    Box(Modifier.size(size), Alignment.Center) {
        picture?.let { Image(it, null, Modifier.size(size)) } ?: PlatformTile(platform, size = size * 0.7f)
    }
}
