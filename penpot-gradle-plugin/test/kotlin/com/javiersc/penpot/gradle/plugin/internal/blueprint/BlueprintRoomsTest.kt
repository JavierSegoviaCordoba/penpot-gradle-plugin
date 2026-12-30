package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotLines
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Component
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Layer
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.board
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.file
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.text
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.textWithoutRoom
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

class BlueprintRoomsTest {

    private fun library(vararg components: Component): Pair<String, JsonObject> =
        "library" to file("Library", emptyList(), components.toList())

    private fun screens(vararg boards: Layer): Pair<String, JsonObject> =
        "shop" to file("Shop", boards.toList())

    private val ellipsis: String = """{"lines": 1, "tooLong": "ellipsis"}"""

    @Test
    fun `every text of a component or of a screen says what happens when it doesn't fit 1`() {
        val design: BlueprintDesign =
            design(
                library(
                    Component(
                        board(
                            "card",
                            "card",
                            textWithoutRoom("title", "title", "Lisbon"),
                            text("detail", "detail", "Seats left"),
                            textWithoutRoom("empty", "empty", " "),
                        ),
                        "Card",
                    )
                ),
                screens(
                    board("trips", "Trips [wide]", textWithoutRoom("heading", "heading", "Trips")),
                    // Nobody generates a draft
                    board("notes", "Notes", textWithoutRoom("note", "note", "To do")),
                ),
            )
        design.notes
            .map { it.layer to it.isLack }
            .shouldContainExactly("card > title" to true, "Trips [wide] > heading" to true)
    }

    @Test
    fun `what is written in a field scrolls, and what is drawn by hand isn't generated 1`() {
        fun texts(id: String) =
            arrayOf(
                textWithoutRoom("$id-value", "value", "Jane Doe"),
                textWithoutRoom("$id-placeholder", "placeholder", "Name"),
            )
        design(
                library(
                    Component(
                        board(
                            "field",
                            "field",
                            *texts("field"),
                            says = mapOf("field" to """{"type": "text"}"""),
                        ),
                        "Field",
                    ),
                    Component(
                        board(
                            "map",
                            "map",
                            *texts("map"),
                            says = mapOf("custom" to """{"name": "map"}"""),
                        ),
                        "Map",
                    ),
                    Component(board("icon", "icon", *texts("icon")), "Clock", group = "Icons"),
                ),
            )
            .notes
            .filter { it.isLack }
            .map { it.layer }
            .shouldContainExactly("field > placeholder")
    }

    @Test
    fun `an amount never has an ellipsis, and a phrase can have it 1`() {
        fun notes(words: String, room: String): List<String> =
            design(
                    library(
                        Component(
                            board(
                                "card",
                                "card",
                                text("value", "value", words, says = mapOf("room" to room)),
                            ),
                            "Card",
                        )
                    ),
                    tokens =
                        """{ "base": { "type": { "small": { "${'$'}type": "typography",
                            "${'$'}value": { "fontSizes": "12" } } } } }""",
                )
                .notes
                .map { it.message }
        notes("1,234.50 €", ellipsis)
            .single()
            .shouldBe(
                "it draws `1,234.50 €`, and its `room` cuts it, so it would be another amount: " +
                    "choose `shrink`, or `wrap` out of a component"
            )
        notes("1,234.50 €", """{"tooLong": "wrap"}""").shouldBeEmpty()
        notes("1,234.50 €", """{"lines": 1, "tooLong": "shrink"}""").shouldBeEmpty()
        notes("1,234.50 €", """{"lines": 2, "tooLong": "ellipsis"}""").shouldBeEmpty()
        notes("1.234 EUR", ellipsis).single().shouldContain("it draws `1.234 EUR`")
        listOf("Pay 1,234.50 €", "18 / 30", "1 € ≈ 7.8 ¥", "3 PRO", "1 EUR = 1.1 USD").forEach {
            notes(it, ellipsis).shouldBeEmpty()
        }
    }

    @Test
    fun `a text that takes all its lines says it, and one with an ellipsis its number 1`() {
        fun saysWith(room: String): List<PenpotFact> =
            design(
                    screens(
                        board(
                            "trips",
                            "Trips [wide]",
                            text("title", "title", "Trips", says = mapOf("room" to room)),
                        )
                    )
                )
                .allSays("title")
        saysWith("""{"tooLong": "wrap"}""").shouldContainExactly(PenpotFact.Lines(PenpotLines.All))
        saysWith(ellipsis).shouldContainExactly(PenpotFact.Lines(1))
    }

    @Test
    fun `the build says the first texts, how many more there are, and what fills them 1`() {
        BlueprintNote.lacking(emptyList()).shouldBeNull()
        val lacks: List<BlueprintNote> =
            (1..25).map { BlueprintNote("Shop", "card > title $it", "", isFault = true) }
        BlueprintNote.lacking(lacks).shouldNotBeNull().run {
            shouldContain("25 texts don't say what happens when they don't fit")
            shouldContain("`penpot-cli fix <file> --from blueprint`")
            shouldContain("`card > title 20` of the Penpot file `Shop`")
            shouldEndWith("and 5 more, which `penpotAnalyze` lists")
        }
        BlueprintNote.lacking(lacks.take(1)).shouldNotBeNull().shouldContain("A text doesn't say")
    }
}
