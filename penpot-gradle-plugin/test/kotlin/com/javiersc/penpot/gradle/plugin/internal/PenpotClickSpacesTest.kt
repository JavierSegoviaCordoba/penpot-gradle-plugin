package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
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
    ): List<Pair<String, PenpotCode>> =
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
        spaces(gap = 4.0, padding = null)
            .shouldContainExactly("start" to PenpotCode("space"), "end" to PenpotCode("space"))
    }

    @Test
    fun `a side without a gap carries the import of its zero 1`() {
        val noGap = PenpotClickEffects.Distance(0.0) { null }
        spaces(gap = 16.0, padding = List(4) { noGap })
            .toMap()["end"]
            .shouldBe(PenpotCode("0.dp", setOf("androidx.compose.ui.unit.dp")))
    }

    @Test
    fun `with room at both sides nothing is limited 1`() {
        spaces(gap = 16.0, padding = null).shouldBeEmpty()
    }

    @Test
    fun `a sum that two clicked layers share is halved whole, and one token alone too 1`() {
        fun shared(margin: PenpotClickEffects.Distance): PenpotCode? {
            val none = PenpotClickEffects.Distance(0.0) { null }
            val place =
                PenpotClickEffects.Place(
                    isVertical = false,
                    before = null,
                    after = PenpotClickEffects.Neighbor(hasClicks = true, margin = none),
                    gap = distance(2.0),
                    lines = null,
                    padding = null,
                    margin = listOf(none, margin, none, none),
                )
            val clicked =
                PenpotClickEffects.Clicked(
                    PenpotClickEffects.Kind.Circle,
                    width = 20.0,
                    height = 48.0,
                )
            return PenpotClickEffects.spaces(clicked, place).toMap()["end"]
        }
        shared(PenpotClickEffects.Distance(0.0) { null }).shouldBe(PenpotCode("space / 2"))
        shared(PenpotClickEffects.Distance(2.0) { "margin" })
            .shouldBe(PenpotCode("(space + margin) / 2"))
    }
}
