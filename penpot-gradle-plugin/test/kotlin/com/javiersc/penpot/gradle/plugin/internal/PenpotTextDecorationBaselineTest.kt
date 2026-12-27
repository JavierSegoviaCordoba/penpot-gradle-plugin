package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The line through a text rests where its letters rest. */
internal class PenpotTextDecorationBaselineTest {

    @Test
    fun `the line of a text follows the baseline rounded to a whole pixel 1`() {
        PenpotBaseText.file(prefix = "Sample", packageName = "com.example")
            .content
            .shouldContain("round(lines.getLineBaseline(line)) + position.toPx()")
    }
}
