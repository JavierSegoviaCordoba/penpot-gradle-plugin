package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The helpers of the generated code that change with the design. */
internal class PenpotHelperTemplatesTest {

    @Test
    fun `the dashes of a stroke that is 0 in some theme draw nothing 1`() {
        listOf(::dashedBorder, ::dottedBorder).forEach { border ->
            border(DashesStroke.Tokens).run {
                shouldContain("(width: Dp, color: Color, shape: Shape): Modifier =")
                shouldContain("    drawWithContent {")
                shouldNotContain("this else")
            }
            border(DashesStroke.TokensOrNone)
                .shouldContain("    if (width == 0.dp) this else drawWithContent {")
        }
    }

    @Test
    fun `the dashes of a root are the ones of its border 1`() {
        listOf(::dashedBorder, ::dottedBorder).forEach { border ->
            border(DashesStroke.Border).run {
                shouldContain("(border: BorderStroke?, shape: Shape): Modifier =")
                shouldContain("    if (border == null) this else drawWithContent {")
                shouldContain("val stroke: Float = border.width.toPx()")
                shouldContain("brush = border.brush,")
                shouldNotContain("color")
            }
        }
    }

    @Test
    fun `the text field of a code gives its cells what they take 1`() {
        codeField(hasCursor = false, WrittenCodeCells).run {
            shouldContain("cells: @Composable (isFocused: Boolean) -> Unit,")
            shouldContain("            cells(isFocused)\n")
            shouldNotContain("isCursorShown")
            shouldNotContain("chosen")
        }
        codeField(hasCursor = true, WrittenCodeCells).run {
            shouldContain(
                "cells: @Composable (isFocused: Boolean, isCursorShown: Boolean) -> Unit,"
            )
            shouldContain("            cells(isFocused, isCursorShown)\n")
            shouldContain("private fun isCursorShown(")
        }
        codeField(hasCursor = true, ChosenCodeCells).run {
            shouldContain("            cells(isFocused, isCursorShown, position) { chosen = it }\n")
            shouldContain("private fun isCursorShown(")
            shouldContain("private fun Modifier.choosesCell(")
        }
    }

    @Test
    fun `a change of a code that finds nothing fails 1`() {
        "drawContent()".changing("drawContent", "draw").shouldBe("draw()")
        shouldThrow<IllegalStateException> { "drawContent()".changing("drawBehind", "draw") }
            .message
            .shouldBe("The helper doesn't have the code to change: drawBehind")
    }
}
