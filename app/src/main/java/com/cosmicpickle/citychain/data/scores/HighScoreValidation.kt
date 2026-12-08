package com.cosmicpickle.citychain.data.scores

import com.ibm.icu.lang.UCharacter
import com.ibm.icu.lang.UProperty
import com.ibm.icu.text.BreakIterator
import com.ibm.icu.text.Normalizer2
import com.ibm.icu.text.UnicodeSet
import com.ibm.icu.util.ULocale

enum class ScoreInputIssue { EmptyName, NameTooLong, ExcessDiacritics, InvalidName, NegativeScore }

object HighScoreValidation {
    private val nfc = Normalizer2.getNFCInstance()
    private val nfd = Normalizer2.getNFDInstance()
    private val marks = UnicodeSet("[:M:]").freeze()
    private val forbidden = UnicodeSet("[[:Cc:][:Cf:][:Cs:][:Zl:][:Zp:][:Default_Ignorable_Code_Point:]]").freeze()
    private val spaces = UnicodeSet("[:Zs:]").freeze()

    fun normalized(name: String): String = nfc.normalize(name.trim { spaces.contains(it.code) })

    fun validate(playerName: String, score: Long): ScoreInputIssue? =
        validateNormalized(normalized(playerName), score)

    fun validateNormalized(name: String, score: Long): ScoreInputIssue? {
        if (score < 0) return ScoreInputIssue.NegativeScore
        if (name.codePointCount(0, name.length) > 100) return ScoreInputIssue.NameTooLong
        val breaks = BreakIterator.getCharacterInstance(ULocale.ROOT)
        breaks.setText(name)
        var start = breaks.first()
        var count = 0
        var visible = false
        while (true) {
            val end = breaks.next()
            if (end == BreakIterator.DONE) break
            if (++count > 20) return ScoreInputIssue.NameTooLong
            val cluster = name.substring(start, end)
            var accents = 0
            val decomposed = nfd.normalize(cluster)
            var offset = 0
            while (offset < decomposed.length) {
                val cp = decomposed.codePointAt(offset)
                offset += Character.charCount(cp)
                if (cp == 0x200C || cp == 0x200D || UCharacter.hasBinaryProperty(cp, UProperty.VARIATION_SELECTOR)) continue
                if (cp in 0xE0020..0xE007F && UCharacter.hasBinaryProperty(cluster, UProperty.RGI_EMOJI_TAG_SEQUENCE)) continue
                if (forbidden.contains(cp)) return ScoreInputIssue.InvalidName
                if (marks.contains(cp)) {
                    if (++accents > 4) return ScoreInputIssue.ExcessDiacritics
                } else if (!spaces.contains(cp) && cp != 0x2800) visible = true
            }
            start = end
        }
        return if (visible) null else ScoreInputIssue.EmptyName
    }
}
