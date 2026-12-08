package com.cosmicpickle.citychain.session

import android.app.Activity
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import com.cosmicpickle.citychain.data.settings.ImeCacheState
import com.cosmicpickle.citychain.data.settings.PortraitWindow
import com.cosmicpickle.citychain.ui.game.ImeScenario
import org.junit.Assert.*
import kotlin.math.roundToInt

internal data class PortraitCheck(
    val open: Boolean, val viewport: Rect, val width: Int, val density: Float,
    val fontScale: Float, val field: Rect, val scale: Float, val heights: List<Int>,
    val scroll: Float, val reported: String?, val cache: ImeCacheState
) {
    // The body description can be empty on API 24. Check scroll against the measured sections below.
    val mode get() = if (!open) ImeScenario.Baseline else if (scroll > 0) ImeScenario.C else ImeScenario.A
    val height get() = viewport.height.roundToInt()
    val window get() = PortraitWindow(width, height, (density * 160).roundToInt())
    val minimum get() = heights.sum() + 5 * (8 * density).roundToInt()
}

private fun ComposeTestRule.portraitCheck(cache: ImeCacheState, open: Boolean): PortraitCheck? {
    fun node(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
    val body = node("game-body") ?: return null
    val reported = body.config.getOrNull(SemanticsProperties.StateDescription)
    val scroll = body.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
    val viewport = node("game-viewport") ?: return null
    val density = viewport.layoutInfo.density
    val field = node("city-input") ?: return null
    val feedback = maxOf(node("game-feedback")?.size?.height ?: return null,
        node("score-booster")?.size?.height ?: return null)
    val sections = listOf(node("game-score")?.size?.height ?: return null,
        node("game-history")?.size?.height ?: return null, feedback,
        node("game-input-row")?.size?.height ?: return null)
    return PortraitCheck(open, viewport.boundsInRoot, body.size.width, density.density, density.fontScale,
        field.boundsInRoot, field.layoutInfo.density.density / density.density,
        sections,
        scroll, reported, cache)
}

internal fun <T : Activity> ComposeTestRule.awaitPortrait(
    scenario: ActivityScenario<T>, stage: String, open: Boolean, cache: () -> ImeCacheState
): PortraitCheck {
    var last: PortraitCheck? = null
    var orientation = Configuration.ORIENTATION_UNDEFINED
    var visible: Boolean? = null
    var since = SystemClock.uptimeMillis()
    // Cover the 300 ms initial delay and 200 ms sampling window even if the old height matches.
    try {
        waitUntil(15_000) {
            scenario.onActivity {
                orientation = it.resources.configuration.orientation
                visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())
            }
            val current = if (orientation == Configuration.ORIENTATION_PORTRAIT && visible == open)
                portraitCheck(cache(), open) else null
            val now = SystemClock.uptimeMillis()
            if (current != last) since = now
            last = current
            current != null && current.height > 0 && !current.field.isEmpty &&
                current.cache.ready && !current.cache.pending &&
                (!open || current.cache.heights.imeAvailableHeightPx == current.height) && now - since >= 550
        }
    } finally {
        Log.i("PortraitCheck", "$stage orientation=$orientation ime=$visible expectedOpen=$open mode=${last?.mode} last=$last cache=${cache()}")
    }
    val frame = requireNotNull(last)
    assertNull(frame.cache.error)
    if (!frame.reported.isNullOrEmpty()) assertEquals(frame.mode.name, frame.reported)
    if (open && frame.mode == ImeScenario.C) {
        assertEquals(1f, frame.scale, .005f)
        assertTrue("C requires overflow: $frame", frame.minimum > frame.height && frame.scroll > 0)
    } else if (open) {
        assertEquals(ImeScenario.A, frame.mode)
        assertTrue("A must fit: $frame", frame.minimum <= frame.height && frame.scroll == 0f)
    }
    return frame
}
