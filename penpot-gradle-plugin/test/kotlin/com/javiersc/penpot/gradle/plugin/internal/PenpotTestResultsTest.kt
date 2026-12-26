package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What the program that draws the tests says of each picture. */
internal class PenpotTestResultsTest {

    @Test
    fun `the answer is read by the path of each picture 1`() {
        PenpotTestReport.results(
                """
                [
                  { "path": "components/tag.png", "isEqual": true, "difference": 0.0001,
                    "isIdentical": false },
                  { "path": "components/chip.png", "isEqual": false, "difference": 0.3 },
                  { "path": "screens/home.png", "isEqual": false,
                    "error": "The resource `photo` isn't there" }
                ]
                """
            )
            .shouldBe(
                mapOf(
                    "components/tag.png" to PenpotTestResult(true, 0.0001),
                    "components/chip.png" to PenpotTestResult(false, 0.3),
                    "screens/home.png" to
                        PenpotTestResult(false, error = "The resource `photo` isn't there"),
                )
            )
    }
}
