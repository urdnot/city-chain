package com.example.citygame.ui.components

import com.example.citygame.R
import com.example.citygame.ui.localization.GameStrings
import com.example.citygame.ui.localization.gameStrings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The approved menu bar, with an optional navigation action for other screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CitiesTopAppBar(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val strings = gameStrings()
    Column(modifier) {
        CenterAlignedTopAppBar(
            title = { Text(title, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }) },
            navigationIcon = {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)
                        .semantics { contentDescription = strings.text(R.string.back_menu) }) {
                        val color = MaterialTheme.colorScheme.onSurface
                        Canvas(Modifier.size(24.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * .48f, size.height * .2f)
                                lineTo(size.width * .18f, size.height * .5f)
                                lineTo(size.width * .48f, size.height * .8f)
                                moveTo(size.width * .18f, size.height * .5f)
                                lineTo(size.width * .85f, size.height * .5f)
                            }
                            drawPath(path, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Square))
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)
                    .semantics { contentDescription = strings.text(R.string.close_app) }) {
                    val color = MaterialTheme.colorScheme.onSurface
                    Canvas(Modifier.size(16.dp)) {
                        drawLine(color, Offset(2.dp.toPx(), 2.dp.toPx()), Offset(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                        drawLine(color, Offset(size.width - 2.dp.toPx(), 2.dp.toPx()), Offset(2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                    }
                }
            },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(
            listOf(MaterialTheme.colorScheme.surface, Color(0xFFD0D0D0), MaterialTheme.colorScheme.surface))))
    }
}
