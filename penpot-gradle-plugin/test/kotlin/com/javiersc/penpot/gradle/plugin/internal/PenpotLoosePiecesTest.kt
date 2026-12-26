package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotLoosePieces
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** What a screen paints by itself has to be a component, also when it is in one place. */
internal class PenpotLoosePiecesTest {

    private fun paint(fill: String, more: String = ""): String =
        """, "fills": 1, "appliedTokens": { "fill": "$fill", "r1": "radius.lg" } $more"""

    private val row: String =
        ScreenFixture.copy("row", "Lists / row", ScreenFixture.text("title", "Oslo"))

    private val mains: Map<String, List<JsonObject>> =
        mapOf(
            "Lists / card" to
                listOf(json(ScreenFixture.row("card", row, row, more = paint("color.surface")))),
            "Cards / figure" to
                listOf(
                    json(
                        ScreenFixture.row(
                            "figure",
                            ScreenFixture.text("value", "12"),
                            more = paint("color.surface"),
                        )
                    )
                ),
        )

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private fun check(vararg screens: String): List<PenpotScreenViolation> =
        PenpotLoosePieces.check(screens.map(::json), mains)

    private fun home(vararg layers: String): String = ScreenFixture.screen("Home", "wide", *layers)

    @Test
    fun `a piece that is a component of the library says which one 1`() {
        val fault: PenpotScreenViolation =
            check(home(ScreenFixture.row("trips", row, more = paint("color.surface")))).single()
        fault.screen shouldBe "Home [wide]"
        fault.rule shouldBe PenpotScreenRule.Components
        fault.layer shouldContainExactly listOf("trips")
        fault.message shouldContain "the component `Lists / card` draws the same"
    }

    @Test
    fun `a piece with another look says the component that lacks the variant 1`() {
        check(home(ScreenFixture.row("trips", row, more = paint("color.background"))))
            .single()
            .message shouldContain "`Lists / card` has the same content, so place a copy of it, or"
    }

    @Test
    fun `a piece in one place is a fault too, and a repeated one says where else it is 1`() {
        val note: String =
            ScreenFixture.row(
                "note",
                ScreenFixture.text("text", "Hello"),
                more = paint("color.surface"),
            )
        check(home(note)).single().message shouldContain "make a component of it, and place a copy"
        val both = check(home(note), ScreenFixture.screen("Trips", "wide", note))
        both shouldHaveSize 2
        both.first().message shouldContain "as it is also in `Trips [wide]`"
    }

    @Test
    fun `borders, shadows and shapes are painted too, and only the outermost piece is said 1`() {
        val line = """{ "name": "line", "type": "rect", "fills": 1, "fillColor": "#112233" }"""
        val inner: String = ScreenFixture.row("inner", line, more = paint("color.accent"))
        check(
                home(
                    ScreenFixture.row("outline", inner, more = """, "strokes": 1"""),
                    ScreenFixture.row("raised", more = """, "shadows": 1"""),
                    ScreenFixture.row("content", line),
                )
            )
            .map { it.layer } shouldContainExactly
            listOf(listOf("outline"), listOf("raised"), listOf("content", "line"))
    }

    @Test
    fun `boards that only place, copies, texts, photos and the color behind are right 1`() {
        val photo = """{ "name": "photo", "type": "rect", "fills": 1, "image": { "id": "a" } }"""
        val hidden: String =
            ScreenFixture.row("old", more = paint("color.surface", """, "hidden": true"""))
        val page: String =
            home(
                    ScreenFixture.row("top", row, more = paint("color.background")),
                    photo,
                    hidden,
                    row,
                )
                .replaceFirst(
                    """"layoutFlexDir": "column",""",
                    """"layoutFlexDir": "column", "fills": 1, "appliedTokens": { "fill": "color.background" },""",
                )
        check(page).shouldBeEmpty()
    }

    @Test
    fun `strict fails with a loose piece, whose screen is still generated 1`() {
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.row("raised", more = """, "strokes": 1"""),
                )
            )
        generated.loose.map { it.screen } shouldContainExactly
            listOf("Home [narrow]", "Home [wide]")
        generated.faults.containsAll(generated.loose) shouldBe true
        generated.textReport() shouldContain "`raised` is drawn by hand in the screen"
    }
}
