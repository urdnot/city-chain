package com.cosmicpickle.citychain.design

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cosmicpickle.citychain.ui.game.GameContent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class HistoryTouchScrollTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun portrait() = verify(false)
    @Test fun landscape() = verify(true)

    @Test fun portraitAtBaseScale() = verify(false, narrow = true)

    private fun verify(landscape: Boolean, narrow: Boolean = false) {
        val ins = InstrumentationRegistry.getInstrumentation()
        assumeTrue(ins.targetContext.resources.configuration.smallestScreenWidthDp >= 600)
        val intent = Intent(ins.targetContext, GamePrototypeActivity::class.java)
            .putExtra("fixture", "history-scroll")
            .putExtra("previewOrientation", if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        ActivityScenario.launch<GamePrototypeActivity>(intent).use { activity ->
            if (narrow) activity.onActivity { host ->
                host.setContent {
                    GameContent(host.snapshot, {}, {}, {}, {}, {}, modifier = Modifier.width(260.dp),
                        resize = host.resizeModel!!.controller, onHistoryFrame = { host.historyFrame = it })
                }
            }
            val list = ui.onNodeWithTag("game-history")
            val body = ui.onNodeWithTag(if (landscape) "landscape-game-body" else "game-body")
            fun row(): Pair<Int, Int> {
                lateinit var position: Pair<Int, Int>
                activity.onActivity {
                    val first = it.historyFrame!!.items.first()
                    position = first.index to first.offset
                }
                return position
            }
            fun parentRange() = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            var moved = 0
            ui.waitUntil(10000) { list.isDisplayed() && body.isDisplayed() }
            if (!landscape) activity.onActivity {
                val scale = it.resizeModel!!.controller.displayedScale
                if (narrow) assertEquals(1f, scale, 0f) else assertTrue(scale > 1f)
            }
            for (fraction in listOf(.2f, .5f, .8f)) for (direction in listOf(1, -1)) {
                list.performScrollToIndex(5)
                ui.waitForIdle()
                val before = row()
                assertEquals(5, before.first)
                val parent = parentRange().value()
                val bounds = list.fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow()
                val x = (bounds.left + bounds.width * fraction).toInt()
                val y = bounds.center.y.toInt()
                val delta = 72 * direction
                val command = "input swipe $x ${y - delta} $x ${y + delta} 350"
                var firstMovement: Pair<Int, Int>? = null
                lateinit var listener: ViewTreeObserver.OnDrawListener
                activity.onActivity { host ->
                    listener = ViewTreeObserver.OnDrawListener {
                        val item = host.historyFrame?.items?.firstOrNull()
                        if (item != null && firstMovement == null) {
                            val position = item.index to item.offset
                            if (position != before) firstMovement = position
                        }
                    }
                    host.window.decorView.viewTreeObserver.addOnDrawListener(listener)
                }
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
                } finally {
                    activity.onActivity { it.window.decorView.viewTreeObserver.removeOnDrawListener(listener) }
                }
                ui.waitForIdle()
                val after = row()
                if (if (direction > 0) after.first < before.first || after.first == before.first && after.second > before.second
                    else after.first > before.first || after.first == before.first && after.second < before.second) moved++
                Log.i("HistoryTouch", "landscape=$landscape x=$fraction dir=$direction firstMovement=$firstMovement row=$before->$after parent=$parent/${parentRange().maxValue()}->${parentRange().value()}")
                assertEquals(parent, parentRange().value(), 0f)
            }
            assertEquals("Individual 144 px / 350 ms swipes", 6, moved)
            activity.onActivity { it.snapshot = it.snapshot.copy(history = it.snapshot.history + it.snapshot.history.first()) }
            ui.waitUntil(10000) { ui.onNodeWithTag("move-11").isDisplayed() }
        }
    }
}
