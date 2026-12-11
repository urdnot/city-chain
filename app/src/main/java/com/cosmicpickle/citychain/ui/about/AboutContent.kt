package com.cosmicpickle.citychain.ui.about

import com.cosmicpickle.citychain.ui.theme.citiesScreenBackground
import com.cosmicpickle.citychain.ui.theme.LocalCitiesAppearance

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.data.settings.AppThemeMode
import com.cosmicpickle.citychain.ui.components.CitiesTopAppBar
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.theme.CityGameTheme

internal fun AboutParagraph.annotated(linkColor: Color, onOpenLink: (String) -> Unit) = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        if (span.url == null) addStyle(SpanStyle(fontWeight = FontWeight.Bold), span.start, span.endExclusive)
        else addLink(LinkAnnotation.Url(span.url,
            TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            linkInteractionListener = { onOpenLink(span.url) }), span.start, span.endExclusive)
    }
}

/** Stateless presentation with local scroll position; no file or network IO. */
@Composable
internal fun AboutContent(onBack: () -> Unit, modifier: Modifier = Modifier,
    state: AboutUiState = AboutUiState.Loading, onRetry: () -> Unit = {}, onOpenLink: (String) -> Unit = {}) {
    val strings = gameStrings()
    Scaffold(modifier.fillMaxSize().citiesScreenBackground().safeDrawingPadding(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = { CitiesTopAppBar(gameStrings().text(R.string.about), onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).testTag("about-body")) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("about-scroll")
                .padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    AboutUiState.Loading -> Text(strings.text(R.string.wait), style = MaterialTheme.typography.bodyMedium)
                    AboutUiState.Error -> {
                        Text(strings.text(R.string.operation_failed), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.text(R.string.retry_action)) }
                    }
                    is AboutUiState.Ready -> state.document.paragraphs.forEachIndexed { index, paragraph ->
                        Text(paragraph.annotated(MaterialTheme.colorScheme.onSurface, onOpenLink),
                            Modifier.fillMaxWidth().testTag("about-paragraph-$index"),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp))
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AboutLightPreview() { CityGameTheme(AppThemeMode.Light) { AboutContent({}, state = previewDocument()) } }

@Preview(showBackground = true)
@Composable
private fun AboutDarkPreview() { CityGameTheme(AppThemeMode.Dark) { AboutContent({}, state = previewDocument()) } }

private fun previewDocument() = AboutUiState.Ready(parseAboutMarkdown(
    "**Города** — словесная игра, в которой нужно составлять цепочки из названий городов. Для игры не требуется подключение к интернету.\n\nКаталог подготовлен на основе [GeoNames](https://www.geonames.org/)."))
