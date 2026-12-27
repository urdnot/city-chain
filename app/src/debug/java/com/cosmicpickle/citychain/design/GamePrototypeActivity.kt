package com.cosmicpickle.citychain.design

import android.graphics.Color
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.doOnPreDraw
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.cosmicpickle.citychain.domain.model.GameLanguage
import com.cosmicpickle.citychain.domain.scoring.ScoreBooster
import com.cosmicpickle.citychain.ui.localization.*
import com.cosmicpickle.citychain.ui.theme.CityGameTheme
import com.cosmicpickle.citychain.domain.model.LetterRange
import com.cosmicpickle.citychain.domain.model.ActionStock
import com.cosmicpickle.citychain.domain.model.GameAction
import com.cosmicpickle.citychain.domain.model.PlayedAction
import com.cosmicpickle.citychain.domain.model.HistoryActionOrigin
import com.cosmicpickle.citychain.domain.model.SurvivalState
import com.cosmicpickle.citychain.domain.model.BattleState
import com.cosmicpickle.citychain.domain.model.BattleShield
import com.cosmicpickle.citychain.domain.scoring.BoosterRules
import com.cosmicpickle.citychain.ui.game.*
import com.cosmicpickle.citychain.data.settings.*
import com.cosmicpickle.citychain.session.DraftCursorRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow

internal class PreviewImeCache : ImeLayoutCachePort {
    var trace: ((String) -> Unit)? = null
    override val imeCache = MutableStateFlow(ImeCacheState(ready = true))
    val writes = mutableListOf<ImeLayoutCache>()
    var fixtureBase: Int? = null
    private var fixtureWindow: PortraitWindow? = null

    override fun restoredBase(snapshot: ImeCacheState, window: PortraitWindow?): Int? {
        // The prototype intent seeds a height for the first portrait window of this fixture.
        if (window != null && fixtureWindow == null) fixtureWindow = window
        val restored = snapshot.baseFor(window) ?: fixtureBase?.takeIf {
            snapshot.baseWindow == null && window != null && window == fixtureWindow
        }
        trace?.invoke("measure window=$window seed=$fixtureWindow restored=$restored cache=$snapshot")
        return restored
    }
    override fun observeImeHeight(heightPx: Int, acceptedBaseHeightPx: Int?) {
        val next = ImeLayoutCache(heightPx, acceptedBaseHeightPx ?: imeCache.value.heights.baseAvailableHeightPx)
        if (next != imeCache.value.heights) { writes.add(next); imeCache.value = imeCache.value.copy(heights = next) }
    }
    override fun observePortraitLayout(heightPx: Int?, acceptedBaseHeightPx: Int?, scale: Float?, window: PortraitWindow?) {
        // Publish the seed key outside measurement, once the closed layout is observed.
        if (fixtureBase != null && window == fixtureWindow && imeCache.value.baseWindow == null) {
            imeCache.value = imeCache.value.copy(baseWindow = window)
        }
        super.observePortraitLayout(heightPx, acceptedBaseHeightPx, scale, window)
        if (acceptedBaseHeightPx != null) imeCache.value = imeCache.value.copy(baseWindow = window)
        if (scale != null) imeCache.value = imeCache.value.copy(portraitScale = scale)
    }
}
internal class ResizeFixtureModel : ViewModel() {
    val cache = PreviewImeCache()
    val controller = StableImeController(cache)
    val frames = mutableListOf<ImeFrame>()
}

/** Static presentation fixtures, not a second game engine. Test owners may replace snapshots. */
internal object GameFixtures {
    private fun city(name: String) = PlayedCity(name, LetterRange(name.length - 1, name.length), when (name) {
        "Днепр", "Киев" -> "Украина"
        "Рим" -> "Италия"
        "Осло" -> "Норвегия"
        "Сан-Хосе-де-лос-Арройос" -> "Парагвай"
        else -> "Россия"
    })
    fun state(fixture: String): GameContentState {
        val base = GameContentState("prototype", listOf(city("Волгоград"), city("Днепр")), 1000,
            requiredLetter = "р", message = "Молодец!")
        return when (fixture) {
            "player-move-indicator" -> base.copy(history = listOf(
                city("Омск").copy(status = CityStatus.RegionalCenter, independentAnswer = true,
                    population = 1_125_000),
                city("Валдай").copy(independentAnswer = true, population = 14_000),
                city("Рим").copy(status = CityStatus.Capital, independentAnswer = true,
                    population = 2_318_895),
            ), requiredLetter = "м")
            "country-long" -> base.copy(history = listOf(city("Рим"), PlayedCity("Грютвикен", LetterRange(8, 9), "Южная Георгия и Южные Сандвичевы о-ва")))
            "country-fallback" -> base.copy(history = listOf(PlayedCity("Рим", LetterRange(2, 3), "IT"), PlayedCity("Анапа", LetterRange(4, 5))))
            "long-history" -> base.copy(history = (1..40).map { city("Город $it") } + base.history)
            "hint" -> base.copy(draft = "Рыбинк", hint = "Рыбинск", message = "")
            "no-match" -> base.copy(draft = "Абракадабра", message = "Не удалось найти такой город")
            "wrong-letter" -> base.copy(draft = "Москва", message = "Нужен город на «р»")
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

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class GamePrototypeActivity : ComponentActivity() {
    internal var resizeModel: ResizeFixtureModel? = null
    internal var resizeIme by mutableStateOf<Boolean?>(null)
    internal var resizeHeightPx by mutableStateOf<Int?>(null)
    internal var motionOverride by mutableStateOf<ImeMotion?>(null)
    internal var snapshot by mutableStateOf(GameFixtures.state("ready"))
    internal var historyFrame: HistoryFrame? = null
    internal var editorFlags: Pair<Int, Int>? = null
    internal var liveInputConnection: android.view.inputmethod.InputConnection? = null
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
        if (savedInstanceState == null) intent.getIntExtra("previewOrientation", -1).takeIf { it >= 0 }?.let { requestedOrientation = it }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK))
        val fixture = intent.getStringExtra("fixture") ?: "ready"
        val playerMoveMarkers = fixture == "player-move-indicator"
        val actionPreview = fixture.startsWith("action-elements")
        val battlePreview = fixture.startsWith("battle")
        val shieldDestructionPreview = fixture == "battle-shield-destruction"
        val survivalPreview = fixture.startsWith("survival") || battlePreview
        val toolbarPreview = fixture.startsWith("landscape-correction") || survivalPreview
        val landscapePreview = toolbarPreview || fixture.startsWith("landscape-layout")
        snapshot = GameFixtures.state(fixture)
        val messageSample = intent.getStringExtra("messageSample")
        val bar = landscapePreview || intent.getBooleanExtra("scoreBar", false)
        val language = GameLanguage.entries.firstOrNull { it.code == intent.getStringExtra("language") } ?: GameLanguage.Russian
        val target = resources.getInteger(when {
            survivalPreview -> com.cosmicpickle.citychain.R.integer.victory_survival_score
            else -> com.cosmicpickle.citychain.R.integer.victory_easy_score
        }).toLong()
        if (landscapePreview) {
            val name = if (fixture.endsWith("-long")) "Сан-Хосе-де-лос-Арройос-Петропавловск-Камчатский" else
                requireNotNull(language.portraitReference)
            val letter = if (fixture.endsWith("-long")) name.lastIndex - 1 else name.lastIndex
            val last = PlayedCity(name, LetterRange(letter, letter + 1), language.referenceCountry,
                CityStatus.Capital, AndorraPopulation, cityId = "3041563", independentAnswer = true)
            val (previous, country, message) = when (language) {
                GameLanguage.English -> Triple("Dnipro", "Ukraine", "Well done!")
                GameLanguage.Ukrainian -> Triple("Дніпро", "Україна", "Молодець!")
                else -> Triple("Днепр", "Украина", "Молодец!")
            }
            snapshot = snapshot.copy(
                history = listOf(PlayedCity(previous, LetterRange(previous.lastIndex, previous.length), country), last) + listOfNotNull(
                    if (fixture.endsWith("-long")) PlayedHistoryAction(PlayedAction(GameAction.Joker, 1, name[letter])) else null),
                message = message,
                requiredLetter = if (fixture.endsWith("-long")) "*" else name[letter].toString().lowercase(),
                actionStock = ActionStock(2, 0, 3, 1),
                availableActions = GameAction.entries.toSet())
        } else if (actionPreview) {
            val (name, country, letter) = when (language) {
                GameLanguage.English -> Triple("Rome", "Italy", 'e')
                GameLanguage.Ukrainian -> Triple("Рим", "Італія", 'м')
                else -> Triple("Рим", "Италия", 'м')
            }
            val joker = fixture == "action-elements-joker"
            val city = PlayedCity(name, LetterRange(name.lastIndex, name.length), country,
                CityStatus.Capital, 2_318_895, independentAnswer = true)
            snapshot = snapshot.copy(
                history = if (joker) listOf(city, PlayedHistoryAction(PlayedAction(GameAction.Joker, 1, letter))) else listOf(city),
                requiredLetter = if (joker) "*" else letter.toString(),
                message = when (language) {
                    GameLanguage.English -> "Well done!"
                    GameLanguage.Ukrainian -> "Молодець!"
                    else -> "Молодец!"
                },
                actionStock = ActionStock(2, 0, 3, if (joker) 0 else 1),
                availableActions = if (joker) setOf(GameAction.TextHint) else GameAction.entries.toSet(),
            )
        } else if (bar && !playerMoveMarkers) {
            val sample = when (language) {
                GameLanguage.English -> Triple("Kyiv", "Ukraine", "Well done!")
                GameLanguage.Ukrainian -> Triple("Київ", "Україна", "Молодець!")
                else -> Triple("Киев", "Украина", "Молодец!")
            }
            val examples = when (language) {
                GameLanguage.English -> listOf("Already used!\nName another city", "The name is too long:\nmaximum 100\ncharacters", "Vienna", "Villanueva de la Cañada")
                GameLanguage.Ukrainian -> listOf("Уже було!\nНазви інше місто", "Назва задовга:\nмаксимум 100\nсимволів", "Вінниця", "Великий Новгород")
                else -> listOf("Уже было!\nНазови другой город", "Название слишком\nдлинное: максимум\n100 символов", "Воронеж", "Верхняя Пышма")
            }
            val name = sample.first
            snapshot = snapshot.copy(
                history = listOf(PlayedCity(name, LetterRange(name.lastIndex, name.length), sample.second,
                    CityStatus.Capital, 2_900_000)),
                score = intent.getLongExtra("score", 4290L),
                requiredLetter = name.last().lowercase(),
                message = when (messageSample) {
                    "empty" -> ""
                    "two" -> examples[0]
                    "three" -> examples[1]
                    else -> sample.third
                },
                hint = intent.getStringExtra("correction") ?: when (messageSample) {
                    "short" -> examples[2]
                    "long" -> examples[3]
                    else -> null
                },
            )
        }
        val sampleSlots = intent.getIntExtra("slots", 3).coerceIn(3, 5)
        val sampleLives = intent.getIntExtra("lives", sampleSlots).coerceIn(1, sampleSlots)
        val sampleSeconds = intent.getIntExtra("seconds", 25).coerceIn(0, 25)
        val runningCountdown = survivalPreview && intent.getBooleanExtra("runningCountdown", false)
        if (survivalPreview) {
            val letter = snapshot.requiredLetter?.firstOrNull() ?: 'а'
            snapshot = snapshot.copy(
                survival = SurvivalState(sampleLives, sampleSlots, 5),
                message = if (messageSample == "empty") "" else snapshot.message,
                hint = intent.getStringExtra("correction"),
                history = snapshot.history + List(sampleSlots - sampleLives) {
                    PlayedHistoryAction(PlayedAction(GameAction.Joker, snapshot.history.count { it is PlayedCity },
                        letter, origin = HistoryActionOrigin.LifeLost))
                },
                requiredLetter = if (sampleLives < sampleSlots) "*" else snapshot.requiredLetter,
                availableActions = if (sampleLives < sampleSlots) setOf(GameAction.TextHint) else GameAction.entries.toSet(),
            )
        }
        if (battlePreview) {
            val letters = when (language) {
                GameLanguage.English -> "aneio"
                GameLanguage.Ukrainian -> "аноіс"
                else -> "аниое"
            }
            val length = if (intent.getBooleanExtra("longLength", false)) BattleShield.Length(13, 1) else BattleShield.Length(7, 2)
            val all = listOf(BattleShield.Ending(letters[0]), length, BattleShield.Country(), BattleShield.Ending(letters[1]))
            val count = intent.getIntExtra("shields", 3).coerceIn(1, 4)
            val removed = intent.getIntExtra("removed", 0).coerceIn(0, count)
            val shields = all.take(count)
            val active = shields.getOrNull(removed)
            val progress = intent.getIntExtra("progress", 1).coerceIn(0, (active?.required ?: 1) - 1)
            val maximum = resources.getInteger(com.cosmicpickle.citychain.R.integer.battle_initial_health)
            val shieldStep = resources.getInteger(com.cosmicpickle.citychain.R.integer.battle_shield_value)
            snapshot = snapshot.copy(score = 4370,
                battle = BattleState(maximum, intent.getIntExtra("health", maximum).coerceIn((count - removed) * shieldStep, maximum),
                    shields, removed, progress, if (active is BattleShield.Country && progress > 0) "PL" else null,
                    letters.take(minOf(5, 2 + removed)).toList(), shieldValue = shieldStep))
        }
        run {
            resizeModel = ViewModelProvider(this)[ResizeFixtureModel::class.java]
            if (intent.getBooleanExtra("recordFrames", false)) {
                resizeModel!!.controller.onFrame = { resizeModel!!.frames.add(it) }
            }
            if (savedInstanceState == null) {
                val base = intent.getIntExtra("baseHeight", 0).takeIf { it > 0 }
                resizeModel!!.cache.fixtureBase = base
                resizeModel!!.cache.imeCache.value = ImeCacheState(true, ImeLayoutCache(base, base))
                resizeModel!!.controller.closedHeight = intent.getIntExtra("closedHeight", 0)
            }
            if (intent.hasExtra("availableHeight")) {
                resizeHeightPx = intent.getIntExtra("availableHeight", 0).takeIf { it > 0 }
                resizeIme = true
            }
        }
        // Let the edge-to-edge window dispatch its initial insets before the fixture
        // binds its seed to a portrait key. Never restart the game on later IME frames.
        var windowReady by mutableStateOf(!intent.hasExtra("baseHeight"))
        if (!windowReady) window.decorView.doOnPreDraw { windowReady = true }
        setContent {
            WindowInsets.systemBars
            if (!windowReady) return@setContent
            val initialFocus = remember { FocusRequester() }
            // Android may focus the first text editor when a new window enters touch mode.
            // Only the fresh debug fixture starts unfocused; reflow never clears user focus.
            LaunchedEffect(Unit) {
                if (savedInstanceState == null) {
                    initialFocus.requestFocus()
                }
            }
            var draft by rememberSaveable { mutableStateOf(snapshot.draft) }
            var cursorRequest by remember { mutableStateOf<DraftCursorRequest?>(null) }
            var cursorSequence by remember { mutableLongStateOf(0L) }
            val orientation = LocalConfiguration.current.orientation
            SideEffect {
                resizeModel?.controller?.observationsEnabled = orientation != Configuration.ORIENTATION_LANDSCAPE
            }
            // An unlabelled focus target on the debug canvas prevents Android's initial
            // editor focus; it adds no accessibility action or text to the presentation.
            Box(Modifier.fillMaxSize().focusRequester(initialFocus).focusTarget().semantics { testTagsAsResourceId = true }) {
              val observeInput = remember {
                  androidx.compose.ui.platform.PlatformTextInputInterceptor { request, next ->
                      next.startInputMethod(androidx.compose.ui.platform.PlatformTextInputMethodRequest { attrs ->
                          request.createInputConnection(attrs).also { liveInputConnection = it }
                      })
                  }
              }
              val content: @Composable () -> Unit = {
                val paused = intent.getBooleanExtra("paused", false)
                val frame = snapshot.copy(draft = draft, cursorRequest = cursorRequest)
                GameContent(if (paused) frame.copy(message = gameStrings().text(com.cosmicpickle.citychain.R.string.game_paused),
                    hint = null, canEdit = false, canSubmit = false) else frame,
                paused = paused, onPauseToggle = if (paused || landscapePreview) ({ event(if (paused) "Resume" else "Pause") }) else null,
                revisedLandscapeLayout = landscapePreview,
                revisedLandscapeToolbar = toolbarPreview,
                onDraft = { event(if (it.isEmpty()) "Clear" else "Draft:$it"); draft = it; cursorRequest = null },
                onSubmit = {
                    event("Submit:$draft")
                    if (shieldDestructionPreview) snapshot.battle?.takeIf { it.remaining > 0 }?.let { battle ->
                        val removed = battle.removed + 1
                        val letters = when (language) {
                            GameLanguage.English -> "aneio"
                            GameLanguage.Ukrainian -> "аноіс"
                            else -> "аниое"
                        }
                        snapshot = snapshot.copy(battle = BattleState(battle.maximumHealth, battle.health, battle.shields, removed, 0,
                                null, letters.take(minOf(5, 2 + removed)).toList(), shieldValue = battle.shieldValue))
                    }
                    if (actionPreview) snapshot.actionStock?.let {
                        snapshot = snapshot.copy(actionStock = it.copy(textHint = (it.textHint + 1).coerceAtMost(5)))
                    }
                },
                onHint = { if (snapshot.canEdit && snapshot.hint != null) {
                    event("Hint"); draft = snapshot.hint.orEmpty()
                    cursorRequest = DraftCursorRequest(++cursorSequence, snapshot.sessionId, 0, draft)
                    if (toolbarPreview) snapshot = snapshot.copy(hint = null)
                } },
                onRetry = { event("Retry") }, onBack = { event("Back") },
                onHistoryFrame = { historyFrame = it; Log.i("GameCorrectionHistory", it.toString()) },
                onEditorInfo = { inputType, options -> editorFlags = inputType to options; Log.i("GameCorrectionInput", "inputType=$inputType imeOptions=$options") },
                resize = resizeModel?.controller, resizeViewportPx = resizeHeightPx, imeOverride = resizeIme,
                motionOverride = motionOverride, scoreTarget = target.takeIf { bar },
                onCityHint = if (bar) ({ event("CityHint") }) else null,
                hintCostPoints = resources.getInteger(com.cosmicpickle.citychain.R.integer.city_hint_cost_points),
                booster = if (bar) remember {
                    if (survivalPreview) ScoreBooster.restore(BoosterRules(),
                        ScoreBooster.Remaining(if (fixture.endsWith("-multiplier")) 80_000L else sampleSeconds * 2000L, 0), true)
                        .let { if (runningCountdown) it.active(true, System.nanoTime()) else it }
                    else ScoreBooster().reward(0L).penalize(0L)
                } else null,
                onAction = { action ->
                    event("Action:$action")
                    if (actionPreview && action == GameAction.ChangeLetter) {
                        val pool = if (language == GameLanguage.English) "kmste" else "кмсвг"
                        val letters = pool.filter { it.toString() != snapshot.requiredLetter }.take(3).toList()
                        snapshot = snapshot.copy(letterOptions = letters)
                    }
                },
                onDismissLetters = { snapshot = snapshot.copy(letterOptions = emptyList()) },
                onActionLetter = { letter ->
                    event("Letter:$letter")
                    val old = snapshot.requiredLetter?.singleOrNull() ?: 'м'
                    snapshot = snapshot.copy(requiredLetter = letter.toString(), letterOptions = emptyList(),
                        history = snapshot.history + PlayedHistoryAction(PlayedAction(GameAction.ChangeLetter, 1, old, letter)),
                        actionStock = snapshot.actionStock?.let { it.copy(changeLetter = (it.changeLetter - 1).coerceAtLeast(0)) })
                })
              }
              if (bar || playerMoveMarkers || actionPreview) {
                  var theme by rememberSaveable {
                      mutableStateOf(AppThemeMode.entries.firstOrNull { it.code == intent.getStringExtra("theme") }
                          ?: AppThemeMode.Notebook)
                  }
                  CompositionLocalProvider(LocalGameLanguage provides language,
                      LocalGamePresentation provides GamePresentationProfiles.production.require(language)) {
                      CityGameTheme(theme, { theme = theme.next() }) {
                          content()
                      }
                  }
              } else if (intent.getBooleanExtra("recordInputConnection", false)) {
                  androidx.compose.ui.platform.InterceptPlatformTextInput(observeInput) { content() }
              } else content()
            }
        }
    }
}
