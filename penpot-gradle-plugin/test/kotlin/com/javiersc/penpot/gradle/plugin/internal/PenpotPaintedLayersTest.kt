package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The layers of the code are where the design draws them, with its colors and its heights. */
internal class PenpotPaintedLayersTest {

    private fun PenpotGeneratedScreens.home(): String {
        drawingViolations.map { it.message }.shouldBeEmpty()
        mismatches.map { it.message }.shouldBeEmpty()
        return files.getValue("HomeScreen.kt")
    }

    @Test
    fun `a layer with the name of others is the one of the board that the component says 1`() {
        val api =
            ScreenFixture.api(
                "Lists / record",
                ScreenFixture.parameter(
                    "title",
                    "String",
                    PenpotParameterContent.Text("texts › title"),
                ),
            )
        // The one inside another board of the same board comes first
        val texts: String =
            ScreenFixture.row(
                "texts",
                ScreenFixture.row("marked title", ScreenFixture.text("title", "Marked")),
                ScreenFixture.text("title", "John Doe"),
            )
        ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy("record", "Lists / record", texts),
                ),
                api,
            )
            .also { it.home() }
            .samples()
            .shouldContain("title = \"John Doe\"")
    }

    @Test
    fun `a row that hugs its layers has a height for the ones that fill it 1`() {
        fun heights(sizing: String): Int =
            ScreenFixture.generate(
                    ScreenFixture.screens(
                        "Home",
                        ScreenFixture.row(
                            "cards",
                            ScreenFixture.row("first"),
                            ScreenFixture.row("second")
                                .replace(
                                    """"layoutItemVSizing": "auto"""",
                                    """"layoutItemVSizing": "$sizing"""",
                                ),
                        ),
                    )
                )
                .home()
                .split(".height(IntrinsicSize.Min)")
                .size - 1
        // The boards scroll, and nothing in them needs the height of the window
        heights("auto").shouldBe(0)
        // Without it the card would take all the height that the screen has left
        heights("fill").shouldBe(2)
    }

    @Test
    fun `the content of a board has a height only for a layer that fills what is left 1`() {
        fun home(sizing: String): String =
            ScreenFixture.generate(
                    ScreenFixture.screens(
                        "Home",
                        ScreenFixture.row("card")
                            .replace(
                                """"layoutItemVSizing": "auto"""",
                                """"layoutItemVSizing": "$sizing"""",
                            ),
                    )
                )
                .home()
        home("auto").shouldNotContain("IntrinsicSize")
        home("fill")
            .shouldContain(
                ".verticalScroll(rememberScrollState())\n            .height(IntrinsicSize.Min)"
            )
    }

    @Test
    fun `each icon of a list has the color that the design gives it 1`() {
        fun star(index: Int, color: String): String =
            """
            {
              "name": "star $index", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Icons / star", "group": "Icons" },
              "children": [{
                "name": "path", "type": "path", "strokes": 1, "changed": ["stroke-group"], "appliedTokens": { "strokeColor": "$color" }
              }]
            }
            """
        val (name: String, api: PenpotComponentApi) =
            ScreenFixture.api(
                "Cards / review",
                ScreenFixture.parameter(
                    "stars",
                    "List<TStars>",
                    PenpotParameterContent.ListItems("stars[]"),
                ),
                ScreenFixture.parameter(
                    "star",
                    "@Composable (TStars) -> Unit",
                    PenpotParameterContent.ListItem("stars[]"),
                ),
            )
        val stroke = PenpotCode("1.5.dp", setOf(PenpotComponentImports.Dp))
        ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy(
                        "review",
                        "Cards / review",
                        ScreenFixture.row(
                            "stars[]",
                            star(1, "size.md"),
                            star(2, "breakpoint.wide"),
                        ),
                    ),
                ),
                name to
                    api.copy(
                        itemIcons =
                            mapOf(
                                "star" to
                                    mapOf(
                                        "" to
                                            mapOf("tint" to PenpotCode("Main"), "stroke" to stroke)
                                    )
                            )
                    ),
            )
            .also { it.home() }
            .files
            .getValue("HomeScreenSample.kt")
            .run {
                fun values(argument: String): List<String> =
                    Regex("""\b$argument = (.+),""")
                        .findAll(this)
                        .map { it.groupValues[1] }
                        .toList()
                // Each one its own, in the order of the design, and not the one of the component
                values("tint")
                    .shouldContainExactly("SampleTheme.size.md", "SampleTheme.breakpoint.wide")
                // The design doesn't change the stroke, so all have the one of the component
                values("stroke").shouldContainExactly("1.5.dp", "1.5.dp")
                lines().filter { it == "import ${PenpotComponentImports.Dp}" }.shouldHaveSize(1)
            }
    }

    @Test
    fun `a board whose height is its least one grows with its texts 1`() {
        fun code(least: String): String =
            PenpotComponentGenerator(
                    sources =
                        PenpotComponents.parse(
                            """
                            { "components": { "Lists / record": [{ "properties": {}, "root": {
                              "name": "record", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                              "layoutItemHSizing": "fill", "layoutItemVSizing": "fix", "width": 300, "height": 40,
                              "layoutItemMinH": 40, "appliedTokens": { "height": "size.md", "layoutItemMinH": "$least" },
                              "children": [{
                                "name": "title", "type": "text", "growType": "auto-width", "width": 60, "height": 20,
                                "appliedTokens": { "typography": "type.body", "fill": "color.ink" }
                              }]
                            } }] } }
                            """
                        ),
                    tokens = PenpotTokens.parse(Tokens),
                    config =
                        PenpotComponentsConfig(
                            packageName = "com.example.design",
                            themeName = "Sample",
                        ),
                )
                .generate()
                .files
                .single { it.fileName == "Record.kt" }
                .content
        code("size.md").run {
            shouldContain(".heightIn(min = SampleTheme.size.md)")
            shouldNotContain(".height(SampleTheme")
        }
        code("size.sm").shouldContain(".height(SampleTheme.size.md)")
    }

    private companion object {
        const val Tokens: String =
            """
            {
              "base": {
                "size": {
                  "sm": { "${'$'}type": "sizing", "${'$'}value": "20" },
                  "md": { "${'$'}type": "sizing", "${'$'}value": "40" }
                },
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } },
                "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "14", "fontWeights": "400",
                  "lineHeight": "1.4", "letterSpacing": "0"
                } } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
