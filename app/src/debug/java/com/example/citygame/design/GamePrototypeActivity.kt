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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.game.*

/** Static presentation fixtures, not a second game engine. Test owners may replace snapshots. */
internal object GameFixtures {
    private fun city(name: String) = PlayedCity(name, LetterRange(name.length - 1, name.length))
    fun state(fixture: String): GameContentState {
        val base = GameContentState("prototype", listOf(city("Волгоград"), city("Днепр")), 1000,
            requiredLetter = "р", message = "Молодец!")
        return when (fixture) {
            "long-history" -> base.copy(history = (1..40).map { city("Город $it") } + base.history)
            "hint" -> base.copy(draft = "Рыбинк", hint = "Рыбинск", message = "")
            "no-match" -> base.copy(draft = "Абракадабра", message = "Сорри, нет такого города(")
            "wrong-letter" -> base.copy(draft = "Москва", message = "Нужен город на 'р'")
            "busy" -> base.copy(draft = "Рыбинск", message = "Подождите…", canEdit = false, canSubmit = false)
            "retry" -> base.copy(message = "Не удалось выполнить действие", canRetry = true)
            "long-content" -> base.copy(history = listOf(city("Петропавловск-Камчатский"), city("Сан-Хосе-де-лос-Арройос")),
                score = Long.MAX_VALUE, hint = "Петропавловск-Камчатский", draft = "Очень длинный черновик названия города")
            "mixed-lines" -> base.copy(history = listOf(city("Петропавловск-Камчатский"), city("Рим")))
            "mixed-reversed" -> base.copy(history = listOf(city("Рим"), city("Петропавловск-Камчатский")))
            "three-lines" -> base.copy(history = listOf(city("Киев"), city("Волгоград"), city("Днепр")))
            "long-name" -> base.copy(history = listOf(city("Сан-Хосе-де-лос-Арройос-Петропавловск-Камчатский"), city("Рим")))
            "full-scroll" -> base.copy(message = List(9) { "Длинное сообщение для проверки доступности ввода и прокрутки." }.joinToString("\n"))
            "history-scroll" -> base.copy(history = listOf("Самара", "Анапа", "Астрахан", "Рим", "Волгоград", "Днепр", "Новосибирск", "Москва", "Осло", "Омск", "Киев").map(::city))
            else -> base
        }
    }
}

class GamePrototypeActivity : ComponentActivity() {
    internal var snapshot by mutableStateOf(GameFixtures.state("ready"))
    internal var layoutInfo: GameLayoutInfo? = null
    internal var correctionLayout: CorrectionPlacement? = null
    internal var historyFrame: HistoryFrame? = null
    internal var editorFlags: Pair<Int, Int>? = null
    var lastEvent: String? = null
        private set
    var eventCount = 0
        private set

    private fun event(value: String) {
        lastEvent = value
        eventCount++
        Log.i("GamePrototype", value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK))
        snapshot = GameFixtures.state(intent.getStringExtra("fixture") ?: "ready")
        setContent {
            val initialFocus = remember { FocusRequester() }
            // Android may focus the first text editor when a new window enters touch mode.
            // Only the fresh debug fixture starts unfocused; reflow never clears user focus.
            LaunchedEffect(Unit) {
                if (savedInstanceState == null) {
                    initialFocus.requestFocus()
                }
            }
            var draft by rememberSaveable { mutableStateOf(snapshot.draft) }
            // An unlabelled focus target on the debug canvas prevents Android's initial
            // editor focus; it adds no accessibility action or text to the presentation.
            Box(Modifier.fillMaxSize().focusRequester(initialFocus).focusTarget().semantics { testTagsAsResourceId = true }) {
              GameContent(snapshot.copy(draft = draft),
                onDraft = { event(if (it.isEmpty()) "Clear" else "Draft:$it"); draft = it },
                onSubmit = { event("Submit:$draft") },
                onHint = { event("Hint"); draft = snapshot.hint.orEmpty() },
                onRetry = { event("Retry") }, onBack = { event("Back") }, onClose = { event("Close") },
                onLayout = { layoutInfo = it; Log.i("GamePrototypeLayout", it.toString()) },
                presentation = if (intent.getBooleanExtra("correction", false)) GamePresentation.CorrectionPreview else GamePresentation.ApprovedStage16,
                onCorrectionLayout = { correctionLayout = it; Log.i("GameCorrectionLayout", it.toString()) },
                onHistoryFrame = { historyFrame = it; Log.i("GameCorrectionHistory", it.toString()) },
                onEditorInfo = { inputType, options -> editorFlags = inputType to options; Log.i("GameCorrectionInput", "inputType=$inputType imeOptions=$options") })
            }
        }
    }
}
