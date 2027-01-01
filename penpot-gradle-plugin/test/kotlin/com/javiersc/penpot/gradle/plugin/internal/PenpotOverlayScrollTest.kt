package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What scrolls in a dialog or a sheet that is taller than its window. */
internal class PenpotOverlayScrollTest {

    private val fixed: String = """, "fixedScroll": true"""

    /** A board that hugs its layers, as a dialog does. */
    private fun board(name: String, width: String, more: String): String =
        """
        {
          "screen": "$name", "width": "$width",
          "root": {
            "name": "$name [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
            "layoutItemVSizing": "auto", "width": 40, "appliedTokens": { "width": "size.md" },
            "children": [
              ${ScreenFixture.copy("handle", Bar)},
              ${ScreenFixture.copy("header", Bar, more = more)},
              ${ScreenFixture.copy("changes", Bar)},
              ${ScreenFixture.copy("actions", Bar, more = more)}
            ]
          }
        }
        """

    private fun overlay(more: String): String {
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                board("History (dialog)", "wide", more) +
                    "," +
                    board("History (sheet)", "narrow", more),
                ScreenFixture.api(Bar),
            )
        generated.drawingViolations.shouldBeEmpty()
        return generated.files.getValue("HistoryOverlay.kt")
    }

    @Test
    fun `the fixed layers of an overlay stay in sight and the other ones scroll 1`() {
        val code: String = overlay(fixed)
        // It is as high as its layers when they fit
        code.shouldContain(
            """
            |        Column(
            |            modifier = Modifier
            |                .weight(1f, fill = false)
            |                .verticalScroll(rememberScrollState()),
            """
                .trimMargin()
        )
        // The handle stays over the header, though only the header is fixed
        code.substringAfter("Column(").substringBefore("weight(").split("Bar(").size.shouldBe(3)
        Regex("verticalScroll\\(").findAll(code).count().shouldBe(2)
    }

    @Test
    fun `an overlay without fixed layers scrolls whole 1`() {
        overlay("").run {
            shouldContain(".verticalScroll(rememberScrollState())")
            shouldNotContain("weight(")
        }
    }

    private companion object {
        const val Bar: String = "Dialogs / bar"
    }
}
