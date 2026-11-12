package com.example.citygame.design

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.citygame.domain.model.LetterRange
import com.example.citygame.ui.game.*
import com.example.citygame.ui.menu.MenuDesignTheme
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class CaptionHistoryPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private fun node(tag:String)=ui.onNodeWithTag(tag,useUnmergedTree=true)
    private fun host(fixture:String="three-lines",block:(ActivityScenario<GamePrototypeActivity>)->Unit) {
        ActivityScenario.launch<GamePrototypeActivity>(Intent(ins.targetContext,GamePrototypeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra("fixture",fixture)).use {
            node("city-input").assertExists(); ui.waitForIdle(); block(it)
        }
    }
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun capture(name:String,fontScale:Float=1f) {
        ins.waitForIdleSync(); SystemClock.sleep(600)
        val root=File(ins.targetContext.getExternalFilesDir(null),"country-caption-evidence").apply{mkdirs()}
        File(root,"$name.png").outputStream().use { ins.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it) }
        val d=ins.targetContext.resources.displayMetrics
        File(root,"$name.json").writeText(JSONObject().put("api",Build.VERSION.SDK_INT).put("widthPx",d.widthPixels)
            .put("heightPx",d.heightPixels).put("dpi",d.densityDpi).put("fontScale",fontScale).put("controlled",true).toString(2))
        shell("mkdir -p /data/local/tmp/country-caption-evidence")
        for(ext in listOf("png","json")) shell("cp ${root.absolutePath}/$name.$ext /data/local/tmp/country-caption-evidence/$name.$ext")
    }
    private fun layout(tag: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }
    @Test fun longCountryReflowsByWidthAndFontScaleWithFullAccessibleText()=host("country-long") { s ->
        val full = "Южная Георгия и Южные Сандвичевы о-ва"
        node("move-caption-1").assertTextEquals(full)
        assertEquals(full, layout("move-caption-1").layoutInput.text.text)
        ui.onAllNodes(hasText("Грютвикен") and hasText(full)).assertCountEquals(1)
        capture("long-country-normal")
        val width = mutableStateOf(200)
        val scale = mutableStateOf(1f)
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale.value)) {
                MenuDesignTheme { Box(Modifier.width(width.value.dp)) { CountryCaption(full, Modifier.testTag("caption")) } }
            }
        } }
        ui.waitForIdle()
        val narrow = layout("caption")
        val shown = narrow.layoutInput.text.text
        assertTrue(shown.endsWith("...")); assertFalse(shown.contains('…'))
        assertEquals(1, narrow.lineCount); assertFalse(narrow.didOverflowWidth)
        node("caption").assertTextEquals(full)
        assertEquals(1, node("caption").fetchSemanticsNode().config[SemanticsProperties.Text].size)
        // Verify maximal prefix using the actual Android paragraph/font, not a character-count approximation.
        var nextWidth = 0
        s.onActivity { a -> a.setContent {
            val d = LocalDensity.current
            nextWidth = rememberTextMeasurer().measure(full.take(shown.length - 3 + 1) + "...",
                narrow.layoutInput.style, softWrap = false).size.width
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale.value)) {
                MenuDesignTheme { Box(Modifier.width(width.value.dp)) { CountryCaption(full, Modifier.testTag("caption")) } }
            }
        } }
        ui.waitForIdle(); assertTrue(nextWidth > narrow.size.width)
        ui.runOnIdle { width.value = 355 }; ui.waitForIdle()
        assertEquals(full, layout("caption").layoutInput.text.text)
        ui.runOnIdle { scale.value = 2f }; ui.waitForIdle()
        assertTrue(layout("caption").layoutInput.text.text.endsWith("..."))
        assertEquals(narrow.layoutInput.style.fontSize, layout("caption").layoutInput.style.fontSize)
        node("caption").assertTextEquals(full)
        s.onActivity { a -> a.setContent {
            val d=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density,2f)) {
                GameContent(GameFixtures.state("country-long"),{},{},{},{},{},{},resize=a.resizeModel!!.controller,
                    resizeViewportPx=500,motionOverride=ImeMotion(1000,1000,1000))
            }
        } }
        ui.waitForIdle(); node("game-history").performScrollTo(); node("game-history").performScrollToIndex(1)
        assertTrue(layout("move-caption-1").layoutInput.text.text.endsWith("..."))
        node("move-caption-1").assertTextEquals(full)
        capture("long-country-large-font",2f)
    }
    @Test fun twoPairsAndEmptySingleStatesUseMeasuredHeightAndMergedText()=host { s ->
        val viewport=node("game-history").fetchSemanticsNode().boundsInRoot
        val first=node("move-1").fetchSemanticsNode().boundsInRoot
        val last=node("move-2").fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.height,first.height+last.height,1f)
        assertTrue(first.top>=viewport.top-1 && last.bottom<=viewport.bottom+1)
        node("move-0").assertIsNotDisplayed()
        node("move-caption-1").assertTextEquals("Россия")
        node("move-caption-2").assertTextEquals("Украина")
        ui.onAllNodes(hasText("Днепр") and hasText("Украина")).assertCountEquals(1)
        val layout=mutableListOf<TextLayoutResult>()
        node("move-caption-2").performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layout)}
        assertEquals(14f,layout.single().layoutInput.style.fontSize.value,0f)
        assertEquals(20f,layout.single().layoutInput.style.lineHeight.value,0f)
        val faded=ColorUtils.compositeColors(ColorUtils.setAlphaComponent(0xff626262.toInt(),230),0xffffffff.toInt())
        assertTrue(ColorUtils.calculateContrast(faded,0xffffffff.toInt())>=4.5)
        capture("two-pairs-closed")
        for(count in listOf(0,1,2)) {
            s.onActivity { it.snapshot=GameFixtures.state("three-lines").copy(sessionId="count-$count",history=GameFixtures.state("three-lines").history.takeLast(count)) }
            ui.waitForIdle()
            assertEquals(viewport.height,node("game-history").fetchSemanticsNode().boundsInRoot.height,1f)
            if(count==0) node("move-caption-0").assertDoesNotExist()
            else node("move-caption-${count-1}").assertIsDisplayed()
        }
    }
    @Test fun manualScrollMessageAndAppendPreserveHistoryAndLetterRange()=host("history-scroll") { s ->
        node("game-history").performScrollToIndex(0); ui.waitForIdle()
        node("move-caption-0").assertIsDisplayed(); capture("manual-history")
        s.onActivity { it.snapshot=it.snapshot.copy(message="Другое сообщение") }; ui.waitForIdle()
        node("move-caption-0").assertIsDisplayed()
        s.onActivity { it.snapshot=it.snapshot.copy(history=it.snapshot.history+PlayedCity("Питер",LetterRange(4,5),"Россия")) }
        ui.waitForIdle(); node("move-caption-11").assertIsDisplayed()
        val annotated=node("move-name-11").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Питер",annotated.text); assertEquals(4,annotated.spanStyles.single().start); assertEquals(5,annotated.spanStyles.single().end)
        capture("appended-alias")
    }
    @Test fun longNamesAndLargeFontRemainReachable()=host("mixed-lines") { s ->
        node("game-history").performScrollToIndex(0); capture("long-city")
        node("move-name-0").assertTextEquals("Петропавловск-Камчатский")
        s.onActivity { a -> a.setContent {
            val d=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density,2f)) {
                GameContent(GameFixtures.state("long-content"),{},{},{},{},{},{},resize=a.resizeModel!!.controller,
                    resizeViewportPx=500,motionOverride=ImeMotion(1000,1000,1000))
            }
        } }
        ui.waitForIdle(); node("city-input").performScrollTo().assertIsDisplayed()
        node("city-submit").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        capture("large-font-input",2f)
        node("game-history").performScrollTo(); node("game-history").performScrollToIndex(0)
        node("move-name-0").assertTextEquals("Петропавловск-Камчатский")
        capture("large-font-history",2f)
    }
}
