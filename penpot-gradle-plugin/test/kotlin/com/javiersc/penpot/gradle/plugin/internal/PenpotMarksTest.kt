package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

internal class PenpotMarksTest {

    @Test
    fun `custom marks are declared with a valid name 1`() {
        PenpotMarks.customMarks(listOf("heatmap", "line-chart"))
            .shouldBe(setOf("heatmap", "line-chart"))
        shouldThrow<PenpotGenerationException> { PenpotMarks.customMarks(listOf("Line Chart")) }
            .message
            .orEmpty()
            .shouldContain("as `customMarks(\"line-chart\")`")
    }

    @Test
    fun `custom marks can't be a built-in mark 1`() {
        shouldThrow<PenpotGenerationException> { PenpotMarks.customMarks(listOf("material")) }
            .message
            .shouldBe("`@material` is a built-in mark; remove it from `customMarks`")
    }
}
