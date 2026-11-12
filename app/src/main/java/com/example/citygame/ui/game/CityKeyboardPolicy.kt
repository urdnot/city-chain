package com.example.citygame.ui.game

import android.text.InputType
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
internal fun CityKeyboardPolicy(enabled: Boolean, onEditorInfo: ((Int, Int) -> Unit)?, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val observer = rememberUpdatedState(onEditorInfo)
    val interceptor = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(PlatformTextInputMethodRequest { attrs ->
                val connection = request.createInputConnection(attrs)
                attrs.inputType = (attrs.inputType and (InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE).inv()) or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                observer.value?.invoke(attrs.inputType, attrs.imeOptions)
                connection
            })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
