package com.cosmicpickle.citychain.domain.catalog

import org.junit.Assert.*
import org.junit.Test
import com.cosmicpickle.citychain.domain.search.InMemoryPlayerCitiesLookup

class InMemoryAICitiesStoreTest {
    private fun selected(store: AICitiesStore, letter: Char? = null, limit: Int = 3): List<AICandidate> =
        buildList { store.visitCandidates(AICandidateQuery(letter, limit), ::add) }

    @Test fun canonicalFilterStartQueryAndSnapshot() {
        val petersburg = rankedCity("1", "Санкт-Петербург", aliases = listOf("Питер"))
        val source = mutableListOf(petersburg, rankedCity("2", "Пермь"), rankedCity("3", "Ёлки"))
        val store = InMemoryAICitiesStore(source, "snapshot-1")
        source.clear()
        assertEquals(listOf("1", "2", "3"), selected(store).map { it.cityId })
        assertEquals(listOf("2"), selected(store, 'п').map { it.cityId })
        assertEquals(listOf("3"), selected(store, 'е').map { it.cityId })
        assertTrue(selected(store, 'я').isEmpty())
        assertSame(petersburg.data, store.find("1"))
        assertNull(store.find("missing"))
        assertEquals("snapshot-1", store.catalogVersion)
    }

    @Test fun rejectsBadPreparedDataAndLimits() {
        val candidate = rankedCity("1")
        assertThrows(IllegalArgumentException::class.java) {
            InMemoryAICitiesStore(listOf(candidate, candidate), "v1")
        }
        listOf("Moscow", "ьъый", "Москва!").forEach { name ->
            assertThrows(IllegalArgumentException::class.java) {
                InMemoryAICitiesStore(listOf(rankedCity("1", name)), "v1")
            }
        }
        assertThrows(IllegalArgumentException::class.java) { InMemoryAICitiesStore(emptyList(), " ") }
        listOf(0, 4).forEach { limit ->
            assertThrows(IllegalArgumentException::class.java) { AICandidateQuery(null, limit) }
        }
        assertTrue(selected(InMemoryAICitiesStore(emptyList(), "v1")).isEmpty())
    }

    @Test fun consumerFailuresPropagateAndDoNotCorruptSnapshot() {
        val store = InMemoryAICitiesStore(listOf(rankedCity("1")), "v1")
        val failure = IllegalStateException("consumer failed")
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            store.visitCandidates(AICandidateQuery(null, 3)) { throw failure }
        })
        assertEquals(listOf("1"), selected(store).map { it.cityId })
    }

    @Test fun aliasesShareIndicatorsAndNeverMultiplyAiCandidates() {
        val candidate = rankedCity("1", "Санкт-Петербург", aliases = listOf("Питер", "Ленинград"))
        val ai = InMemoryAICitiesStore(listOf(candidate), "v1")
        val human = InMemoryPlayerCitiesLookup(listOf(candidate.testCity(listOf("Питер", "Ленинград"))), "v1")
        val canonical = human.findName("1", "Санкт-Петербург")!!
        val alias = human.findName("1", "Питер")!!
        assertSame(ai.find(canonical.cityId), ai.find(alias.cityId))
        assertEquals(listOf("Санкт-Петербург"), selected(ai).map { it.canonicalName })
        assertTrue(selected(ai, 'п').isEmpty())
    }
}
