package com.example.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A combination of variants that isn't drawn fails, and says the ones that are. */
class RequireDrawnTest {

    private enum class Tone {
        Calm,
        Dark,
    }

    private enum class Size {
        Small,
        Large,
    }

    private val drawn: List<List<Set<Enum<*>>>> =
        listOf(
            listOf(setOf(Tone.Calm), setOf(Size.Small, Size.Large)),
            listOf(setOf(Tone.Dark), setOf(Size.Small)),
        )

    private fun ask(tone: Tone, size: Size) =
        requireDrawn(
            component = "Cards / badge",
            asked = listOf("tone" to tone, "size" to size),
            drawn = drawn,
        )

    @Test
    fun `the ones that are drawn do nothing`() {
        ask(Tone.Calm, Size.Small)
        ask(Tone.Calm, Size.Large)
        ask(Tone.Dark, Size.Small)
    }

    @Test
    fun `another one says what was asked and what there is`() {
        val failure = assertFailsWith<IllegalArgumentException> { ask(Tone.Dark, Size.Large) }
        assertEquals(
            "`Cards / badge` isn't drawn in Penpot with tone = Dark, size = Large. " +
                "It is with tone = Calm, size = Small or Large; tone = Dark, size = Small: " +
                "ask for one of them, or draw it",
            failure.message,
        )
    }
}
