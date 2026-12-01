package com.example.citygame.ui.game

import com.example.citygame.data.settings.PortraitWindow
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class StableImePolicyTest {
    private val sizes = listOf(150, 90, 100, 70)
    private val closed = ImeMotion(0, 0, 0)
    private fun StableImePolicy.at(available: Int, motion: ImeMotion = closed,
        base: Int? = null, heights: List<Int> = sizes) = measure(1500, available, heights, 8, base, motion)
    private fun opened(height: Int) = ImeMotion(height, height, height)

    @Test fun closedWindowRecomputesProvisionalBaseAndRestoresOnlyMatchingGeometry() {
        val p = StableImePolicy()
        val full = PortraitWindow(1100, 1800, 240)
        fun measure(w: PortraitWindow, base: Int? = null) =
            p.measure(w.heightPx, w.heightPx, sizes, 8, base, closed, portraitWindow = w).targetHeight
        assertEquals(600, measure(full.copy(heightPx = 900)))
        assertEquals(1200, measure(full))
        assertEquals(1020, measure(full, 1020)) // DataStore finished loading after first placement.
        val open = opened(800)
        p.measure(1800, 1000, sizes, 8, 1020, open, portraitWindow = full)
        val token = p.generation
        assertEquals(1000 to 1000, p.observation(token, 1000))
        p.measure(1800, 1000, sizes, 8, null, open, portraitWindow = full.copy(widthPx = 900))
        assertNull(p.observation(token, 1000))
        assertEquals(1200, measure(full.copy(densityDpi = 320)))
        assertEquals(1000, measure(full, 1000))
    }

    @Test fun lateCorrectionAfterAcceptanceUsesOriginalBaseEvenAfterCacheEcho() {
        val p = StableImePolicy()
        p.at(1500, base = 1000)
        p.at(586, opened(1280), base = 1000)
        p.accept(p.generation, 586)
        p.at(586, opened(1280), base = 586)
        assertEquals(1000, p.at(1314, opened(552), base = 586).targetHeight)
        p.accept(p.generation, 1314)
        assertEquals(1000, p.at(1500, base = 1000).targetHeight)
    }

    @Test fun samplerConfirmsAtDeadlinesAndTracksCorrectionsUntilCancelled() = runTest {
        val samples = mutableListOf<Long>()
        val commits = mutableListOf<Pair<Long, Int>>()
        var height = 1352
        fun start() = backgroundScope.launch {
            sampleStableIme({ testScheduler.currentTime }, {
                samples.add(testScheduler.currentTime)
                height
            }) { commits.add(testScheduler.currentTime to it) }
        }
        val job = start()
        advanceTimeBy(300)
        assertTrue(samples.isEmpty())
        advanceTimeBy(200)
        assertEquals(listOf(300L, 350L, 400L, 450L), samples)
        assertTrue(commits.isEmpty())
        runCurrent()
        height = 552
        advanceTimeBy(251)
        assertEquals(listOf(500L to 1352, 750L to 552), commits)
        job.cancel()
        val second = start()
        val origin = testScheduler.currentTime
        advanceTimeBy(450)
        height = 500
        advanceTimeBy(200)
        assertEquals(2, commits.size)
        runCurrent()
        assertEquals(origin + 650 to 500, commits.last())
        second.cancel()
        for (elapsed in listOf(100L, 350L)) {
            val interrupted = start()
            advanceTimeBy(elapsed)
            interrupted.cancel()
            advanceTimeBy(600)
            assertEquals(3, commits.size)
        }
    }

    @Test fun firstPlacementUsesCachedOrTwoThirdsWithoutProvisionalPose() {
        assertEquals(1000, StableImePolicy().at(1500).targetHeight)
        assertEquals(900, StableImePolicy().at(1500, base = 900).targetHeight)
        assertEquals(1000, StableImePolicy().at(1500, base = 2000).targetHeight)
        assertEquals(1000, StableImePolicy().at(1500, base = 100).targetHeight)
    }
    @Test fun fittingBaselineNeverExpandsDuringOpeningOrClosing() {
        val p = StableImePolicy(); val first = p.at(1500, base = 900)
        for (a in listOf(1400, 1200, 950)) {
            assertEquals(first.offsets, p.at(a, ImeMotion(1500-a, 0, 550)).offsets)
        }
        p.at(950, opened(550))
        assertNull(p.observation(p.generation, 949))
        assertEquals(950 to 900, p.observation(p.generation, 950))
        val oldToken = p.generation
        for (a in listOf(960, 1100, 1400)) {
            assertEquals(first.offsets, p.at(a, ImeMotion(1500-a, 550, 0)).offsets)
            assertNull(p.observation(oldToken, a))
            assertNull(p.observation(p.generation, a))
        }
        assertEquals(first.offsets, p.at(1500).offsets)
    }
    @Test fun necessaryShrinkHasNoPreliminaryDownwardTargetAndPromotesOnlyCompletedA() {
        val p = StableImePolicy(); var last = p.at(1500).offsets
        for (a in listOf(1400, 1100, 900, 800)) {
            val next = p.at(a, ImeMotion(1500-a, 0, 700))
            assertTrue(next.offsets.zip(last).all { (y, old) -> y <= old }); last = next.offsets
            assertNull(p.observation(p.generation, a))
        }
        p.at(800, opened(700)); assertEquals(800 to 800, p.observation(p.generation, 800))
        p.accept(p.generation, 800)
        assertEquals(last, p.at(1500).offsets)
    }
    @Test fun bAndCFreezeUntilClosedThenRestoreAndKeepBaseline() {
        for (available in listOf(400, 300)) {
            val p = StableImePolicy(); val base = p.at(1500, base = 900)
            val open = p.at(available, opened(1500-available))
            assertEquals(if (available == 400) ImeScenario.B else ImeScenario.C, open.scenario)
            assertEquals(available to null, p.observation(p.generation, available))
            for (a in listOf(available+10, 800, 1400))
                assertEquals(open, p.at(a, ImeMotion(1500-a, 1500-available, 0)))
            assertEquals(base, p.at(1500))
        }
    }
    @Test fun staleObservationCannotSurviveReopenAndResizeIsNotClosing() {
        val p = StableImePolicy(); p.at(1500)
        p.at(800, opened(700)); val token = p.generation
        p.at(1000, ImeMotion(500, 700, 0))
        p.at(900, ImeMotion(600, 500, 700))
        assertNull(p.observation(token, 800))
        assertEquals(ImePhase.Opening, p.phase)
        p.at(800, opened(700))
        val before = p.baseline!!.offsets
        p.at(900, ImeMotion(600, 700, 500))
        assertEquals(ImePhase.Opening, p.phase)
        assertNull(p.observation(p.generation, 900))
        p.at(1000, opened(500))
        assertEquals(before, p.placement!!.offsets)
        assertEquals(1000 to 1000, p.observation(p.generation, 1000))
    }
    @Test fun contentGrowthReevaluatesSafetyInsteadOfHoldingStaleGeometry() {
        val p = StableImePolicy(); p.at(1500); p.at(800, opened(700))
        val huge = listOf(400, 200, 500, 100)
        val result = p.at(800, opened(700), heights = huge)
        assertEquals(ImeScenario.C, result.scenario)
        assertTrue(result.contentHeight > 800)
        assertTrue(result.scoreVisible)
    }
    @Test fun ambiguousGrowingViewportWithStaleInsetsNeverConfirmsAnObservation() {
        val p = StableImePolicy(); p.at(1500); val motion = opened(700)
        val pose = p.at(800, motion)
        assertEquals(pose, p.at(900, motion))
        assertNull(p.observation(p.generation, 900))
        p.at(900, motion); assertNull(p.observation(p.generation, 900))
        p.at(1000, opened(500)); assertNotNull(p.observation(p.generation, 1000))
    }
    @Test fun knownFinalBoundsChooseOneNecessaryOpeningTargetImmediately() {
        val p = StableImePolicy(); p.at(1500)
        val first = p.measure(1500, 1400, sizes, 8, null, ImeMotion(100,0,700), 800)
        val second = p.measure(1500, 1100, sizes, 8, null, ImeMotion(400,0,700), 800)
        assertEquals(800, first.targetHeight)
        assertEquals(first, second)
        assertNull(p.observation(p.generation, 1100))
    }
}
