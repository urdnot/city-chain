package com.example.citygame.design

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import com.example.citygame.data.scores.HighScore
import com.example.citygame.data.scores.TopTenPolicy
import com.example.citygame.ui.menu.MenuDesignTheme
import com.example.citygame.ui.scores.*
import kotlinx.coroutines.delay

/** Snapshot fixtures only: no repository, ViewModel or game runtime. */
internal object HighScoresFixtures {
    fun state(fixture: String): HighScoresUiState = when (fixture) {
        "loading" -> HighScoresUiState.Loading
        "error" -> HighScoresUiState.Error
        "duplicates" -> HighScoresUiState.Ready(listOf(HighScore("SAME", 4000), HighScore("SAME", 4000)) + TopTenPolicy.starters.take(8))
        "extreme" -> HighScoresUiState.Ready(listOf(HighScore("WWWWWWWWWWWW", Long.MAX_VALUE)) + TopTenPolicy.starters.take(9))
        "updated" -> HighScoresUiState.Ready(listOf(HighScore("HUMAN", 4000)) + TopTenPolicy.starters.take(9))
        else -> HighScoresUiState.Ready(TopTenPolicy.starters)
    }
}

class HighScoresPrototypeActivity : ComponentActivity() {
    var lastEvent: String? = null
        private set

    private fun event(value: String) {
        lastEvent = value
        Log.i("HighScoresPrototype", value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK))
        val initialFixture = intent.getStringExtra("fixture") ?: "ready"
        setContent {
            var fixture by rememberSaveable { mutableStateOf(initialFixture) }
            var retrying by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(retrying) {
                if (retrying) {
                    delay(400)
                    fixture = "ready"
                    retrying = false
                }
            }
            MenuDesignTheme {
                HighScoresContent(HighScoresFixtures.state(fixture),
                    onBack = { event("Back"); finish() },
                    onClose = { event("Close"); finish() },
                    onRetry = { event("Retry"); fixture = "loading"; retrying = true })
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HighScoresReadyPreview() {
    MenuDesignTheme { HighScoresContent(HighScoresFixtures.state("ready"), {}, {}, {}) }
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun HighScoresExtremePreview() {
    MenuDesignTheme { HighScoresContent(HighScoresFixtures.state("extreme"), {}, {}, {}) }
}
