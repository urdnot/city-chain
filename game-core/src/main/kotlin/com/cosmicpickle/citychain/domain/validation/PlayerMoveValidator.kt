package com.cosmicpickle.citychain.domain.validation

import com.cosmicpickle.citychain.domain.model.GameStatus
import com.cosmicpickle.citychain.domain.search.*

class PlayerMoveValidator(private val resolver: CityNameResolver, val rulesVersion: String) {
    init { require(rulesVersion.isNotBlank()) { "rulesVersion must not be blank" } }

    fun validate(input: String, context: ValidationContext, exactOnly: Boolean = false): ValidationResult {
        contextFailure(context)?.let { return ValidationResult.Rejected(it) }
        return when (val result = resolver.resolve(input, context.session.playerRequiredLetter, exactOnly)) {
            is NameResolution.Invalid -> ValidationResult.Rejected(when (val reason = result.reason) {
                is InputIssue.TooLong -> RejectionReason.InputTooLong(reason.maximum)
                is InputIssue.InvalidName -> RejectionReason.InvalidName(reason.issue)
            })
            NameResolution.NoMatch -> ValidationResult.Rejected(RejectionReason.NoMatch)
            is NameResolution.Exact -> {
                val candidates = result.candidates.map { evaluate(it, context) }
                if (candidates.size == 1) acceptOrReject(candidates.single(), MatchKind.Exact)
                else ValidationResult.Ambiguous(PendingSelection(context, MatchKind.Exact, candidates))
            }
            is NameResolution.Fuzzy -> ValidationResult.Suggestions(PendingSelection(context, MatchKind.Fuzzy,
                result.candidates.map { evaluate(it, context) }))
        }
    }

    fun confirm(pending: PendingSelection, selectedCityId: String, context: ValidationContext): ValidationResult {
        if (!pending.context.sameSnapshot(context)) return ValidationResult.Rejected(RejectionReason.StaleChoice)
        val selected = pending.candidates.singleOrNull { it.cityId == selectedCityId }
            ?: return ValidationResult.Rejected(RejectionReason.InvalidChoice)
        contextFailure(context)?.let { return ValidationResult.Rejected(it) }
        val current = resolver.lookup.findName(selectedCityId, selected.playedName)
            ?: return ValidationResult.Rejected(RejectionReason.InvalidChoice)
        if (current.city != selected.city || current.language != selected.match.name.language ||
            current.normalizedKey != selected.match.name.normalizedKey || current.nameKind != selected.nameKind ||
            current.firstSymbol != selected.match.name.firstSymbol || current.lastSymbol != selected.match.name.lastSymbol) {
            return ValidationResult.Rejected(RejectionReason.InvalidChoice)
        }
        return acceptOrReject(evaluate(CityNameMatch(current, selected.distance), context), pending.matchKind)
    }

    private fun contextFailure(context: ValidationContext): RejectionReason? {
        val session = context.session
        if (session.status != GameStatus.HumanTurn) return RejectionReason.WrongTurn(session.status)
        if (session.config.language != resolver.lookup.language) return RejectionReason.UnsupportedLanguage(session.config.language, resolver.lookup.language)
        if (session.config.catalogVersion != resolver.lookup.catalogVersion) return RejectionReason.CatalogMismatch(session.config.catalogVersion, resolver.lookup.catalogVersion)
        if (session.config.rulesVersion != rulesVersion) return RejectionReason.RulesMismatch(session.config.rulesVersion, rulesVersion)
        return null
    }

    internal fun evaluate(match: CityNameMatch, context: ValidationContext): ValidatedCandidate {
        val reason = when {
            match.name.cityId in context.session.usedCityIds -> RejectionReason.CityAlreadyUsed(match.name.cityId)
            context.session.playerRequiredLetter != null && context.session.playerRequiredLetter != match.name.firstSymbol.letter ->
                RejectionReason.WrongFirstLetter(requireNotNull(context.session.playerRequiredLetter), match.name.firstSymbol.letter)
            else -> null
        }
        return ValidatedCandidate(match, reason?.let(CandidateEligibility::Unavailable) ?: CandidateEligibility.Available)
    }

    private fun acceptOrReject(candidate: ValidatedCandidate, kind: MatchKind): ValidationResult = when (val eligibility = candidate.eligibility) {
        CandidateEligibility.Available -> ValidationResult.AcceptedCandidate(candidate, kind)
        is CandidateEligibility.Unavailable -> ValidationResult.Rejected(eligibility.reason)
    }
}
