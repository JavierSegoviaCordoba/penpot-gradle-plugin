package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What a clicked layer without words is for who can't see it. */
class PenpotAccessibleNamesTest {

    @Test
    fun `a clicked component without words takes its name and one with words doesn't 1`() {
        val arrow: String =
            component("Buttons / arrow", PenpotFacts(PenpotFact.Click()), icon()).kotlin()
        arrow.shouldContain("contentDescription: String? = null")
        arrow.shouldContain(".accessibleName(contentDescription)")
        val save: String =
            component("Buttons / save", PenpotFacts(PenpotFact.Click()), text("label")).kotlin()
        save.shouldNotContain("contentDescription: String?")
    }

    @Test
    fun `a value isn't words 1`() {
        val bell: String =
            component(
                    "Buttons / bell",
                    PenpotFacts(PenpotFact.Click()),
                    icon(),
                    text("count", """, "value": true"""),
                )
                .kotlin()
        bell.shouldContain("contentDescription: String? = null")
    }

    @Test
    fun `the clicked layers of a component take theirs, and it is known which one 1`() {
        val stepper: PenpotGeneratedComponents = stepper()
        stepper.kotlin().shouldContain("minusContentDescription: String? = null")
        val api: PenpotComponentApi = stepper.apis.getValue("Inputs / stepper")
        api.accessibleNames.shouldBe(mapOf("minus" to "One less"))
        api.parameters
            .filter { it.content is PenpotParameterContent.AccessibleName }
            .map { it.layer }
            .shouldContainExactly("minus", "plus")
    }

    @Test
    fun `the screens say what the design says, or else the name of the layer 1`() {
        val seats: String =
            screen(
                stepper(),
                ScreenFixture.copy(
                    "seats",
                    "Inputs / stepper",
                    board("minus"),
                    ScreenFixture.text("count", "3"),
                    board("plus"),
                ),
            )
        seats.shouldContain("minusContentDescription = \"One less\"")
        seats.shouldContain("plusContentDescription = \"Plus\"")

        val arrow: PenpotGeneratedComponents =
            component("Buttons / arrow", PenpotFacts(PenpotFact.Click()), icon())
        screen(arrow, ScreenFixture.copy("previous-day", "Buttons / arrow"))
            .shouldContain("contentDescription = \"Previous day\"")
        val own = """, ${says(PenpotFact.AccessibleName("The day before"))}"""
        screen(arrow, ScreenFixture.copy("previous-day", "Buttons / arrow", more = own))
            .shouldContain("contentDescription = \"The day before\"")
    }

    @Test
    fun `a copy says its own of a layer that its component names too 1`() {
        val seats: String =
            screen(
                stepper(),
                ScreenFixture.copy(
                    "seats",
                    "Inputs / stepper",
                    board("minus", PenpotFact.AccessibleName("One seat less")),
                    ScreenFixture.text("count", "3"),
                    board("plus"),
                ),
            )
        seats.shouldContain("minusContentDescription = \"One seat less\"")
        seats.shouldNotContain("One less")
    }

    @Test
    fun `a name that says nothing is in the report 1`() {
        val arrow: PenpotGeneratedComponents =
            component("Buttons / arrow", PenpotFacts(PenpotFact.Click()), icon())
        val generated: PenpotGeneratedScreens =
            generate(arrow, ScreenFixture.copy("arrow", "Buttons / arrow"))
        generated.samples().shouldNotContain("contentDescription")
        generated.notes.getValue(PenpotScreenNotes.Nameless).toList().first().shouldContain("arrow")
    }

    @Test
    fun `without a name that says it, the screen that its link opens does 1`() {
        fun arrow(name: String, link: String): String =
            screen(
                component("Buttons / arrow", PenpotFacts(PenpotFact.Click()), icon()),
                ScreenFixture.copy(name, "Buttons / arrow", more = """, "interactions": [$link]"""),
            )
        val opens = """{ "action": "open-overlay", "screen": "Orders · New order (dialog)" }"""
        arrow("action", opens).shouldContain("contentDescription = \"New order\"")
        arrow("add", opens).shouldContain("contentDescription = \"Add\"")
        arrow("action", """{ "action": "back" }""").shouldContain("contentDescription = \"Back\"")
    }

    @Test
    fun `the last part of the name of a screen says where a link goes 1`() {
        fun name(screen: String?): String? = PenpotAccessibleNames.ofLink("navigate", screen)
        name("Orders - New order (sheet)").shouldBe("New order")
        name("Check-in").shouldBe("Check-in")
        name("Orders · 12").shouldBeNull()
        name(null).shouldBeNull()
        PenpotAccessibleNames.ofLink("close-overlay", null).shouldBe("Close")
        PenpotAccessibleNames.ofLink("open-url", null).shouldBeNull()
    }

    @Test
    fun `the name of a layer is read as words 1`() {
        PenpotAccessibleNames.ofLayer("previous-day", component = "Buttons / arrow")
            .shouldBe("Previous day")
        PenpotAccessibleNames.ofLayer("icon-button", component = null).shouldBeNull()
        PenpotAccessibleNames.ofLayer("arrow", component = "Buttons / arrow").shouldBeNull()
        PenpotAccessibleNames.ofLayer("12", component = null).shouldBeNull()
    }

    private fun stepper(): PenpotGeneratedComponents =
        component(
            "Inputs / stepper",
            PenpotFacts.None,
            board("minus", PenpotFact.Click(), PenpotFact.AccessibleName("One less")),
            text("count", """, "value": true"""),
            board("plus", PenpotFact.Click()),
        )

    private fun screen(components: PenpotGeneratedComponents, copy: String): String =
        generate(components, copy).files.values.joinToString("\n")

    private fun generate(
        components: PenpotGeneratedComponents,
        copy: String,
    ): PenpotGeneratedScreens =
        ScreenFixture.generate(
            ScreenFixture.screens("Home", copy),
            *components.apis.toList().toTypedArray(),
        )

    private fun PenpotGeneratedComponents.kotlin(): String = files.joinToString("\n") { it.content }

    private fun component(
        name: String,
        says: PenpotFacts,
        vararg layers: String,
    ): PenpotGeneratedComponents {
        val main =
            """
            {
              "properties": {}, ${says(says)},
              "root": {
                "name": "$name", "type": "frame", "width": 120, "height": 40, "layout": "flex",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "children": [${layers.joinToString()}]
              }
            }
            """
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse("""{ "components": { "$name": [$main] } }"""),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }
    }

    private fun icon(): String =
        """{ "name": "arrow", "type": "frame", "width": 40, "height": 40, "layoutItemHSizing": "fix", "layoutItemVSizing": "fix", "appliedTokens": { "layoutItemWidth": "size.md", "width": "size.md", "height": "size.md" }, "children": [] }"""

    private fun board(name: String, vararg says: PenpotFact): String =
        """{ "name": "$name", ${says(*says)}, "type": "frame", "width": 40, "height": 40, "appliedTokens": { "width": "size.md", "height": "size.md" }, "children": [] }"""

    private fun text(name: String, more: String = ""): String =
        """
        {
          "name": "$name", "type": "text", "width": 40, "height": 20, "growType": "auto-width",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "appliedTokens": { "fill": "color.text", "typography": "type.body" } $more
        }
        """

    private companion object {
        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "40" } },
                "color": { "text": { "${'$'}type": "color", "${'$'}value": "#102030" } },
                "type": {
                  "body": {
                    "${'$'}type": "typography",
                    "${'$'}value": {
                      "fontFamilies": ["Sample"], "fontSizes": "14", "fontWeights": "400",
                      "lineHeights": "1.4", "letterSpacing": "0"
                    }
                  }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
