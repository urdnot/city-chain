package com.cosmicpickle.citychain.ui.completion

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Optional test/debug sink. Production does not retain frames or write logs. */
internal object CompletionHandoffTrace {
    @Volatile var sink: ((String) -> Unit)? = null
    @Volatile var dialogLayoutSink: ((String, Rect) -> Unit)? = null
    fun dialogLayout(id: String, bounds: Rect) {
        dialogLayoutSink?.invoke(id, bounds)
        if (sink != null) emit("dialog-layout id=$id bounds=$bounds")
    }
    fun emit(event: String) { sink?.invoke("${System.nanoTime()} $event") }
}

internal class CompletionImeMonitor {
    private val mutable = MutableStateFlow(ImeObservation())
    val state = mutable.asStateFlow()
    var hideKeyboard: (() -> Unit)? = null
    var neutralFocus: FocusRequester? = null
    fun hideIme() {
        neutralFocus?.requestFocus()
        mutable.value = mutable.value.copy(settled = false)
        CompletionHandoffTrace.emit("ime-hide-request")
        hideKeyboard?.invoke()
    }
    fun update(value: ImeObservation, event: String) {
        CompletionHandoffTrace.emit("$event known=${value.known} visible=${value.visible} bottom=${value.bottom} animations=${value.animations} settled=${value.settled}")
        mutable.value = value
    }
}

/** A noninteractive sibling view: never installs a callback on AndroidComposeView. */
private class ImeObservationView(context: Context, val monitor: CompletionImeMonitor) : View(context) {
    private val animations = mutableSetOf<WindowInsetsAnimationCompat>()
    private var attached = false
    private var framePosted = false
    private val settleFrame = Runnable {
        framePosted = false
        if (attached) ViewCompat.getRootWindowInsets(this)?.let { publish(it, animations.isEmpty(), "root-settled") }
    }
    private fun publish(insets: WindowInsetsCompat, settled: Boolean, event: String) {
        monitor.update(ImeObservation(true, insets.isVisible(WindowInsetsCompat.Type.ime()),
            insets.getInsets(WindowInsetsCompat.Type.ime()).bottom, animations.size, settled), event)
    }
    private fun settleAfterLayout() {
        if (!framePosted && attached) { framePosted = true; ViewCompat.postOnAnimation(this, settleFrame) }
    }
    init {
        isFocusable = false; isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        ViewCompat.setWindowInsetsAnimationCallback(this, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                if (animation.typeMask and WindowInsetsCompat.Type.ime() != 0) {
                    animations.add(animation)
                    monitor.update(monitor.state.value.copy(animations = animations.size, settled = false), "ime-prepare")
                }
            }
            override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>): WindowInsetsCompat {
                publish(insets, false, "ime-progress")
                if (animations.isEmpty()) settleAfterLayout()
                return insets
            }
            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                if (animation.typeMask and WindowInsetsCompat.Type.ime() != 0) {
                    animations.remove(animation)
                    monitor.update(monitor.state.value.copy(animations = animations.size, settled = false), "ime-end")
                    settleAfterLayout()
                }
            }
        })
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            publish(insets, false, "root-insets"); settleAfterLayout(); insets
        }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow(); attached = true
        animations.clear(); monitor.update(ImeObservation(), "root-attach")
        var owner: Context? = context
        while (owner is ContextWrapper && owner !is Activity) owner = owner.baseContext
        val activity = owner as? Activity
        monitor.hideKeyboard = {
            activity?.let { WindowInsetsControllerCompat(it.window, this).hide(WindowInsetsCompat.Type.ime()) }
            ViewCompat.requestApplyInsets(this)
            settleAfterLayout()
        }
        ViewCompat.requestApplyInsets(this); settleAfterLayout()
    }
    override fun onDetachedFromWindow() {
        monitor.hideKeyboard = null
        attached = false; removeCallbacks(settleFrame); framePosted = false; animations.clear()
        monitor.update(ImeObservation(), "root-detach")
        super.onDetachedFromWindow()
    }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) { ViewCompat.requestApplyInsets(this); settleAfterLayout() }
    }
}

@Composable
internal fun CompletionImeObserver(monitor: CompletionImeMonitor, modifier: Modifier = Modifier) {
    // Keep focus off the editor even if a pending prompt disappears mid-animation.
    val neutral = remember { FocusRequester() }
    Box(Modifier.size(1.dp).focusRequester(neutral).focusTarget())
    DisposableEffect(monitor) {
        monitor.neutralFocus = neutral
        onDispose { monitor.neutralFocus = null }
    }
    AndroidView(factory = { ImeObservationView(it, monitor) }, modifier = modifier)
    DisposableEffect(monitor) { onDispose { monitor.update(ImeObservation(), "observer-disposed") } }
}
