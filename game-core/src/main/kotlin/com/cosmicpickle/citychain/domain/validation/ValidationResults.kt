package com.cosmicpickle.citychain.domain.validation

import com.cosmicpickle.citychain.domain.language.NameIssue
import com.cosmicpickle.citychain.domain.model.*
import com.cosmicpickle.citychain.domain.search.*

data class ValidationContext(val session: GameSession, val requestRevision: Long) {
    init { require(requestRevision >= 0) { "requestRevision must be nonnegative" } }

    internal fun sameSnapshot(other: ValidationContext): Boolean = requestRevision == other.requestRevision &&
        session.sessionId == other.session.sessionId && session.config == other.session.config &&
        session.status == other.session.status && session.history.moves == other.session.history.moves
}

sealed interface RejectionReason {
    data class WrongTurn(val actual: GameStatus) : RejectionReason
    data class CatalogMismatch(val expected: String, val actual: String) : RejectionReason
    data class RulesMismatch(val expected: String, val actual: String) : RejectionReason
    data class UnsupportedLanguage(val expected: GameLanguage, val actual: GameLanguage) : RejectionReason
    data class InputTooLong(val maximum: Int) : RejectionReason
    data class InvalidName(val issue: NameIssue) : RejectionReason
    data object NoMatch : RejectionReason
    data class CityAlreadyUsed(val cityId: String) : RejectionReason
    data class WrongFirstLetter(val expected: Char, val actual: Char) : RejectionReason
    data object StaleChoice : RejectionReason
    data object InvalidChoice : RejectionReason
}

sealed interface CandidateEligibility {
    data object Available : CandidateEligibility
    data class Unavailable(val reason: RejectionReason) : CandidateEligibility
}

class ValidatedCandidate internal constructor(val match: CityNameMatch, val eligibility: CandidateEligibility) {
    val city: City get() = match.name.city
    val cityId: String get() = match.name.cityId
    val playedName: String get() = match.name.playedName
    val canonicalName: String get() = match.name.canonicalName
    val nameKind: CityNameKind get() = match.name.nameKind
    val distance: Int get() = match.distance
    val firstLetter: Char get() = match.name.firstSymbol.letter
    val nextLetter: Char get() = match.name.lastSymbol.letter
    val letterRange: LetterRange get() = match.name.lastSymbol.range
}

/** Not a game phase or a persisted session; no mutable consumption flag. */
class PendingSelection internal constructor(
    internal val context: ValidationContext,
    val matchKind: MatchKind,
    candidates: List<ValidatedCandidate>,
) {
    val candidates: List<ValidatedCandidate> = immutableList(candidates)
}

sealed interface ValidationResult {
    class AcceptedCandidate internal constructor(val candidate: ValidatedCandidate, val matchKind: MatchKind) : ValidationResult
    class Suggestions internal constructor(val pending: PendingSelection) : ValidationResult {
        val matchKind = MatchKind.Fuzzy
        val candidates: List<ValidatedCandidate> get() = pending.candidates
    }
    class Ambiguous internal constructor(val pending: PendingSelection) : ValidationResult {
        val matchKind = MatchKind.Exact
        val candidates: List<ValidatedCandidate> get() = pending.candidates
    }
    data class Rejected(val reason: RejectionReason) : ValidationResult
}
