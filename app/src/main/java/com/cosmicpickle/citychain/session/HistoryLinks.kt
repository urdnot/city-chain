package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.settings.HistoryLinkSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class LinkPhase { Reading, Asking, Saving, Opening }

internal data class HistoryLinkRequest(
    val id: Long,
    val url: String,
    val phase: LinkPhase = LinkPhase.Reading,
    val checked: Boolean = false,
    val writeFailed: Boolean = false,
)

// Owned by the session on the main dispatcher. Never retain a row, Activity or browser callback.
internal class HistoryLinks(
    private val scope: CoroutineScope,
    private val settings: HistoryLinkSettings?,
    private val onPauseChanged: (Boolean) -> Unit = {},
) {
    private var sequence = 0L
    private val current = MutableStateFlow<HistoryLinkRequest?>(null)
    val request = current.asStateFlow()

    fun select(url: String) {
        if (current.value != null) return
        val link = HistoryLinkRequest(++sequence, url)
        current.value = link
        scope.launch {
            val skip = try {
                settings?.skipsHistoryConfirmation() == true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (current.value != link) return@launch
            if (!skip) onPauseChanged(true)
            current.value = link.copy(phase = if (skip) LinkPhase.Opening else LinkPhase.Asking)
        }
    }

    private fun question(id: Long) = current.value?.takeIf { it.id == id && it.phase == LinkPhase.Asking }

    fun toggle(id: Long) {
        val link = question(id) ?: return
        current.value = link.copy(checked = !link.checked)
    }

    fun dismiss(id: Long) {
        if (question(id) != null) clear()
    }

    fun confirm(id: Long) {
        val link = question(id) ?: return
        if (!link.checked) {
            current.value = link.copy(phase = LinkPhase.Opening)
            return
        }
        current.value = link.copy(phase = LinkPhase.Saving)
        scope.launch {
            val failed = try {
                checkNotNull(settings).rememberHistoryConfirmation()
                false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                true
            }
            if (current.value?.id == id) current.value = link.copy(phase = LinkPhase.Opening, writeFailed = failed)
        }
    }

    fun takeOpening(id: Long): HistoryLinkRequest? {
        val link = current.value?.takeIf { it.id == id && it.phase == LinkPhase.Opening } ?: return null
        clear()
        return link
    }

    fun clear() {
        if (current.value == null) return
        current.value = null
        onPauseChanged(false)
    }
}
