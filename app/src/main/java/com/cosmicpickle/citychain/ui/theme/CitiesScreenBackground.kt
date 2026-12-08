package com.cosmicpickle.citychain.ui.theme

import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import com.cosmicpickle.citychain.R

/** Draw-only decoration: neither measures nor scrolls with a screen's content. */
@Composable
internal fun Modifier.citiesScreenBackground(): Modifier {
    val paper = LocalCitiesAppearance.current.notebook
    val color = MaterialTheme.colorScheme.background
    if (paper == null) return background(color)
    val bitmap = ImageBitmap.imageResource(R.drawable.notebook_paper_tile)
    val density = LocalDensity.current
    val brush = remember(bitmap, density.density, paper.paperTileSize) {
        val scale = with(density) { paper.paperTileSize.toPx() } / bitmap.width
        ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(Matrix().apply { setScale(scale, scale) })
        })
    }
    return drawWithCache {
        val step = paper.gridStep.toPx()
        val stroke = paper.gridWidth.toPx()
        val margin = paper.marginInset.toPx()
        onDrawBehind {
            drawRect(color)
            drawRect(brush, alpha = .3f)
            var x = 0f
            while (x <= size.width) {
                drawLine(paper.gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(paper.gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
                y += step
            }
            drawLine(paper.marginColor, Offset(margin, 0f), Offset(margin, size.height), paper.marginWidth.toPx())
        }
    }
}
