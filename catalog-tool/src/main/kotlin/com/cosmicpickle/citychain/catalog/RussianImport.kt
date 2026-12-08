package com.cosmicpickle.citychain.catalog

import com.cosmicpickle.citychain.catalog.compat.OfflineLanguageProfiles

import com.cosmicpickle.citychain.domain.language.*
import com.cosmicpickle.citychain.domain.model.GameLanguage
import java.nio.file.Files
import java.nio.file.Path

const val RU_IMPORT_POLICY_VERSION = "ru-feature-manual-v2"
const val RU_FEATURE_POLICY_VERSION = "allowed-feature-codes-v1"
const val RU_ALLOWED_FEATURE_CODES = "PPL,PPLA,PPLA2,PPLA3,PPLA4,PPLA5,PPLC,PPLCD"
const val RU_MANUAL_POLICY_VERSION = "ru-supplemental-geonameid-v1"
internal val russianFeatures = RU_ALLOWED_FEATURE_CODES.split(',').toSet()
internal const val MANUAL_ID_BASE = 3_000_000_000_000L
internal fun currentRussian(profile: GameLanguageProfile) = profile.language == GameLanguage.Russian &&
    profile.rulesVersion == GameLanguageProfiles.RUSSIAN_VERSION && profile.normalizationVersion == GameLanguageProfiles.RUSSIAN_VERSION
internal fun importPolicy(profile: GameLanguageProfile) = when {
    profile == GameLanguageProfiles.ukrainian -> UK_IMPORT_POLICY_VERSION
    OfflineLanguageProfiles.isEnglish(profile) -> EN_IMPORT_POLICY_VERSION
    currentRussian(profile) -> RU_IMPORT_POLICY_VERSION
    else -> IMPORT_POLICY_VERSION
}

internal data class RussianNameDecision(val nameId: Long, val cityId: Long, val source: String,
    val line: Long, val kind: String, val display: String, var key: String = "",
    var decision: String = "skipped", var reason: String = "", var retainedId: Long? = null)

internal fun invalidRussianName(display: String, profile: GameLanguageProfile): Pair<String,String> {
    val result = profile.normalizer.normalize(display)
    val issue = (result as? NameNormalizationResult.InvalidName)?.issue
    val detail = if (issue is NameIssue.UnsupportedCharacter) {
        val start = issue.range.startInclusive
        "U+${display.codePointAt(start).toString(16).uppercase().padStart(4,'0')} at UTF16=$start"
    } else result.toString()
    return (if(result is NameNormalizationResult.Success) "names.no_playable_letter" else "names.invalid_name") to detail
}

internal fun writeRussianDecisions(directory: Path, decisions: List<RussianNameDecision>) {
    Files.createDirectories(directory)
    fun clean(value: Any?) = (value?.toString() ?: "").replace("\t","\\t").replace("\r","\\r").replace("\n","\\n").replace("\u0000","\\0")
    for ((file, rows) in listOf("ru-name-provenance.tsv" to decisions,
        "supplemental-name-decisions.tsv" to decisions.filter { it.kind == "manual_supplement" })) {
        Files.newBufferedWriter(directory.resolve(file)).use { writer ->
            writer.appendLine("nameId\tcityId\tsource\tsourceLine\tsourceKind\tdisplayName\tnormalizedKey\tdecision\treason\tretainedId")
            rows.forEach { row -> writer.appendLine(listOf(row.nameId,row.cityId,row.source,row.line,row.kind,row.display,row.key,row.decision,row.reason,row.retainedId).joinToString("\t",transform=::clean)) }
        }
    }
}
