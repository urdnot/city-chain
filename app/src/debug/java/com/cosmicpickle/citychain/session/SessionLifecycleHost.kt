package com.cosmicpickle.citychain.session

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider

/** Instrumentation-only lifecycle host: no game UI and no release component. */
class SessionLifecycleHost : ComponentActivity() {
    lateinit var model: GameViewModel
        private set
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, requireNotNull(factory))[GameViewModel::class.java]
    }
    companion object {
        @Volatile var factory: ViewModelProvider.Factory? = null
    }
}
