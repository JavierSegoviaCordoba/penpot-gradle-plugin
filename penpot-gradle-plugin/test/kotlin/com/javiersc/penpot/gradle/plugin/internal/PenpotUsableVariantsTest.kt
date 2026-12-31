package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The copies whose component has a disabled variant, as the arrow to the next day. */
internal class PenpotUsableVariantsTest {

    private val tone =
        PenpotComponentParameter(
            name = "tone",
            type = "ArrowTone",
            kind = PenpotComponentParameter.Kind.Variant,
            content = PenpotParameterContent.Variant("tone"),
            doc = "the `tone` variant.",
            hasDefault = false,
        )

    private fun arrow(disabled: PenpotStateVariant?, click: String): PenpotComponentApi =
        ScreenFixture.api(
                "Buttons / arrow",
                tone,
                ScreenFixture.parameter("onClick", click, PenpotParameterContent.Callback),
            )
            .second
            .copy(
                variants =
                    mapOf(
                        "tone" to
                            PenpotComponentVariant(
                                "ArrowTone",
                                mapOf("default" to "Default", "disabled" to "Disabled"),
                            )
                    ),
                facts = PenpotFacts(PenpotFact.Variants(disabled = disabled)),
            )

    private fun copy(tone: String, more: String = ""): String =
        """
        {
          "name": "next", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": {
            "component": "Buttons / arrow", "group": "Buttons", "properties": { "tone": "$tone" }
          },
          "children": [] $more
        }
        """

    private fun generate(
        drawn: String,
        disabled: PenpotStateVariant? = PenpotStateVariant("tone", "disabled"),
        click: String = "(() -> Unit)?",
        more: String = "",
    ): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${ScreenFixture.screens("Day", copy(drawn, more))}], "images": {},
                          "components": { "Buttons / arrow": [${copy("default")}, ${copy("disabled")}] } }"""
                    ),
                tokensJson = ScreenFixture.Tokens,
                apis = mapOf("Buttons / arrow" to arrow(disabled, click)),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()

    private fun PenpotGeneratedScreens.screen(): String = files.getValue("DayScreen.kt")

    @Test
    fun `a copy is disabled only while the app gives no click 1`() {
        for (drawn: String in listOf("default", "disabled")) {
            val generated: PenpotGeneratedScreens = generate(drawn)
            generated.drawingViolations.shouldBeEmpty()
            generated
                .screen()
                .shouldContain(
                    "tone = if (onClick == null) ArrowTone.Disabled else ArrowTone.Default,"
                )
        }
    }

    @Test
    fun `the sample draws it as the design 1`() {
        generate("disabled").samples().shouldContain("onClick = null")
        generate("default").samples().shouldNotContain("onClick = null")
    }

    @Test
    fun `one that does something in the screen can be used and one that opens another one is as drawn 1`() {
        fun screen(action: String): String =
            generate("disabled", more = """, "interactions": [{ $action }]""").screen()
        screen(""""action": "app", "description": "shows the day after"""")
            .shouldContain("if (onClick == null) ArrowTone.Disabled else ArrowTone.Default,")
        screen(""""action": "navigate", "screen": "Day"""")
            .shouldContain("tone = ArrowTone.Disabled,")
    }

    @Test
    fun `it is as it is drawn if nobody says which one is disabled or it always has a click 1`() {
        for (generated: PenpotGeneratedScreens in
            listOf(
                generate("disabled", disabled = null),
                generate("disabled", click = "() -> Unit"),
            )) {
            generated.screen().run {
                shouldContain("tone = ArrowTone.Disabled,")
                shouldNotContain("if (onClick == null)")
            }
        }
    }
}
