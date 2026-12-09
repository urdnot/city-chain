package com.cosmicpickle.citychain.session

import com.cosmicpickle.citychain.data.settings.HistoryLinkSettings
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HistoryLinksTest {
    private val first = "https://www.geonames.org/123/"
    private val second = "https://www.geonames.org/456/"

    @Test fun cancelForgetsCheckAndOnlyConfirmedChoiceSkipsFuturePrompts() = runTest {
        var writes = 0
        val gate = CompletableDeferred<Unit>()
        val settings = object : HistoryLinkSettings {
            override suspend fun skipsHistoryConfirmation() = writes > 0
            override suspend fun rememberHistoryConfirmation() { gate.await(); writes++ }
        }
        val links = HistoryLinks(this, settings)
        fun select(url: String): HistoryLinkRequest {
            links.select(url)
            testScheduler.runCurrent()
            return requireNotNull(links.request.value)
        }
        val cancelled = select(first)
        links.toggle(cancelled.id)
        links.dismiss(cancelled.id)
        assertEquals(0, writes)
        val once = select(first)
        assertFalse(once.checked)
        links.confirm(cancelled.id)
        links.confirm(once.id)
        assertEquals(first, links.takeOpening(once.id)?.url)
        assertEquals(0, writes)
        val remembered = select(first)
        links.toggle(remembered.id)
        links.confirm(remembered.id)
        links.confirm(remembered.id)
        links.select(second)
        testScheduler.runCurrent()
        assertNull(links.takeOpening(remembered.id))
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(1, writes)
        assertEquals(first, links.takeOpening(remembered.id)?.url)
        assertNull(links.takeOpening(remembered.id))
        assertEquals(second, links.takeOpening(select(second).id)?.url)
    }

    @Test fun storageErrorsRequireConsentAndStillAllowOneExplicitLaunch() = runTest {
        val links = HistoryLinks(this, object : HistoryLinkSettings {
            override suspend fun skipsHistoryConfirmation(): Boolean = throw IOException()
            override suspend fun rememberHistoryConfirmation(): Unit = throw IOException()
        })
        links.select(first)
        testScheduler.runCurrent()
        val question = requireNotNull(links.request.value)
        assertEquals(LinkPhase.Asking, question.phase)
        links.toggle(question.id)
        links.confirm(question.id)
        testScheduler.runCurrent()
        assertTrue(requireNotNull(links.takeOpening(question.id)).writeFailed)
        links.select(second)
        testScheduler.runCurrent()
        assertEquals(LinkPhase.Asking, links.request.value?.phase)
        links.clear()
        assertNull(links.request.value)
    }
}
