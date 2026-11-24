package com.example.citygame.ui.about

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.example.citygame.R
import com.example.citygame.ui.localization.LocalGameLanguage
import com.example.citygame.ui.localization.gameStrings
import kotlinx.coroutines.CancellationException

internal sealed interface AboutUiState {
    data object Loading : AboutUiState
    data class Ready(val document: AboutDocument) : AboutUiState
    data object Error : AboutUiState
}

/** Screen adapter owns local IO and link handling; the visual content receives prepared data. */
@Composable
internal fun AboutDocumentScreen(onBack: () -> Unit, onClose: () -> Unit,
    loader: AboutDocumentLoader? = null) {
    val context = LocalContext.current
    val actualLoader = loader ?: remember(context.applicationContext) { AboutDocumentLoader(context.applicationContext.assets) }
    val language = LocalGameLanguage.current
    val uriHandler = LocalUriHandler.current
    val strings = gameStrings()
    key(language) {
        var attempt by remember { mutableIntStateOf(0) }
        val state by produceState<AboutUiState>(AboutUiState.Loading, actualLoader, attempt) {
            value = AboutUiState.Loading
            value = try { AboutUiState.Ready(actualLoader.load(language)) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { AboutUiState.Error }
        }
        AboutContent(onBack, onClose, state = state, onRetry = { attempt++ }, onOpenLink = { url ->
            try { uriHandler.openUri(url) }
            catch (_: ActivityNotFoundException) {
                Toast.makeText(context, strings.text(R.string.operation_failed), Toast.LENGTH_SHORT).show()
            }
            catch (_: IllegalArgumentException) {
                Toast.makeText(context, strings.text(R.string.operation_failed), Toast.LENGTH_SHORT).show()
            }
        })
    }
}
