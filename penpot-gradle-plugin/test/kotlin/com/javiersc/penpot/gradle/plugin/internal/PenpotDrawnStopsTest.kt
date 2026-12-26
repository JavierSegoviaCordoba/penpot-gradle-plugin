package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The stops of a gradient with another color and another opacity, as Compose paints them. */
internal class PenpotDrawnStopsTest {

    @Test
    fun `two stops with another color and another opacity have stops between them 1`() {
        val stops: List<PenpotDrawnStop> =
            listOf(PenpotDrawnStop(0.0, "#000000", 1.0), PenpotDrawnStop(1.0, "#ffffff", 0.5))
                .painted()
        stops.shouldHaveSize(9)
        stops.first().shouldBe(PenpotDrawnStop(0.0, "#000000", 1.0))
        stops[4].shouldBe(PenpotDrawnStop(0.5, "#808080", 0.75))
        stops.last().shouldBe(PenpotDrawnStop(1.0, "#ffffff", 0.5))
    }

    @Test
    fun `stops with the same color or the same opacity stay as they are 1`() {
        val sameColor =
            listOf(PenpotDrawnStop(0.0, "#102030", 1.0), PenpotDrawnStop(1.0, "#102030", 0.0))
        sameColor.painted().shouldBe(sameColor)
        val sameOpacity =
            listOf(PenpotDrawnStop(0.0, "#102030", 0.4), PenpotDrawnStop(1.0, "#ffffff", 0.4))
        sameOpacity.painted().shouldBe(sameOpacity)
    }
}
