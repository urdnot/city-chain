package com.cosmicpickle.citychain.design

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
import com.cosmicpickle.citychain.data.scores.HighScore
import com.cosmicpickle.citychain.data.scores.HighScoresStorage
import com.cosmicpickle.citychain.data.statistics.ChainStatistics
import com.cosmicpickle.citychain.data.statistics.Milestones
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.platform.LocalContext
import com.cosmicpickle.citychain.ui.menu.MenuDesignTheme
import com.cosmicpickle.citychain.ui.scores.*
import kotlinx.coroutines.delay

/** Snapshot fixtures only: no repository, ViewModel or game runtime. */
internal object HighScoresFixtures {
    val longHistory = object : ChainStatistics {
        override fun history() = flowOf(List(500) { it + 1 })
        override val countries = flowOf(emptyMap<String, Long>())
        override val milestones = flowOf(Milestones())
        override suspend fun append(sessionId: String, length: Int, countries: Map<String, Int>, records: Milestones) =
            error("Read-only chart fixture")
    }
    val mixed = HighScoresUiState.Ready(
        listOf("крюк, капитан", "000000", "вругуии", "ы".repeat(26), "аругв", "вруовт", "лол", "йгуриааш", "Zoë", "李🌻")
            .zip(listOf(130L, 130L, 60L, 60L, 60L, 40L, 30L, 30L, 30L, 30L), ::HighScore)
    )
    val personal = HighScoresUiState.Ready(
        listOf("Александра", "River", "Олена", "Олена", "李🌻", "Zoë", "Даниил", "Max", "Іван", "Mia")
            .zip(listOf(2950L, 2400L, 1750L, 1750L, 980L, 810L, 600L, 320L, 150L, 1L), ::HighScore)
    )

    @Composable
    fun state(fixture: String): HighScoresUiState {
        val resources = LocalContext.current.resources
        val starters = remember(resources) { HighScoresStorage.starters(resources) }
        return snapshot(fixture, starters)
    }

    private fun snapshot(fixture: String, starters: List<HighScore>): HighScoresUiState = when (fixture) {
        "mixed" -> mixed
        "loading" -> HighScoresUiState.Loading
        "error" -> HighScoresUiState.Error
        "duplicates" -> HighScoresUiState.Ready(listOf(HighScore("SAME", 24000), HighScore("SAME", 24000)) + starters.take(8))
        "extreme" -> HighScoresUiState.Ready(listOf(HighScore("WWWWWWWWWWWW", Long.MAX_VALUE)) + starters.take(9))
        "updated" -> HighScoresUiState.Ready(listOf(HighScore("HUMAN", 24000)) + starters.take(9))
        else -> HighScoresUiState.Ready(starters)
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
                    statistics = if (initialFixture == "long-history") HighScoresFixtures.longHistory else null,
                    personal = when (initialFixture) {
                        "personal" -> HighScoresFixtures.personal
                        "mixed" -> HighScoresFixtures.mixed
                        else -> HighScoresUiState.Ready(emptyList())
                    },
                    onBack = { event("Back"); finish() },
                    onRetry = { event("Retry"); fixture = "loading"; retrying = true })
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HighScoresReadyPreview() {
    MenuDesignTheme { HighScoresContent(HighScoresFixtures.state("ready"), {}, {}, personal = HighScoresFixtures.personal) }
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun HighScoresExtremePreview() {
    MenuDesignTheme { HighScoresContent(HighScoresFixtures.state("extreme"), {}, {}) }
}
