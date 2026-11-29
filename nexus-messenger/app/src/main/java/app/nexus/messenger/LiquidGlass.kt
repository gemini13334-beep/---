package app.nexus.messenger

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

fun Modifier.liquidGlass(): Modifier = drawWithCache {
    val r = CornerRadius(24.dp.toPx())
    val edge = 1.dp.toPx()
    val fill = Brush.verticalGradient(listOf(Color(0x668EB5D8), Color(0x183D5A79), Color(0x55476E93)))
    val rim = Brush.linearGradient(listOf(Color(0xBBDDEFFF), Color(0x227DA0BE), Color(0x7799C7EA)), end = Offset(size.width, size.height))
    val shine = Brush.radialGradient(listOf(Color(0x33FFFFFF), Color.Transparent), center = Offset(size.width * .2f, 0f), radius = size.width.coerceAtLeast(1f) * .7f)
    onDrawBehind {
        drawRoundRect(fill, cornerRadius = r)
        drawRoundRect(shine, cornerRadius = r)
        drawRoundRect(rim, topLeft = Offset(edge/2, edge/2), size = Size((size.width-edge).coerceAtLeast(0f),(size.height-edge).coerceAtLeast(0f)), cornerRadius = r, style = Stroke(edge))
    }
}
