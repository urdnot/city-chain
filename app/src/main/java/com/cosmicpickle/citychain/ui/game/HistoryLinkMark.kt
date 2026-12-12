package com.cosmicpickle.citychain.ui.game

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Coordinates are local to the text. Its row is centered together with any status prefix. */
internal fun Density.linkMarkBounds(text: TextLayoutResult, rowWidth: Int, prefix: Int, firstRow: Boolean): Rect? {
    val edge = (text.layoutInput.style.fontSize.toPx() * .43f).roundToInt().coerceAtLeast(1)
    val line = text.lineCount - 1
    val end = text.getLineRight(line)
    val top = floor(text.getLineTop(line))
    val rightLimit = text.size.width + floor((rowWidth - text.size.width - prefix) / 2f)
    val right = ceil(end) + 1
    val above = Offset(floor(end) - edge, maxOf(top - edge, if (firstRow) -historyGap.toPx() else 0f))
    val position = when {
        right + edge <= rightLimit -> Offset(right, top)
        above.x >= 0 && above.y + edge <= text.size.height && text.clearOfText(above, edge) -> above
        else -> return null
    }
    return Rect(position, Size(edge.toFloat(), edge.toFloat()))
}

internal fun Modifier.historyLinkMark(painter: Painter, tint: Color, bounds: Rect?) = drawWithCache {
    val filter = ColorFilter.tint(tint)
    onDrawWithContent {
        drawContent()
        if (bounds != null) translate(bounds.left, bounds.top) {
            with(painter) { draw(bounds.size, colorFilter = filter) }
        }
    }
}

// Probe only the fallback square, including a one-pixel margin. Font metrics alone
// cannot tell whether an accent or a glyph on the preceding line occupies it.
private fun TextLayoutResult.clearOfText(origin: Offset, edge: Int): Boolean {
    val side = edge + 3
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    return try {
        val native = android.graphics.Canvas(bitmap)
        native.translate(1f - floor(origin.x), 1f - floor(origin.y))
        multiParagraph.paint(Canvas(native), Color.Black)
        val pixels = IntArray(side * side)
        bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        pixels.all { it ushr 24 == 0 }
    } finally {
        bitmap.recycle()
    }
}
