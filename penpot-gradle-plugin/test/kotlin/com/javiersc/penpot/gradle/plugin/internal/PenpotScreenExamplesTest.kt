package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The strings of the samples, in the functions that can't read them. */
internal class PenpotScreenExamplesTest {

    /** The code of a string whose key isn't known yet. */
    private fun string(number: Int): String = "penpotString(Res.string.\u0004$number\u0004)"

    @Test
    fun `a function that isn't composable takes its strings from outside 1`() {
        withStringsOutside("{ day -> listOf(${string(3)}, ${string(12)})[day.ordinal] }")
            .shouldBe(
                "listOf(${string(3)}, ${string(12)})" +
                    ".let { texts -> { day -> listOf(texts[0], texts[1])[day.ordinal] } }"
            )
        withStringsOutside("{ if (it.isFirst) ${string(1)} else ${string(1)} }")
            .shouldBe(
                "listOf(${string(1)}).let { texts -> { if (it.isFirst) texts[0] else texts[0] } }"
            )
    }

    @Test
    fun `a function without strings is the same 1`() {
        withStringsOutside("{ \"January\" }").shouldBe("{ \"January\" }")
    }
}
