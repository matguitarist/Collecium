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
import io.github.matguitarist.collecium.data.ItemKind
import io.github.matguitarist.collecium.data.ShelfCopy

/** What a platform is called on screen. One Collecium has no tile for keeps the catalog's name. */
fun platformLabel(name: String): String = Platform.named(name)?.label ?: name

/** The tile of every book. No platform has this name. */
const val BOOK_TILE = "book"

/** What a copy's tile is: its platform's, or the books'. */
fun tileOf(kind: ItemKind?, platform: String?): String? = if (kind == ItemKind.Book) BOOK_TILE else platform

val ShelfCopy.tile: String? get() = tileOf(kind, platform)

/** Under a title: what a game runs on, who wrote a book. */
fun originOf(kind: ItemKind?, platform: String?, author: String?): String? = if (kind == ItemKind.Book) author else platform?.let(::platformLabel)

val ShelfCopy.origin: String? get() = originOf(kind, platform, author)

/** A platform as an element of the periodic table. The name is always beside it, so it says nothing to TalkBack. */
@Composable
fun PlatformTile(platform: Platform, modifier: Modifier = Modifier, size: Dp = 36.dp) =
    Tile(platform.symbol, Color(platform.color), if (platform.inkIsWhite) Color.White else Color.Black, modifier, size)

@Composable
fun PlatformTile(name: String?, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val platform = name?.let(Platform::named)
    if (platform != null) PlatformTile(platform, modifier, size)
    else if (name == BOOK_TILE) Tile("Bk", Color(0xFF7A4B2A), Color.White, modifier, size)
    else Tile(name?.take(2)?.ifBlank { null } ?: "?", Color(0xFF5F5B58), Color.White, modifier, size)
}

@Composable
private fun Tile(text: String, color: Color, ink: Color, modifier: Modifier, size: Dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 5)).background(color).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        // Part of the drawing: it follows the tile, not the text size.
        val symbol = with(LocalDensity.current) { (size * 0.46f).toSp() }
        Text(
            text, color = ink,
            fontSize = symbol, lineHeight = symbol, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}
