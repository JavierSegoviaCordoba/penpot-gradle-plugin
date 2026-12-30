package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** A `selected` state of the cells of a code lets a written character be chosen and replaced. */
class PenpotCodeSelectionTest {

    @Test
    fun `a selected cell is chosen by a press or the arrows 1`() {
        val generated: PenpotGeneratedComponents =
            CodeFieldFixture.generated("filled", "active", "empty", "selected")
        generated.violations.map { it.toString() }.shouldBeEmpty()
        val code: String = generated.code()
        code.shouldContain("CellState.Selected")
        code.shouldContain(".choosesCell(index, choose)")
        code.shouldContain("Key.DirectionLeft")
        code.shouldContain("TextRange(position, position + 1)")
    }

    @Test
    fun `without a selected state the cursor stays at the end 1`() {
        val code: String = CodeFieldFixture.generated("filled", "active", "empty").code()
        code.shouldContain("selection = TextRange(value.length)")
        code.shouldNotContain("choosesCell")
    }

    private fun PenpotGeneratedComponents.code(): String =
        files.single { it.fileName.endsWith("Code.kt") }.content
}
