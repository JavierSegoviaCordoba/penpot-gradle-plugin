package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/**
 * The lists of the boards of a screen, as `rows[]`, are of the caller, with as many items as it
 * has.
 */
internal class PenpotScreenListsTest {

    private val tag: Pair<String, PenpotComponentApi> =
        ScreenFixture.api(
            "Inputs / tag",
            ScreenFixture.parameter("label", "String", "the text of `label`."),
        )

    private fun tag(text: String, more: String = ""): String =
        ScreenFixture.copy(
            text.lowercase(),
            "Inputs / tag",
            ScreenFixture.text("label", text),
            more = more,
        )

    private val results: String = ScreenFixture.screens("Results", tag("Found"))

    private fun home(vararg layers: String): PenpotGeneratedScreens =
        ScreenFixture.generate(ScreenFixture.screens("Home", *layers) + "," + results, tag)

    @Test
    fun `a list of a board is a parameter with its items and what draws one 1`() {
        val generated: PenpotGeneratedScreens =
            home(
                ScreenFixture.row(
                    "rows[]",
                    tag("Oslo", more = ScreenFixture.link("Results")),
                    tag("Rome"),
                )
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("public fun <TRows> HomeScreen(")
            shouldContain("rows: List<TRows>,")
            shouldContain("row: @Composable (TRows) -> Unit,")
            shouldContain("rows.forEach { row(it) }")
            shouldNotContain("label")
        }
        generated.files.getValue("HomeScreenSample.kt").run {
            shouldContain("rows = listOf<@Composable () -> Unit>(")
            shouldContain("\"Oslo\"")
            shouldContain("\"Rome\"")
            shouldContain("navigate(PenpotScreenRoutes.ResultsScreen)")
            shouldContain("row = { item -> item() },")
        }
    }

    @Test
    fun `two lists with one name have the one of their board 1`() {
        fun card(name: String, vararg texts: String): String =
            ScreenFixture.row(
                name,
                ScreenFixture.row("rows[]", *texts.map { tag(it) }.toTypedArray()),
            )
        val generated: PenpotGeneratedScreens =
            home(card("trips", "Oslo", "Rome"), card("notes", "Call"))
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("tripsRows: List<TTripsRows>,")
            shouldContain("tripsRow: @Composable (TTripsRows) -> Unit,")
            shouldContain("notesRows: List<TNotesRows>,")
        }
    }

    @Test
    fun `an item that fills its row is drawn in it 1`() {
        val fills: String =
            tag("Oslo", more = """, "layoutItemHSizing": "fill"""")
                .replaceFirst(""""layoutItemHSizing": "auto", """, "")
        val generated: PenpotGeneratedScreens = home(ScreenFixture.row("rows[]", fills))
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("import androidx.compose.foundation.layout.RowScope")
            shouldContain("row: @Composable RowScope.(TRows) -> Unit,")
        }
        generated.files.getValue("HomeScreenSample.kt").run {
            shouldContain("import androidx.compose.foundation.layout.RowScope")
            shouldContain("listOf<@Composable RowScope.() -> Unit>(")
        }
    }

    @Test
    fun `a list marked with string has always the same rows 1`() {
        val generated: PenpotGeneratedScreens =
            home(ScreenFixture.row("rows[]", tag("Oslo"), more = """, "marks": ["@string"]"""))
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").shouldNotContain("List<")
    }
}
