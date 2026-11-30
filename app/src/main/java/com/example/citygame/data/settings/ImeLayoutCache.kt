package com.example.citygame.data.settings

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

data class ImeLayoutCache(val imeAvailableHeightPx: Int? = null, val baseAvailableHeightPx: Int? = null)
data class ImeCacheState(val ready: Boolean = false, val heights: ImeLayoutCache = ImeLayoutCache(),
    val pending: Boolean = false, val error: Throwable? = null, val portraitScale: Float? = null)

/** Measurements belong to the settings owner, never to a saved game or engine config. */
interface ImeLayoutCachePort {
    val imeCache: StateFlow<ImeCacheState>
    /** Only a confirmed open observation; baseline is the chosen block, not necessarily heightPx. */
    fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?)
    fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?) {
        heightPx?.let { observeImeHeight(it, acceptedBaseHeightPx) }
    }
}

/** Standalone previews/test hosts; production receives the shared settings owner. */
internal class MemoryImeLayoutCache : ImeLayoutCachePort {
    override val imeCache = MutableStateFlow(ImeCacheState(ready = true))
    override fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?) {
        require(heightPx > 0 && (acceptedBaseHeightPx == null || acceptedBaseHeightPx > 0))
        val old = imeCache.value.heights
        imeCache.value = imeCache.value.copy(heights = ImeLayoutCache(heightPx, acceptedBaseHeightPx ?: old.baseAvailableHeightPx))
    }
    override fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?) {
        super.observePortraitLayout(heightPx, acceptedBaseHeightPx, scale)
        if (scale != null) imeCache.value = imeCache.value.copy(portraitScale = scale)
    }
}
