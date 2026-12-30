package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test

/** The function of the values of the days has the date only when it reads it. */
internal class PenpotCalendarSamplesTest {

    private fun function(vararg months: List<Pair<Int, String>>): String =
        PenpotCalendarSamples.function("date", "date.dayOfMonth", months.toList())

    @Test
    fun `a value of all the days does not read the date 1`() {
        // Not even when the value has the text of the date
        function(listOf(1 to "\"date.plan\"", 2 to "\"date.plan\"")).lines().first().shouldBe("{")
    }

    @Test
    fun `a value that changes with the day or with the month reads the date 1`() {
        function(listOf(1 to "true", 2 to "false", 3 to "false")).shouldStartWith("{ date ->\n")
        function(listOf(1 to "true"), listOf(1 to "false")).shouldStartWith("{ date ->\n")
    }
}
