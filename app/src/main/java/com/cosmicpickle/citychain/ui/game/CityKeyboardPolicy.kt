package com.cosmicpickle.citychain.ui.game

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/** Local to this editor. Delegates the original connection and never changes the keyboard itself. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CityKeyboardPolicy(enabled: Boolean, onEditorInfo: ((Int, Int) -> Unit)?,
    canEdit: Boolean = true, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val observer = rememberUpdatedState(onEditorInfo)
    val editable = rememberUpdatedState(canEdit)
    val interceptor = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(PlatformTextInputMethodRequest { attrs ->
                val connection = request.createInputConnection(attrs)
                attrs.inputType = (attrs.inputType and (InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE).inv()) or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                observer.value?.invoke(attrs.inputType, attrs.imeOptions)
                // Keep the same live connection while waiting: readOnly would hide the IME.
                object : InputConnectionWrapper(connection, false) {
                    override fun commitText(text: CharSequence?, newCursorPosition: Int) =
                        if (editable.value) super.commitText(text, newCursorPosition) else true
                    override fun setComposingText(text: CharSequence?, newCursorPosition: Int) =
                        if (editable.value) super.setComposingText(text, newCursorPosition) else true
                    override fun setComposingRegion(start: Int, end: Int) =
                        if (editable.value) super.setComposingRegion(start, end) else true
                    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) =
                        if (editable.value) super.deleteSurroundingText(beforeLength, afterLength) else true
                    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
                        if (editable.value) super.deleteSurroundingTextInCodePoints(beforeLength, afterLength) else true
                    override fun sendKeyEvent(event: KeyEvent?) =
                        if (editable.value) super.sendKeyEvent(event) else true
                    override fun performEditorAction(actionCode: Int) =
                        if (editable.value) super.performEditorAction(actionCode) else true
                }
            })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
