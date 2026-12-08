package com.cosmicpickle.citychain.domain.ai

import com.cosmicpickle.citychain.domain.language.GAME_LETTER_COUNT
import com.cosmicpickle.citychain.domain.language.letterIndex
import com.cosmicpickle.citychain.domain.model.GameLanguage
import kotlin.math.pow

private val languageWeights = GameLanguage.entries.associateWith { language ->
    DoubleArray(GAME_LETTER_COUNT) { 1.0 }.also { weights ->
        for ((letter, value) in availability(language)) weights[letterIndex(letter)] = value
    }
}

// One instance per game. Unlisted letters have no capitals and retain a positive weight.
internal class LetterWeights(language: GameLanguage) {
    private val base = languageWeights.getValue(language)
    private val current = base.copyOf()
    private val counts = IntArray(base.size)

    operator fun get(index: Int): Double = current[index]

    fun record(letter: Char) {
        val index = letterIndex(letter)
        counts[index]++
        current[index] = base[index] / (1.0 + counts[index]).pow(LETTER_REPEAT_ALPHA)
    }
}

// Fixed language data from the bundled cities-ru.sqlite (December 2026).
// Each value is (1 + C)^0.9, where C counts distinct PPLC city IDs by canonical
// firstLetter across all difficulties in that language. Changing beta requires
// manually replacing these constants. Catalog updates do not regenerate them.
private fun availability(language: GameLanguage): Map<Char, Double> = when (language) {
    GameLanguage.Russian -> mapOf(
        'а' to 14.822688982138954, // 19
        'б' to 18.770507427923377, // 25
        'в' to 10.752643127243294, // 13
        'г' to 7.943282347242816, // 9
        'д' to 12.125732532083186, // 15
        'е' to 1.8660659830736148, // 1
        'з' to 1.8660659830736148, // 1
        'и' to 1.8660659830736148, // 1
        'к' to 16.809509943796453, // 22
        'л' to 9.359725702851641, // 11
        'м' to 17.465865744991227, // 23
        'н' to 10.058865869794325, // 12
        'о' to 3.4822022531844965, // 3
        'п' to 17.465865744991227, // 23
        'р' to 5.76219877795131, // 6
        'с' to 17.465865744991227, // 23
        'т' to 10.058865869794325, // 12
        'у' to 2.6878753795222865, // 2
        'ф' to 4.256699612603923, // 4
        'х' to 5.76219877795131, // 6
        'ш' to 1.8660659830736148, // 1
        'э' to 2.6878753795222865, // 2
        'ю' to 1.8660659830736148, // 1
        'я' to 3.4822022531844965, // 3
    )
    GameLanguage.English -> mapOf(
        'a' to 14.822688982138954, // 19
        'b' to 19.41902351977134, // 26
        'c' to 10.058865869794325, // 12
        'd' to 8.654727864164496, // 10
        'f' to 4.256699612603923, // 4
        'g' to 7.224674055842076, // 8
        'h' to 7.224674055842076, // 8
        'i' to 1.8660659830736148, // 1
        'j' to 3.4822022531844965, // 3
        'k' to 10.752643127243294, // 13
        'l' to 9.359725702851641, // 11
        'm' to 17.465865744991227, // 23
        'n' to 10.058865869794325, // 12
        'o' to 4.256699612603923, // 4
        'p' to 16.809509943796453, // 22
        'q' to 1.8660659830736148, // 1
        'r' to 6.498019170849885, // 7
        's' to 18.11949159194239, // 24
        't' to 11.44147808674014, // 14
        'u' to 1.8660659830736148, // 1
        'v' to 6.498019170849885, // 7
        'w' to 5.76219877795131, // 6
        'y' to 4.256699612603923, // 4
        'z' to 1.8660659830736148, // 1
    )
    GameLanguage.Ukrainian -> mapOf(
        'а' to 15.488072227168734, // 20
        'б' to 18.770507427923377, // 25
        'в' to 10.752643127243294, // 13
        'г' to 8.654727864164496, // 10
        'д' to 12.125732532083186, // 15
        'е' to 2.6878753795222865, // 2
        'з' to 1.8660659830736148, // 1
        'к' to 16.809509943796453, // 22
        'л' to 9.359725702851641, // 11
        'м' to 16.809509943796453, // 22
        'н' to 10.058865869794325, // 12
        'о' to 3.4822022531844965, // 3
        'п' to 17.465865744991227, // 23
        'р' to 5.76219877795131, // 6
        'с' to 17.465865744991227, // 23
        'т' to 10.752643127243294, // 13
        'у' to 2.6878753795222865, // 2
        'ф' to 4.256699612603923, // 4
        'х' to 5.015752812467621, // 5
        'ш' to 1.8660659830736148, // 1
        'я' to 3.4822022531844965, // 3
        'є' to 1.8660659830736148, // 1
        'і' to 1.8660659830736148, // 1
    )
    GameLanguage.Spanish -> emptyMap()
}
