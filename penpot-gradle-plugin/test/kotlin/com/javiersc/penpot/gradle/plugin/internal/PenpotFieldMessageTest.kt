package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PenpotFieldMessageTest {

    @Test
    fun `the height of the message of a field is not written by the intrinsic sizes 1`() {
        val content: String = PenpotFieldMessage.file("Sample", "sample.design").content
        val field: String =
            content
                .substringAfter("fun Modifier.sampleFieldMessage(")
                .substringBefore("fun Modifier.sampleAboveFieldMessage(")

        field.substringBefore("override").shouldNotContain("layout {")
        field.substringAfter("MeasureScope.measure(").shouldContain("height.intValue =")
        listOf("minIntrinsicWidth", "minIntrinsicHeight", "maxIntrinsicWidth", "maxIntrinsicHeight")
            .forEach { field.shouldContain("override fun IntrinsicMeasureScope.$it(") }
    }

    @Test
    fun `what is over a field accepts a height without a limit 1`() {
        with(PenpotFieldMessage.file("Sample", "sample.design").content) {
            shouldContain("measurable.measure(constraints.offset(vertical = -message))")
            shouldNotContain("constraints.maxHeight - ")
        }
    }
}
