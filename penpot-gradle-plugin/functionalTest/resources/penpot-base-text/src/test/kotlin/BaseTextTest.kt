package com.example.design

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** No letter of a text is lost without a sign of it, and none of an amount is lost. */
class BaseTextTest {

    @Test
    fun `a text that fits is as its style says`() {
        val text: TextLayoutResult = laidOut("Saved", width = 300, maxLines = 1)
        assertEquals(Large.value, text.size())
        assertEquals("Saved", text.shown())
    }

    @Test
    fun `one that doesn't fit ends with an ellipsis`() {
        val text: TextLayoutResult = laidOut("Every change is saved", width = 100, maxLines = 1)
        assertEquals(1, text.lineCount)
        assertTrue(text.isLineEllipsized(0))
    }

    @Test
    fun `one without a limit takes the lines that it needs`() {
        val text: TextLayoutResult = laidOut("Every change is saved", width = 100)
        assertTrue(text.lineCount > 1)
        assertEquals("Every change is saved", text.shown())
    }

    @Test
    fun `one without an ellipsis is whole too`() {
        val text: TextLayoutResult =
            laidOut("Every change is saved", width = 100, maxLines = 1, ellipsis = false)
        assertEquals("Every change is saved", text.shown())
    }

    @Test
    fun `an amount is whole at every width`() {
        for (width in 300 downTo 20 step 10) {
            val text: TextLayoutResult = laidOut(Amount, width, maxLines = 1, smallest = Small)
            assertEquals(Amount, text.shown(), "with a width of $width")
            repeat(text.lineCount) { line ->
                assertFalse(text.isLineEllipsized(line), "with a width of $width")
                assertTrue(text.getLineRight(line) <= width + 0.5f, "with a width of $width")
            }
            // Another line is only for what doesn't fit at the least size
            if (text.lineCount > 1) assertEquals(Small.value, text.size(), "with a width of $width")
        }
    }

    @Test
    fun `an amount gets smaller only when it doesn't fit`() {
        assertEquals(Large.value, laidOut(Amount, 300, maxLines = 1, smallest = Small).size())
        val smaller: TextLayoutResult = laidOut(Amount, 130, maxLines = 1, smallest = Small)
        assertEquals(1, smaller.lineCount)
        assertTrue(smaller.size() in Small.value..<Large.value)
    }

    @Test
    fun `a struck text is as one that isn't`() {
        val text: TextLayoutResult = laidOut("120.00 €", 300, maxLines = 1, lineThickness = 1.sp)
        assertEquals("120.00 €", text.shown())
    }

    /**
     * The baseline of most sizes is between two pixels, and a line there would be blurred. It is looked
     * at in what is painted, as each system has its own font. The letters rest in a whole pixel too, that
     * in some sizes is the next one to the baseline that Compose says.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the line of a text goes with its letters`() {
        for (size in 12..24) runComposeUiTest {
            setContent {
                SampleBaseText(
                    text = "H          H",
                    style = Style.copy(fontSize = size.sp),
                    modifier = Modifier.testTag("text").width(300.dp),
                    lineThickness = 4.sp,
                    linePosition = 4.sp,
                )
            }
            val pixels: PixelMap = onNodeWithTag("text").captureToImage().toPixelMap()
            val rows: IntRange = 0 until pixels.height
            // Between the letters there is only the line
            val line: List<Int> = rows.filter { pixels[SpaceX, it].alpha > 0f }
            assertEquals(List(4) { line.first() + it }, line, "with a size of $size")
            assertTrue(line.all { pixels[SpaceX, it].alpha == 1f }, "blurred with a size of $size")
            val letter: Map<Int, Float> =
                (rows - line.toSet()).associateWith { row ->
                    (0..LetterEnd).maxOf { pixels[it, row].alpha }
                }
            val rest: Int = letter.filterValues { it > letter.values.max() / 2 }.keys.max() + 1
            val away: Int = line.first() + 2 - 4 - rest
            assertTrue(away in -1..1, "$away pixels away from the letters with a size of $size")
        }
    }

    /** The size that a text is drawn with, which its style doesn't say: by the height of its line. */
    private fun TextLayoutResult.size(): Float =
        round(getLineBottom(0) - getLineTop(0)) / LineHeight

    /** What is seen of a text, line by line. */
    private fun TextLayoutResult.shown(): String =
        (0 until lineCount).joinToString("") { line ->
            layoutInput.text.text.substring(
                getLineStart(line),
                getLineEnd(line, visibleEnd = isLineEllipsized(line)),
            )
        }

    @OptIn(ExperimentalTestApi::class)
    private fun laidOut(
        text: String,
        width: Int,
        maxLines: Int = Int.MAX_VALUE,
        smallest: TextUnit = TextUnit.Unspecified,
        ellipsis: Boolean = smallest == TextUnit.Unspecified,
        lineThickness: TextUnit = TextUnit.Unspecified,
    ): TextLayoutResult {
        val results: MutableList<TextLayoutResult> = mutableListOf()
        runComposeUiTest {
            setContent {
                SampleBaseText(
                    text = text,
                    style = Style,
                    modifier = Modifier.testTag("text").width(width.dp),
                    maxLines = maxLines,
                    smallest = smallest,
                    ellipsis = ellipsis,
                    lineThickness = lineThickness,
                )
            }
            val node = onNodeWithTag("text").fetchSemanticsNode()
            runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!(results) }
        }
        return results.single()
    }

    private companion object {
        /** In the first letter of the text whose line is painted, with any size. */
        const val LetterEnd: Int = 6
        /** Among its spaces. */
        const val SpaceX: Int = 30
        const val LineHeight: Float = 2f
        const val Amount: String = "+1,234,567.89 €"
        val Large: TextUnit = 24.sp
        val Small: TextUnit = 12.sp
        val Style: TextStyle =
            TextStyle(
                color = Color.Black,
                fontSize = Large,
                lineHeight = LineHeight.em,
                lineHeightStyle =
                    LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
    }
}
