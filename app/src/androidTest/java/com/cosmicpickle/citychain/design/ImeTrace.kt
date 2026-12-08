package com.cosmicpickle.citychain.design

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.descendants
import androidx.core.view.doOnAttach
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.cosmicpickle.citychain.MainActivity
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File

/** Layout callbacks can run before the first draw. Keep both timelines, even on assertion failure. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class ImeTrace : TestWatcher() {
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val lines = mutableListOf<String>()
    val draws = mutableListOf<Map<String, Rect>>()
    private fun record(value: String) { lines.add("${SystemClock.uptimeMillis()} $value") }

    private val callback = ActivityLifecycleCallback { activity, stage ->
        if (stage == Stage.CREATED && (activity is GamePrototypeActivity || activity is MainActivity)) attach(activity)
    }

    private fun attach(activity: Activity) {
        val root = activity.window.decorView as ViewGroup
        val model = (activity as? GamePrototypeActivity)?.resizeModel
        val controller = model?.controller
        model?.cache?.trace = ::record
        val prior = controller?.onFrame
        controller?.onFrame = { frame ->
            prior?.invoke(frame)
            record("layout $frame sections=${controller.placement?.sectionHeights}")
        }
        // API 24 can lose draw listeners registered on the detached decor observer.
        root.doOnAttach { root.viewTreeObserver.addOnDrawListener { recordDraw(activity, root) } }
    }

    private fun recordDraw(activity: Activity, root: ViewGroup) {
        val bounds = linkedMapOf<String, Rect>()
        fun visit(node: SemanticsNode) {
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            if (tag != null && tag in tags) bounds[tag] = node.boundsInRoot
            node.children.forEach(::visit)
        }
        root.descendants.filterIsInstance<ViewRootForTest>().forEach {
            visit(it.semanticsOwner.unmergedRootSemanticsNode)
        }
        if ("game-viewport" in bounds) {
            draws.add(bounds)
            val insets = ViewCompat.getRootWindowInsets(root)
            val cache = (activity as? MainActivity)?.model?.imeLayoutCache?.imeCache?.value
                ?: (activity as? GamePrototypeActivity)?.resizeModel?.cache?.imeCache?.value
            record("draw bars=${insets?.getInsets(WindowInsetsCompat.Type.systemBars())} " +
                "ime=${insets?.getInsets(WindowInsetsCompat.Type.ime())} bounds=$bounds cache=$cache")
        }
    }

    override fun starting(description: Description) {
        val context = ins.targetContext
        record("display=${context.resources.displayMetrics} " + scales.associateWith {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                ins.uiAutomation.executeShellCommand("settings get global $it")
            ).bufferedReader().use { reader -> reader.readText().trim() }
        })
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
    }

    override fun finished(description: Description) {
        ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback)
        val dir = File(ins.targetContext.getExternalFilesDir(null), "ime-traces").apply { mkdirs() }
        val file = File(dir, "${description.methodName}-${System.currentTimeMillis()}.txt")
        var data = ""
        ins.runOnMainSync { data = lines.joinToString("\n") }
        file.writeText(data)
        Log.i("ImeTrace", file.absolutePath)
    }

    companion object {
        val scales = listOf("animator_duration_scale", "window_animation_scale", "transition_animation_scale")
        private val tags = setOf("game-viewport", "game-history", "game-score", "game-message", "game-hint", "city-input")
    }
}
