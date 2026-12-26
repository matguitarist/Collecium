package io.github.matguitarist.collecium.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** The light on a sealed copy's plastic, from corner to corner. It goes when the copy is opened. After the cover's clip, to keep to its corners. */
fun Modifier.plasticShine(isSealed: Boolean): Modifier = if (!isSealed) this else drawWithContent {
    drawContent()
    fun light(alpha: Float) = Color.White.copy(alpha = alpha)
    drawRect(
        Brush.linearGradient(
            0f to light(0.30f), 0.24f to light(0.08f), 0.38f to light(0f), 0.50f to light(0f),
            0.52f to light(0.24f), 0.60f to light(0.12f), 0.62f to light(0f), 1f to light(0.10f),
            start = Offset.Zero, end = Offset(size.width, size.height),
        )
    )
    drawRect(light(0.5f), style = Stroke(1.5.dp.toPx()))
}
