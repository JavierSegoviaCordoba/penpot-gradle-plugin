package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What a program says is told as it comes, and not when it ends. */
internal class PenpotProgramLinesTest {

    @Test
    fun `each line is told when it ends, and all of it is kept 1`() {
        val told: MutableList<String> = mutableListOf()
        val lines = PenpotProgramLines(told::add)
        lines.write("... reading ".toByteArray())
        told.shouldBeEmpty()
        lines.write("Orders\r\n\n... á".toByteArray())
        told.shouldContainExactly("... reading Orders")
        lines.end()
        lines.end()
        told.shouldContainExactly("... reading Orders", "... á")
        lines.text.shouldBe("... reading Orders\r\n\n... á")
    }
}
