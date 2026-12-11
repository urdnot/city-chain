package com.cosmicpickle.citychain.data.scores

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import android.icu.text.Normalizer2
import android.icu.text.UnicodeSet
import android.icu.util.ULocale

enum class ScoreInputIssue { EmptyName, NameTooLong, ExcessDiacritics, InvalidName, NegativeScore }

object HighScoreValidation {
    private val nfc = Normalizer2.getNFCInstance()
    private val nfd = Normalizer2.getNFDInstance()
    private val marks = UnicodeSet("[:M:]").freeze()
    private val forbidden = UnicodeSet("[[:Cc:][:Cf:][:Cs:][:Zl:][:Zp:][:Default_Ignorable_Code_Point:]]").freeze()
    private val spaces = UnicodeSet("[:Zs:]").freeze()

    // API 24 lacks string emoji properties. Treat only complete subdivision flags
    // as one flag during inspection. The stored text keeps the original tags.
    private val subdivisionFlags = listOf("gbeng", "gbsct", "gbwls").map { code ->
        buildString {
            appendCodePoint(0x1F3F4)
            code.forEach { appendCodePoint(0xE0000 + it.code) }
            appendCodePoint(0xE007F)
        }
    }

    fun normalized(name: String): String = nfc.normalize(name.trim { spaces.contains(it.code) })

    fun validate(playerName: String, score: Long): ScoreInputIssue? =
        validateNormalized(normalized(playerName), score)

    fun validateNormalized(name: String, score: Long): ScoreInputIssue? {
        if (score < 0) return ScoreInputIssue.NegativeScore
        if (name.codePointCount(0, name.length) > 100) return ScoreInputIssue.NameTooLong
        return inspect(name, enforceLimits = true)
    }

    // Older releases may have counted the same stored emoji as fewer graphemes.
    internal fun isSafeStoredName(name: String) = inspect(name, enforceLimits = false) == null

    private fun inspect(name: String, enforceLimits: Boolean): ScoreInputIssue? {
        val text = subdivisionFlags.fold(name) { value, flag -> value.replace(flag, "🏴") }
        val breaks = if (enforceLimits) BreakIterator.getCharacterInstance(ULocale.ROOT).apply {
            setText(text)
            first()
        } else null
        var start = 0
        var count = 0
        var visible = false
        while (start < text.length) {
            val end = breaks?.next() ?: text.length
            if (++count > 20) return ScoreInputIssue.NameTooLong
            val cluster = text.substring(start, end)
            var accents = 0
            val decomposed = nfd.normalize(cluster)
            var offset = 0
            while (offset < decomposed.length) {
                val cp = decomposed.codePointAt(offset)
                offset += Character.charCount(cp)
                if (cp == 0x200C || cp == 0x200D || UCharacter.hasBinaryProperty(cp, UProperty.VARIATION_SELECTOR)) continue
                if (forbidden.contains(cp)) return ScoreInputIssue.InvalidName
                if (marks.contains(cp)) {
                    if (enforceLimits && ++accents > 4) return ScoreInputIssue.ExcessDiacritics
                } else if (!spaces.contains(cp) && cp != 0x2800) visible = true
            }
            start = end
        }
        return if (visible) null else ScoreInputIssue.EmptyName
    }
}
