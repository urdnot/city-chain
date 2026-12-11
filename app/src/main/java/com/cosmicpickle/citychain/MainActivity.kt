package com.cosmicpickle.citychain

import android.app.ActivityManager.TaskDescription
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import com.cosmicpickle.citychain.session.GameViewModel
import com.cosmicpickle.citychain.session.GameViewModelFactory
import com.cosmicpickle.citychain.ui.AppRoot
import com.cosmicpickle.citychain.ui.theme.CityGameTheme

open class MainActivity : ComponentActivity() {
    lateinit var model: GameViewModel
        private set

    protected open fun createModelFactory(): ViewModelProvider.Factory = GameViewModelFactory(applicationContext)

    override fun onStop() {
        if (!isChangingConfigurations) model.coordinator.background()
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        model.coordinator.setForeground(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureTaskIcon()
        model = ViewModelProvider(this, createModelFactory())[GameViewModel::class.java]
        enableEdgeToEdge()
        setContent {
            var state by remember(model) { mutableStateOf(model.state.value) }
            var theme by remember(model) { mutableStateOf(model.theme.value) }
            LaunchedEffect(model, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.theme.collect { theme = it } }
            }
            LaunchedEffect(model, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.state.collect { state = it } }
            }
            theme?.let { mode ->
                CityGameTheme(mode, model::toggleTheme) {
                    AppRoot(state, model.coordinator, model.imeLayoutCache)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun configureTaskIcon() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val label = getString(R.string.app_name)
        val description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            TaskDescription.Builder().setLabel(label).setIcon(R.mipmap.ic_launcher).build()
        } else {
            TaskDescription(label, R.mipmap.ic_launcher)
        }
        setTaskDescription(description)
    }
}
