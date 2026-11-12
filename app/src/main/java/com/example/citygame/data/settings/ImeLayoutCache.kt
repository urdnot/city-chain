package com.example.citygame.data.settings

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

data class ImeLayoutCache(val imeAvailableHeightPx: Int? = null, val baseAvailableHeightPx: Int? = null)
data class ImeCacheState(val ready: Boolean = false, val heights: ImeLayoutCache = ImeLayoutCache(),
    val pending: Boolean = false, val error: Throwable? = null)

/** Measurements belong to the settings owner, never to a saved game or engine config. */
interface ImeLayoutCachePort {
    val imeCache: StateFlow<ImeCacheState>
    fun observeImeHeight(heightPx: Int, successfulBase: Boolean)
}

/** Standalone previews/test hosts; production receives the shared settings owner. */
internal class MemoryImeLayoutCache : ImeLayoutCachePort {
    override val imeCache = MutableStateFlow(ImeCacheState(ready = true))
    override fun observeImeHeight(heightPx: Int, successfulBase: Boolean) {
        val old = imeCache.value.heights
        imeCache.value = ImeCacheState(true, ImeLayoutCache(heightPx, if (successfulBase) heightPx else old.baseAvailableHeightPx))
    }
}
