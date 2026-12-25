package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.matguitarist.collecium.catalog.Platform

/** A platform as an element of the periodic table. The name is always beside it, so it says nothing to TalkBack. */
@Composable
fun PlatformTile(platform: Platform, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 5)).background(Color(platform.color)).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        // Part of the drawing: it follows the tile, not the text size.
        val symbol = with(LocalDensity.current) { (size * 0.46f).toSp() }
        Text(
            platform.symbol, color = if (platform.inkIsWhite) Color.White else Color.Black,
            fontSize = symbol, lineHeight = symbol, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}
