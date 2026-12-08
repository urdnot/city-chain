package com.cosmicpickle.citychain.data.settings

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

data class ImeLayoutCache(val imeAvailableHeightPx: Int? = null, val baseAvailableHeightPx: Int? = null)
data class PortraitWindow(val widthPx: Int, val heightPx: Int, val densityDpi: Int)

data class ImeCacheState(val ready: Boolean = false, val heights: ImeLayoutCache = ImeLayoutCache(),
    val pending: Boolean = false, val error: Throwable? = null, val portraitScale: Float? = null, val baseWindow: PortraitWindow? = null) {
    fun baseFor(window: PortraitWindow?): Int? =
        heights.baseAvailableHeightPx?.takeIf { window != null && window == baseWindow }
}

/** Measurements belong to the settings owner, never to a saved game or engine config. */
interface ImeLayoutCachePort {
    val imeCache: StateFlow<ImeCacheState>
    fun restoredBase(snapshot: ImeCacheState, window: PortraitWindow?): Int? = snapshot.baseFor(window)
    /** Only a confirmed open observation; baseline is the chosen block, not necessarily heightPx. */
    fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?)
    fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?, window: PortraitWindow? = null) {
        heightPx?.let { observeImeHeight(it, acceptedBaseHeightPx) }
    }
}

/** Standalone previews/test hosts; production receives the shared settings owner. */
internal class MemoryImeLayoutCache : ImeLayoutCachePort {
    override val imeCache = MutableStateFlow(ImeCacheState(ready = true))
    override fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?) =
        observePortraitLayout(heightPx, acceptedBaseHeightPx, null)

    override fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?, window: PortraitWindow?) {
        require(heightPx == null || heightPx > 0)
        require(acceptedBaseHeightPx == null || acceptedBaseHeightPx > 0)
        val old = imeCache.value
        imeCache.value = old.copy(
            heights = ImeLayoutCache(heightPx ?: old.heights.imeAvailableHeightPx,
                acceptedBaseHeightPx ?: old.heights.baseAvailableHeightPx),
            portraitScale = scale ?: old.portraitScale,
            baseWindow = if (acceptedBaseHeightPx == null) old.baseWindow else window
        )
    }
}
