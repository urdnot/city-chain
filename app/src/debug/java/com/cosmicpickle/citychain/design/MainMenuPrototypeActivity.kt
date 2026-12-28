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
import com.cosmicpickle.citychain.R
import com.cosmicpickle.citychain.domain.model.Difficulty
import com.cosmicpickle.citychain.ui.localization.gameStrings
import com.cosmicpickle.citychain.ui.menu.*

/** No application ViewModel, catalog or repository is created by this host. */
class MainMenuPrototypeActivity : ComponentActivity() {
    var lastEvent: String? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            intent.getIntExtra("previewOrientation", -1).takeIf { it >= 0 }?.let { requestedOrientation = it }
        }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK))
        val fixture = intent.getStringExtra("fixture") ?: "ready"
        val initialDifficulty = intent.getIntExtra("difficulty", 0).coerceIn(0, 2)
        setContent {
            var difficulty by rememberSaveable { mutableIntStateOf(initialDifficulty) }
            var currentFixture by rememberSaveable { mutableStateOf(fixture) }
            PrototypeMenu(currentFixture, difficulty,
                { difficulty = (difficulty + it).coerceIn(0, 2) },
                { lastEvent = it; Log.i("MenuPrototype", it) },
                { currentFixture = "ready" })
        }
    }
}

@Composable
private fun PrototypeMenu(fixture: String, difficulty: Int, change: (Int) -> Unit, event: (String) -> Unit, retry: () -> Unit) {
    val initialUnavailable = fixture == "loading" || fixture == "read-error"
    val starting = fixture == "starting"
    val notices = when (fixture) {
        "loading" -> listOf(MenuNotice("Загрузка настроек…"))
        "read-error" -> listOf(MenuNotice("Не удалось прочитать настройки", MenuRetry.ReadSettings, "Повторить чтение настроек"))
        "write-error" -> listOf(MenuNotice("Не удалось сохранить настройки", MenuRetry.WriteSettings, "Повторить сохранение настроек"))
        "starting" -> listOf(MenuNotice("Запуск игры…"))
        "start-error" -> listOf(MenuNotice("Не удалось запустить игру", MenuRetry.Start, "Повторить запуск"))
        "start-cancelled" -> listOf(MenuNotice("Запуск прерван", MenuRetry.Start, "Повторить запуск"))
        else -> emptyList()
    }
    MenuDesignTheme {
        val strings = gameStrings()
        MainMenuContent(
            difficulty = when {
                fixture == "long-values" -> "Очень длинное название игрового режима"
                initialUnavailable -> strings.text(R.string.difficulty_unavailable)
                else -> strings.difficulty(Difficulty.entries[difficulty])
            },
            canPrevious = !initialUnavailable && !starting && difficulty > 0,
            canNext = !initialUnavailable && !starting && difficulty < 2,
            canStart = !initialUnavailable && !starting, canOpenScores = !starting,
            onPrevious = { change(-1) }, onNext = { change(1) },
            onStart = { event("Start:$difficulty") }, onScores = { event("Scores") },
            onRetry = { event("Retry:$it"); retry() }, notices = notices,
            onAbout = { event("About") }, canOpenAbout = !starting,
            onResumeGame = if (fixture == "saved" || fixture == "replace") ({ event("Resume") }) else null,
            confirmReplacement = fixture == "replace",
            languageDisplay = if (fixture == "long-values") "Очень длинное название языка" else "Русский",
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun MainMenuPreview() = PrototypeMenu("ready", 0, {}, {}, {})

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun LargeMenuPreview() = PrototypeMenu("write-error", 2, {}, {}, {})
