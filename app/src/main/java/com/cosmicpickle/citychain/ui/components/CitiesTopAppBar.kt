package com.cosmicpickle.citychain.ui.components

import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.ui.localization.gameStrings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.theme.LocalAppTheme
import com.cosmicpickle.citychain.ui.theme.LocalThemeToggle
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import com.cosmicpickle.citychain.ui.theme.citiesDivider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

internal val CitiesTopAppBarHeight = 64.dp

/** The approved menu bar, with an optional navigation action for other screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CitiesTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    paused: Boolean = false,
    onPauseToggle: (() -> Unit)? = null,
    onToggleTheme: () -> Unit = LocalThemeToggle.current,
    titleContent: (@Composable () -> Unit)? = null,
    expandedHeight: Dp = CitiesTopAppBarHeight,
) {
    val strings = gameStrings()
    val mode = LocalAppTheme.current
    BoxWithConstraints(modifier) {
      val sideWidth = if (onClear == null && onPauseToggle == null) 56.dp else 104.dp
      val titleWidth = (maxWidth - sideWidth * 2).coerceAtLeast(0.dp)
      Column {
        CenterAlignedTopAppBar(
            // Material animates containerColor changes. Paint the theme background directly
            // and keep both internal targets transparent to switch with the rest of the screen.
            modifier = Modifier.background(if (mode == AppThemeMode.Notebook) Color.Transparent else MaterialTheme.colorScheme.surface),
            title = {
                if (titleContent == null) {
                    Text(title, style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = titleWidth).testTag("app-bar-title").semantics { heading() })
                } else Box(Modifier.widthIn(max = titleWidth)) { titleContent() }
            },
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
                if (onPauseToggle != null) {
                    val label = strings.text(if (paused) R.string.resume_game else R.string.pause_game)
                    IconButton(onClick = onPauseToggle, modifier = Modifier.size(48.dp)
                        .testTag("pause-toggle").semantics { contentDescription = label }) {
                        val ink = MaterialTheme.colorScheme.onSurface
                        Canvas(Modifier.size(24.dp)) {
                            if (paused) {
                                drawPath(Path().apply {
                                    moveTo(size.width * .28f, size.height * .12f)
                                    lineTo(size.width * .85f, size.height * .5f)
                                    lineTo(size.width * .28f, size.height * .88f)
                                    close()
                                }, ink)
                            } else for (x in listOf(.34f, .66f)) {
                                drawLine(ink, androidx.compose.ui.geometry.Offset(size.width*x, size.height*.16f),
                                    androidx.compose.ui.geometry.Offset(size.width*x, size.height*.84f), 3.dp.toPx())
                            }
                        }
                    }
                }
                if (onClear != null) {
                    IconButton(onClick = onClear, modifier = Modifier.size(48.dp).testTag("clear-achievements")) {
                        Icon(painterResource(R.drawable.ic_clear_achievements),
                            strings.text(R.string.clear_achievements), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                IconButton(onClick = onToggleTheme, modifier = Modifier.size(48.dp).testTag("theme-toggle")
                    .semantics {
                        contentDescription = strings.text(when (mode.next()) { AppThemeMode.Light -> R.string.enable_light_theme; AppThemeMode.Dark -> R.string.enable_dark_theme; AppThemeMode.Notebook -> R.string.enable_notebook_theme })
                        stateDescription = strings.text(when (mode) { AppThemeMode.Light -> R.string.light_theme; AppThemeMode.Dark -> R.string.dark_theme; AppThemeMode.Notebook -> R.string.notebook_theme })
                    }) {
                    Icon(painterResource(R.drawable.ic_palette), contentDescription = null,
                        modifier = Modifier.size(24.dp).testTag("theme-palette-icon"),
                        tint = MaterialTheme.colorScheme.onSurface)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface),
            windowInsets = WindowInsets(0, 0, 0, 0),
            expandedHeight = expandedHeight,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).testTag("app-bar-divider")
            .background(Brush.horizontalGradient(MaterialTheme.colorScheme.citiesDivider(mode))))
      }
    }
}

@Preview(showBackground = true, widthDp = 411)
@Composable
private fun TopBarLightPreview() { CityGameTheme(AppThemeMode.Light) { CitiesTopAppBar("Города") } }

@Preview(showBackground = true, widthDp = 411)
@Composable
private fun TopBarDarkPreview() { CityGameTheme(AppThemeMode.Dark) { CitiesTopAppBar("Города") } }
