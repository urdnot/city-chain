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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.example.citygame.data.settings.AppThemeMode
import com.example.citygame.ui.theme.LocalAppTheme
import com.example.citygame.ui.theme.LocalThemeToggle
import com.example.citygame.ui.theme.CityGameTheme
import com.example.citygame.ui.theme.citiesDivider
import androidx.compose.ui.unit.dp

/** The approved menu bar, with an optional navigation action for other screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CitiesTopAppBar(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onToggleTheme: () -> Unit = LocalThemeToggle.current,
) {
    val strings = gameStrings()
    val mode = LocalAppTheme.current
    BoxWithConstraints(modifier) {
      val titleWidth = (maxWidth - 208.dp).coerceAtLeast(0.dp)
      Column {
        CenterAlignedTopAppBar(
            // Material animates containerColor changes. Paint the theme background directly
            // and keep both internal targets transparent to switch with the rest of the screen.
            modifier = Modifier.background(if (mode == AppThemeMode.Notebook) Color.Transparent else MaterialTheme.colorScheme.surface),
            title = { Text(title, style = MaterialTheme.typography.titleLarge,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = titleWidth).testTag("app-bar-title").semantics { heading() }) },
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
                IconButton(onClick = onToggleTheme, modifier = Modifier.size(48.dp).testTag("theme-toggle")
                    .semantics {
                        contentDescription = strings.text(when (mode.next()) { AppThemeMode.Light -> R.string.enable_light_theme; AppThemeMode.Dark -> R.string.enable_dark_theme; AppThemeMode.Notebook -> R.string.enable_notebook_theme })
                        stateDescription = strings.text(when (mode) { AppThemeMode.Light -> R.string.light_theme; AppThemeMode.Dark -> R.string.dark_theme; AppThemeMode.Notebook -> R.string.notebook_theme })
                    }) {
                    Icon(painterResource(R.drawable.ic_palette), contentDescription = null,
                        modifier = Modifier.size(24.dp).testTag("theme-palette-icon"),
                        tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)
                    .testTag("app-bar-close").semantics { contentDescription = strings.text(R.string.close_app) }) {
                    val color = MaterialTheme.colorScheme.onSurface
                    Canvas(Modifier.size(16.dp)) {
                        drawLine(color, Offset(2.dp.toPx(), 2.dp.toPx()), Offset(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                        drawLine(color, Offset(size.width - 2.dp.toPx(), 2.dp.toPx()), Offset(2.dp.toPx(), size.height - 2.dp.toPx()), 1.6.dp.toPx(), StrokeCap.Square)
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface),
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(
            listOf(MaterialTheme.colorScheme.surface, citiesDivider(mode), MaterialTheme.colorScheme.surface))))
      }
    }
}

@Preview(showBackground = true, widthDp = 411)
@Composable
private fun TopBarLightPreview() { CityGameTheme { CitiesTopAppBar("Города", {}) } }

@Preview(showBackground = true, widthDp = 411)
@Composable
private fun TopBarDarkPreview() { CityGameTheme(AppThemeMode.Dark) { CitiesTopAppBar("Города", {}) } }
