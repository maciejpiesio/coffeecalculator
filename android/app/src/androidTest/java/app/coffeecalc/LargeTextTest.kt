package app.coffeecalc

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LargeTextTest : UiTest() {
    private fun shot(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
            "cp ${context.getExternalFilesDir(null)}/$name.png /sdcard/Download/$name.png"
        ).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
    }

    private fun layouts(value: String, last: Boolean = false): List<TextLayoutResult> {
        if (last) compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(value))
        val results = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(value, useUnmergedTree = true).let { if (last) it.onLast() else it.onFirst() }
            .also { it.performScrollTo(); it.assertIsDisplayed() }
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.also { check(it.isNotEmpty()) }
    }

    @Test fun recipeAndStepTimesAtTwoHundredPercent() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val old = context.resources.configuration.fontScale
        automation.executeShellCommand("settings put system font_scale 2.0").close()
        try {
            prefs()
            launch()
            compose.waitUntil(5_000) { context.resources.configuration.fontScale == 2f }
            openV60()
            val labels = listOf(R.string.coffee, R.string.water, R.string.beverage).flatMap { layouts(str(it)) }
            labels.forEach { assertTrue("Preserve enlarged label", it.layoutInput.style.fontSize.value >= 18f) }
            shot("recipe-200")
            click(str(R.string.start_brew))
            val times = listOf("0:45", "1:10", "1:30", "1:50").flatMap { layouts(it, last = true) }
            shot("steps-200")
            (labels + times).forEach { layout ->
                // Paragraph width may include spare layout space; intrinsic width measures the whole text.
                assertTrue("Clipped ${layout.layoutInput.text}",
                    layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1f)
                assertFalse(layout.didOverflowHeight)
                assertEquals("Missing text ${layout.layoutInput.text}", layout.layoutInput.text.length, layout.getLineEnd(0))
                assertFalse("Truncated ${layout.layoutInput.text}", layout.multiParagraph.didExceedMaxLines)
                assertEquals("Split word ${layout.layoutInput.text}", 1, layout.lineCount)
                assertFalse(layout.isLineEllipsized(0))
            }
        } finally {
            automation.executeShellCommand("settings put system font_scale $old").close()
        }
    }
}
