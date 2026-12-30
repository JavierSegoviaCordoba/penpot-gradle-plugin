package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** The facts in the JSON of the design, and the ones of a copy over the ones of its component. */
internal class PenpotFactsTest {

    private fun shape(json: String): PenpotShape =
        PenpotShape(Json.parseToJsonElement(json).jsonObject)

    @Test
    fun `the facts are the same ones after the JSON of the design 1`() {
        val facts =
            PenpotFacts(
                PenpotFact.Click(PenpotClickable.Tab),
                PenpotFact.Focused(PenpotStateVariant("state", "typing"), "motion.fast"),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ShiftTab, PenpotKeyAction.Previous)),
                PenpotFact.Lines(PenpotLines.All, "title"),
                PenpotFact.SelectsAll,
                TextFacts.form(
                    "{count} seats",
                    one = "{count} seat",
                    key = "seats",
                    numbers = listOf("count"),
                ),
                PenpotFact.Progress(isHorizontal = false),
                PenpotFact.Variants(
                    selected = PenpotStateVariant("checked", "yes"),
                    chosenByApp = setOf("tone"),
                ),
                PenpotDestination.Screen("Orders", "Paid"),
                PenpotScreenFact.State("Orders", "Paid"),
            )
        PenpotFacts.of(facts.json().shouldNotBeNull()).shouldBe(facts)
        PenpotFacts.None.json().shouldBeNull()
    }

    @Test
    fun `a fact goes before the one about the same thing 1`() {
        val main =
            PenpotFacts(
                PenpotFact.Click(),
                PenpotFact.Lines(1, "title"),
                PenpotFact.Lines(1, "hint"),
                PenpotDestination.Screen("Trips"),
            )
        PenpotFacts(PenpotFact.Lines(2, "title"), PenpotDestination.Missing())
            .over(main)
            .all
            .shouldContainExactly(
                PenpotFact.Lines(2, "title"),
                PenpotDestination.Missing(),
                PenpotFact.Click(),
                PenpotFact.Lines(1, "hint"),
            )
    }

    @Test
    fun `the name of a layer is only its name 1`() {
        val names: List<String> =
            listOf("Support @ Acme", "write @home", "minus @clickable: button", "title @data")
        names.forEach { name ->
            for (type: String in listOf("frame", "text")) {
                val layer: PenpotShape = shape("""{"name": "$name", "type": "$type"}""")
                layer.name.shouldBe(name)
                layer.facts.shouldBe(PenpotFacts.None)
                layer.clicked.shouldBeNull()
            }
        }
    }

    @Test
    fun `a layer is clicked as it says, or as a button with a link 1`() {
        shape("""{"name": "minus", "type": "frame", ${says(PenpotFact.Click())}}""")
            .clicked
            .shouldBe(PenpotClickable.Button)
        shape("""{"name": "plus", "type": "frame", "interactions": ["click"]}""")
            .clicked
            .shouldBe(PenpotClickable.Button)
        shape("""{"name": "chips", "type": "frame", ${says(PenpotFact.Scrolls)}}""")
            .clicked
            .shouldBeNull()
    }
}
