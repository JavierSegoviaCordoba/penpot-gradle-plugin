package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A hover that a scroll would cut is said, with its screen, its layer and what is missing. */
internal class PenpotScreenHoverCutsTest {

    private fun card(more: String = ""): String =
        ScreenFixture.row(
            "card",
            ScreenFixture.text("title", "Next visit"),
            more = ScreenFixture.link("Results") + more,
        )

    private val header: String =
        ScreenFixture.row(
            "header",
            ScreenFixture.text("name", "Visits"),
            more = """, "fixedScroll": true""",
        )

    /** A screen that scrolls its [layers], under a fixed header if it [hasHeader]. */
    private fun board(width: String, hasHeader: Boolean, layers: Array<out String>): String =
        """
        {
          "screen": "Home", "width": "$width",
          "root": {
            "name": "Home [$width]", "type": "frame", "layout": "flex",
            "layoutFlexDir": "column", "layoutItemVSizing": "auto",
            "children": [${(listOfNotNull(header.takeIf { hasHeader }) + layers).joinToString()}]
          }
        }
        """

    private fun cuts(
        vararg layers: String,
        hasHeader: Boolean = true,
    ): List<PenpotScreenViolation> =
        ScreenFixture.generate(
                listOf("narrow", "wide").joinToString { board(it, hasHeader, layers) } +
                    "," +
                    ScreenFixture.screens("Results", ScreenFixture.text("total", "Two")),
            )
            .violations
            .filter { "the hover of" in it.message }

    private fun column(padding: Int): String =
        """
        {
          "name": "content", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "layoutPadding": { "p1": $padding, "p3": $padding },
          "children": [${card()}]
        }
        """

    @Test
    fun `a link under a fixed header without room is said 1`() {
        val cuts: List<PenpotScreenViolation> = cuts(card(""", "width": 200, "height": 24"""))
        cuts.first().message.shouldContain("`card` has no room at its top")
        cuts.first().message.shouldContain("12px are missing")
    }

    @Test
    fun `the room of the boards around the link counts 1`() {
        cuts(column(padding = 16)).shouldBeEmpty()
    }

    @Test
    fun `a link with a background stays inside itself 1`() {
        cuts(card(""", "width": 200, "height": 48, "fills": 1""")).shouldBeEmpty()
    }

    @Test
    fun `each width is said 1`() {
        cuts(card(""", "width": 200, "height": 48""")).shouldHaveSize(2)
    }

    @Test
    fun `the edge of the window cuts nothing 1`() {
        cuts(card(""", "width": 200, "height": 48"""), hasHeader = false).shouldBeEmpty()
    }
}
