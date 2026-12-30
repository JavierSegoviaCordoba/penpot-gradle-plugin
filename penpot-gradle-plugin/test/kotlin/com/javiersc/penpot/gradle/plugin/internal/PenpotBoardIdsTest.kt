package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The boards of a file by the screen and the width of their pictures. */
internal class PenpotBoardIdsTest {

    private val root = "00000000-0000-0000-0000-000000000000"

    @Test
    fun `the boards of an overlay are of its screen, whatever their kind 1`() {
        val file =
            Json.parseToJsonElement(
                """
                { "data": { "pagesIndex": { "p": { "objects": {
                  "$root": { "shapes": ["a", "b", "c"] },
                  "a": { "name": "Home [wide]" },
                  "b": { "name": "Share (sheet) [narrow]" },
                  "c": { "name": "Share (dialog) [wide]", ${says(PenpotScreenFact.Title("Share"))} }
                } } } } }
                """
            ) as JsonObject
        PenpotScreensExtractor.boardIds(file)
            .shouldBe(
                mapOf(
                    ("Home" to "wide") to "a",
                    ("Share (overlay)" to "narrow") to "b",
                    ("Share (overlay)" to "wide") to "c",
                )
            )
    }
}
