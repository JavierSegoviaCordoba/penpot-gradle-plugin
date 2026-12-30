package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What only a layer in a box with a fault would call isn't written. */
internal class PenpotBoxedHelpersTest {

    private val field: Pair<String, PenpotComponentApi> =
        ScreenFixture.api(
            "Inputs / field",
            ScreenFixture.parameter("value", "String", PenpotParameterContent.FieldText("value")),
            ScreenFixture.parameter(
                name = "onValueChange",
                type = "(String) -> Unit",
                content = PenpotParameterContent.Callback,
                kind = PenpotComponentParameter.Kind.Click,
            ),
            says = PenpotFacts(PenpotFact.Field(PenpotTextField.Plain)),
        )

    /** A copy that turns, and whose arrow down goes to the next field. */
    private val turning: String =
        ScreenFixture.copy(
            "people",
            "Inputs / field",
            ScreenFixture.text("value", "2"),
            more =
                ", " +
                    says(
                        PenpotFact.Spins,
                        PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowDown, PenpotKeyAction.Next)),
                    ),
        )

    /** A row that spreads its layers, with a stroke at its start, as wide as [sizing] says. */
    private fun card(sizing: String): String =
        """
        {
          "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "row", "width": 300,
          "layoutItemHSizing": "$sizing", "layoutItemVSizing": "auto", "layoutJustifyContent": "space-between",
          "layoutGap": { "columnGap": 12, "rowGap": 12 }, "strokes": 1,
          "strokeSides": { "strokeWidthLeft": 1, "strokeWidthTop": 0, "strokeWidthRight": 0, "strokeWidthBottom": 0 },
          "appliedTokens": {
            "columnGap": "space.sm", "rowGap": "space.sm", "strokeColor": "color.ink", "strokeWidthLeft": "border.thin"
          },
          "children": [$turning]
        }
        """

    private fun generate(vararg layers: String): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${ScreenFixture.screens("Home", *layers)}], "components": {}, "images": {} }"""
                    ),
                tokensJson = Tokens,
                apis = mapOf(field),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()

    private val files: List<String> =
        listOf("PenpotScreenSideBorder.kt", "PenpotScreenMinimumGap.kt")

    private val code: List<String> =
        listOf(
            "private fun Modifier.spin(): Modifier",
            "private fun Modifier.onKey(",
            "val focusManager: FocusManager",
            "import androidx.compose.ui.input.key.Key\n",
        )

    @Test
    fun `what a layer calls is written with it 1`() {
        val generated: PenpotGeneratedScreens = generate(card("fill"))
        generated.drawingViolations.map { it.message }.shouldBeEmpty()
        files.forEach { generated.files.keys.shouldContain(it) }
        code.forEach { generated.files.getValue("HomeScreen.kt").shouldContain(it) }
    }

    @Test
    fun `what only a layer in a box calls is not written 1`() {
        // Its width has no token
        val generated: PenpotGeneratedScreens = generate(card("fix"))
        generated.drawingViolations
            .map { it.rule }
            .distinct()
            .shouldBe(listOf(PenpotScreenRule.Sizes))
        generated.files.getValue("HomeScreen.kt").shouldContain("PenpotScreenFault(")
        files.forEach { generated.files.keys.shouldNotContain(it) }
        code.forEach { generated.files.getValue("HomeScreen.kt").shouldNotContain(it) }
    }

    @Test
    fun `what a layer calls before the one in a box is still written 1`() {
        val generated: PenpotGeneratedScreens = generate(card("fill"), card("fix"))
        generated.files.getValue("HomeScreen.kt").shouldContain("PenpotScreenFault(")
        files.forEach { generated.files.keys.shouldContain(it) }
        code.forEach { generated.files.getValue("HomeScreen.kt").shouldContain(it) }
    }

    @Test
    fun `a whole board in a box has no bars 1`() {
        fun pinned(name: String, edge: String): String =
            ScreenFixture.row(
                name,
                more =
                    """, "absolute": true, "constraintsH": "leftright", "constraintsV": "$edge",
                    "offsets": { "top": 0, "left": 0, "right": 0, "bottom": 700 }""",
            )
        // A layer that scales with the board is a fault of the board
        val generated: PenpotGeneratedScreens =
            generate(pinned("header", "top"), pinned("photo", "scale"), card("fill"))
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("PenpotScreenFault(")
            shouldNotContain("PenpotScreenBars(")
        }
        generated.files.keys.shouldNotContain("PenpotScreenBars.kt")
    }

    private companion object {
        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
                "space": { "sm": { "${'$'}type": "spacing", "${'$'}value": "12" } },
                "border": { "thin": { "${'$'}type": "borderWidth", "${'$'}value": "1" } },
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } }
              }
            }
            """
    }
}
