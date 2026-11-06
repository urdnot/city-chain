package com.example.citygame.domain.validation

import com.example.citygame.domain.language.*
import com.example.citygame.domain.model.*
import com.example.citygame.domain.search.*
import org.junit.Assert.*
import org.junit.Test

class PlayerMoveValidatorTest {
    private val ru = GameLanguage.Russian
    private val config = SessionConfig(ru, Difficulty.Medium, "rules-4", "catalog-4")
    private val rules = RussianCityLetterRules()
    private fun city(id: String, name: String, vararg aliases: String) = City(id, mapOf(ru to CityNames(name, aliases.toList())), "XX", location = GeoPoint(50.0, 30.0))
    private val moscow = city("moscow", "Москва", "Альфа")
    private val athens = city("athens", "Афины")
    private val paris = city("paris", "Париж")
    private fun move(city: City, player: Player = Player.App, points: Long = 0): Move {
        val end = rules.lastSymbol(city.names.getValue(ru).canonicalName) as CitySymbolResult.Found
        return Move(player, city, ru, end.letter, end.range, points)
    }
    private fun context(previous: City = moscow, revision: Long = 4, sessionId: String = "session", settings: SessionConfig = config) =
        ValidationContext(GameSession.newGame(sessionId, settings).withAcceptedHistory(listOf(move(previous))), revision)
    private fun lookup(cities: List<City>) = InMemoryPlayerCitiesLookup(cities, config.catalogVersion)
    private fun validator(vararg cities: City) = PlayerMoveValidator(CityNameResolver(lookup(cities.toList())), config.rulesVersion)
    private fun reason(result: ValidationResult) = (result as ValidationResult.Rejected).reason
    private fun pending(result: ValidationResult) = when (result) {
        is ValidationResult.Suggestions -> result.pending
        is ValidationResult.Ambiguous -> result.pending
        else -> error("No choice in $result")
    }

    @Test fun preparesCandidateAfterMoscowWithoutApplyingMove() {
        val before = context()
        val candidate = (validator(athens).validate("Афины", before) as ValidationResult.AcceptedCandidate).candidate
        assertEquals("Афины", candidate.playedName)
        assertEquals('а', candidate.firstLetter); assertEquals('н', candidate.nextLetter)
        assertEquals(LetterRange(3,4),candidate.letterRange)
        assertEquals(listOf(move(moscow)),before.session.history.moves)
        assertEquals(0L,before.session.humanScore); assertEquals(GameStatus.HumanTurn,before.session.status)
        assertEquals(setOf("moscow"),before.session.usedCityIds)
    }

    @Test fun rejectsWrongLetterAndUsedCityIncludingAlias() {
        val service = validator(moscow, paris)
        assertEquals(RejectionReason.WrongFirstLetter('а','п'),reason(service.validate("Париж",context())))
        assertEquals(RejectionReason.CityAlreadyUsed("moscow"),reason(service.validate("Альфа",context())))
    }

    @Test fun contextErrorsPrecedeLookupAndInput() {
        val delegate = lookup(listOf(athens))
        val spy = object : PlayerCitiesLookup by delegate {
            override fun findExact(normalizedKey: String): List<CityNameMatch> = error("Lookup must not run")
        }
        val service = PlayerMoveValidator(CityNameResolver(spy),config.rulesVersion)
        val appTurn = ValidationContext(GameSession.newGame("session",config),0)
        assertTrue(reason(service.validate("!",appTurn)) is RejectionReason.WrongTurn)
        val finished = context().let { it.copy(session=it.session.withAcceptedHistory(it.session.history.moves,GameResult.Abandoned)) }
        assertTrue(reason(service.validate("Афины",finished)) is RejectionReason.WrongTurn)
        assertTrue(reason(service.validate("!",context(settings=config.copy(catalogVersion="other")))) is RejectionReason.CatalogMismatch)
        assertTrue(reason(service.validate("!",context(settings=config.copy(rulesVersion="other")))) is RejectionReason.RulesMismatch)
        assertThrows(IllegalArgumentException::class.java) { context(revision = -1) }
        assertThrows(IllegalArgumentException::class.java) { PlayerMoveValidator(CityNameResolver(delegate)," ") }
    }

    @Test fun returnsInputFailuresAndNoMatchAsData() {
        val service = validator(athens)
        assertEquals(RejectionReason.InputTooLong(100),reason(service.validate("а".repeat(101),context())))
        assertEquals(RejectionReason.InvalidName(NameIssue.EmptyInput),reason(service.validate("",context())))
        val unsupported = reason(service.validate("А!",context())) as RejectionReason.InvalidName
        assertEquals(NameIssue.UnsupportedCharacter(LetterRange(1,2)),unsupported.issue)
        assertEquals(RejectionReason.NoMatch,reason(service.validate("Щщщщщщ",context())))
    }

    @Test fun exactAliasUsesItsOwnFirstLastAndUtf16Range() {
        val named = city("alias","Париж","Астрахань")
        val result = validator(named).validate("астрахань",context()) as ValidationResult.AcceptedCandidate
        val candidate = result.candidate
        assertEquals(MatchKind.Exact,result.matchKind)
        assertEquals(CityNameKind.Alias,candidate.nameKind)
        assertEquals("Астрахань",candidate.playedName); assertEquals("Париж",candidate.canonicalName)
        assertEquals('а',candidate.firstLetter); assertEquals('н',candidate.nextLetter)
        assertEquals(LetterRange(7,8),candidate.letterRange)
        assertSame(named,candidate.city); assertEquals("Париж",named.names.getValue(ru).canonicalName)
    }

    @Test fun rangesReferToOriginalNameIncludingDecomposedLetters() {
        val decomposed = "Ае\u0308"
        val target = city("alias","Париж",decomposed)
        val candidate = (validator(target).validate(decomposed,context()) as ValidationResult.AcceptedCandidate).candidate
        assertEquals(decomposed,candidate.playedName); assertEquals('е',candidate.nextLetter)
        assertEquals(LetterRange(1,3),candidate.letterRange)
        val tver = city("tver","Тверь")
        // A trusted prior move ending in т makes Тверь a valid next city.
        val requiredT = context(previous=city("start","Кронштадт"))
        val accepted = (validator(tver).validate("Тверь",requiredT) as ValidationResult.AcceptedCandidate).candidate
        assertEquals('р',accepted.nextLetter); assertEquals(LetterRange(3,4),accepted.letterRange)
    }

    @Test fun fuzzyAlwaysRequiresConfirmationEvenWithOneCandidate() {
        val service = validator(athens)
        val original = context()
        val suggestions = service.validate("Афниы",original) // two edits for a short word: no match
        assertTrue(suggestions is ValidationResult.Rejected)
        val fuzzy = service.validate("Афиныа",original) as ValidationResult.Suggestions
        assertEquals(MatchKind.Fuzzy,fuzzy.matchKind); assertEquals(1,fuzzy.candidates.size)
        val accepted = service.confirm(fuzzy.pending,"athens",original) as ValidationResult.AcceptedCandidate
        assertEquals(MatchKind.Fuzzy,accepted.matchKind)
        assertEquals("Афины",accepted.candidate.playedName)
    }

    @Test fun firstLetterTypoIsResolvedBeforeLetterValidation() {
        val service = validator(moscow)
        val original = context(previous=city("start","Пермь")) // requires м
        val fuzzy = service.validate("Носква",original) as ValidationResult.Suggestions
        assertEquals(CandidateEligibility.Available,fuzzy.candidates.single().eligibility)
        assertTrue(service.confirm(fuzzy.pending,"moscow",original) is ValidationResult.AcceptedCandidate)
    }

    @Test fun homonymsIncludeUsedAndUnusedIdsWithMetadataAndReasons() {
        val used = city("used","Анапа")
        val unused = city("unused","Анапа")
        val service = validator(used,unused)
        val original = context(previous=used)
        val ambiguous = service.validate("Анапа",original) as ValidationResult.Ambiguous
        assertEquals(setOf("used","unused"),ambiguous.candidates.map { it.cityId }.toSet())
        assertEquals("XX",ambiguous.candidates.first().city.countryCode)
        assertNotNull(ambiguous.candidates.first().city.location)
        assertTrue(ambiguous.candidates.single { it.cityId=="used" }.eligibility is CandidateEligibility.Unavailable)
        assertEquals(RejectionReason.CityAlreadyUsed("used"),reason(service.confirm(ambiguous.pending,"used",original)))
        assertTrue(service.confirm(ambiguous.pending,"unused",original) is ValidationResult.AcceptedCandidate)
        assertThrows(UnsupportedOperationException::class.java) { (ambiguous.candidates as MutableList).clear() }
    }

    @Test fun invalidExactIsNotReplacedWithFuzzyAndWrongLetterSuggestionsRemainExplainable() {
        val delegate = lookup(listOf(paris,city("similar","Париз")))
        val spy = object : PlayerCitiesLookup by delegate {
            override fun findSimilar(normalizedKey: String,maxDistance: Int): List<CityNameMatch> = error("No fuzzy after exact")
        }
        val service = PlayerMoveValidator(CityNameResolver(spy),config.rulesVersion)
        assertEquals(RejectionReason.WrongFirstLetter('а','п'),reason(service.validate("Париж",context())))
        val fuzzyService = validator(paris)
        val fuzzy = fuzzyService.validate("Париз",context()) as ValidationResult.Suggestions
        assertEquals(CandidateEligibility.Unavailable(RejectionReason.WrongFirstLetter('а','п')),fuzzy.candidates.single().eligibility)
        assertEquals(RejectionReason.WrongFirstLetter('а','п'),reason(fuzzyService.confirm(fuzzy.pending,"paris",context())))
    }

    @Test fun gameDifficultyDoesNotFilterHumanCityLookup() {
        val service = validator(athens)
        Difficulty.entries.forEach { difficulty ->
            assertTrue(service.validate("Афины",context(settings=config.copy(difficulty=difficulty))) is ValidationResult.AcceptedCandidate)
        }
    }

    @Test fun confirmationChecksEverySnapshotComponentBeforeChoice() {
        val service = validator(athens)
        val original = context()
        val selection = pending(service.validate("Афина",original))
        val changed = listOf(original.copy(requestRevision=5),context(sessionId="other"),
            context(settings=config.copy(catalogVersion="other")),context(settings=config.copy(rulesVersion="other")),
            context(settings=config.copy(difficulty=Difficulty.Expert)),
            context(previous=city("other-history","Москва")),
            original.copy(session=original.session.withAcceptedHistory(original.session.history.moves,GameResult.Abandoned)),
            original.copy(session=original.session.withAcceptedHistory(original.session.history.moves+move(athens,Player.Human,7))))
        changed.forEach { assertEquals(RejectionReason.StaleChoice,reason(service.confirm(selection,"not-in-list",it))) }
        assertEquals(RejectionReason.InvalidChoice,reason(service.confirm(selection,"not-in-list",original)))
        assertTrue(service.confirm(selection,"athens",context()) is ValidationResult.AcceptedCandidate) // equivalent, different session object
    }

    @Test fun sameLengthHistoryWithDifferentScoreIsStale() {
        val third = city("third","Тула")
        fun snapshot(points: Long) = ValidationContext(GameSession.newGame("session",config)
            .withAcceptedHistory(listOf(move(moscow),move(athens,Player.Human,points),move(third))),4)
        val service = validator(city("astrakhan","Астрахань"))
        val original = snapshot(7)
        val selection = pending(service.validate("Астрахан",original))
        assertEquals(RejectionReason.StaleChoice,reason(service.confirm(selection,"astrakhan",snapshot(8))))
    }

    @Test fun confirmRelooksUpIdAndVariantButNeverRepeatsFuzzy() {
        val delegate = lookup(listOf(athens))
        var exactCalls = 0; var fuzzyCalls = 0; var nameCalls = 0
        var available = true
        val spy = object : PlayerCitiesLookup by delegate {
            override fun findExact(normalizedKey: String): List<CityNameMatch> { exactCalls++; return delegate.findExact(normalizedKey) }
            override fun findSimilar(normalizedKey: String,maxDistance: Int): List<CityNameMatch> { fuzzyCalls++; return delegate.findSimilar(normalizedKey,maxDistance) }
            override fun findName(cityId: String,playedName: String): CatalogName? { nameCalls++; return if(available) delegate.findName(cityId,playedName) else null }
        }
        val service = PlayerMoveValidator(CityNameResolver(spy),config.rulesVersion)
        val original = context()
        val selection = pending(service.validate("Афина",original))
        assertTrue(service.confirm(selection,"athens",original) is ValidationResult.AcceptedCandidate)
        available = false
        assertEquals(RejectionReason.InvalidChoice,reason(service.confirm(selection,"athens",original)))
        assertEquals(1,exactCalls); assertEquals(1,fuzzyCalls); assertEquals(2,nameCalls)
    }

    @Test fun repeatedConfirmationAndAllOutcomesPreserveSessionAndCatalog() {
        val service = validator(athens,paris,moscow)
        val original = context()
        val history = original.session.history.moves.toList()
        val names = moscow.names.toMap()
        val selection = pending(service.validate("Афина",original))
        val first = service.confirm(selection,"athens",original) as ValidationResult.AcceptedCandidate
        val second = service.confirm(selection,"athens",original) as ValidationResult.AcceptedCandidate
        assertEquals(first.candidate.playedName,second.candidate.playedName)
        service.validate("Афины",original); service.validate("Париж",original); service.validate("!",original)
        service.confirm(selection,"absent",original); service.confirm(selection,"athens",original.copy(requestRevision=99))
        assertEquals(history,original.session.history.moves); assertEquals(names,moscow.names)
        assertEquals(GameStatus.HumanTurn,original.session.status); assertEquals(0L,original.session.humanScore)
        assertEquals(setOf("moscow"),original.session.usedCityIds)
        assertThrows(UnsupportedOperationException::class.java) { (selection.candidates as MutableList).clear() }
    }
}
