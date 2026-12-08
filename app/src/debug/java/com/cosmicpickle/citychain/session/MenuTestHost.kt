package com.cosmicpickle.citychain.session

import androidx.lifecycle.ViewModelProvider
import com.cosmicpickle.citychain.MainActivity

/** Uses production onCreate/Compose wiring with test-owned dependencies, debug only. */
class MenuTestHost : MainActivity() {
    override fun createModelFactory(): ViewModelProvider.Factory = factory ?: super.createModelFactory()
    companion object {
        @Volatile var factory: ViewModelProvider.Factory? = null
    }
}
