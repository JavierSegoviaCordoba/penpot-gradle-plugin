package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test

/** The air of the effects of a link is the same at both sides of it. */
internal class PenpotClickSpacesTest {

    private fun distance(value: Double): PenpotClickEffects.Distance =
        PenpotClickEffects.Distance(value) { "space" }

    private fun neighbor(): PenpotClickEffects.Neighbor =
        PenpotClickEffects.Neighbor(
            hasClicks = false,
            margin = PenpotClickEffects.Distance(0.0) { null },
        )

    private fun spaces(
        gap: Double,
        padding: List<PenpotClickEffects.Distance>?,
    ): List<Pair<String, String>> =
        PenpotClickEffects.spaces(
            PenpotClickEffects.Clicked(PenpotClickEffects.Kind.Around, 80.0, 48.0),
            PenpotClickEffects.Place(
                isVertical = false,
                before = neighbor(),
                after = null,
                gap = distance(gap),
                lines = null,
                padding = padding,
                margin = List(4) { PenpotClickEffects.Distance(0.0) { null } },
            ),
        )

    @Test
    fun `the side with less air sets the one of the other 1`() {
        spaces(gap = 4.0, padding = null).shouldContainExactly("start" to "space", "end" to "space")
    }

    @Test
    fun `with room at both sides nothing is limited 1`() {
        spaces(gap = 16.0, padding = null).shouldBeEmpty()
    }
}
