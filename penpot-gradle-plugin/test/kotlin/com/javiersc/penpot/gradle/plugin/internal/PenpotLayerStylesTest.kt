package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** What a copy changes of the layers of its component. */
internal class PenpotLayerStylesTest {

    private fun json(code: String): JsonObject = Json.parseToJsonElement(code) as JsonObject

    /** A half of the weekend with the colors of [month]. */
    private fun day(month: String, width: String = "border.thin"): JsonObject =
        json(
            """
            {
              "name": "saturday", "type": "frame", "fills": 1, "strokes": 1, "strokeKind": "center",
              "changed": ["fill-group", "stroke-group"],
              "appliedTokens": {
                "fill": "color.month.$month.weekend", "strokeColor": "color.month.$month.weekend",
                "strokeWidth": "$width"
              }
            }
            """
        )

    @Test
    fun `the colors of another month are not a change in the card of a month 1`() {
        PenpotLayerStyles.changes(day("october"), day("july"), isMonth = true).shouldBeEmpty()
        PenpotLayerStyles.changes(day("october", "border.thick"), day("july"), isMonth = true)
            .keys
            .shouldContainExactly(PenpotLayerStyle.Border)
        // In another component nobody gives them, so the copy does
        PenpotLayerStyles.changes(day("october"), day("july"))
            .shouldBe(mapOf(PenpotLayerStyle.Color to true, PenpotLayerStyle.Border to true))
    }

    private val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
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

    private fun content(align: String, size: Int): String =
        """
        "content": { "type": "root", "children": [{ "type": "paragraph", "textAlign": "$align", "children": [
          { "text": "$ 20", "fontSize": "$size" }
        ] }] }
        """

    /** A screen with a copy of `Cards / total`, whose text has other [align] and [size]. */
    private fun extracted(align: String, size: Int = 14, main: String = "left"): JsonObject {
        val style = """"appliedTokens": { "typography": "type.body", "fill": "color.ink" }"""
        val library: String =
            """
            { "name": "Library", "data": {
              "components": { "c": { "name": "total", "path": "Cards", "mainInstanceId": "main" } },
              "pagesIndex": { "p": { "objects": {
                "$Root": { "shapes": ["main"] },
                "main": { "id": "main", "name": "total", "type": "frame", "layout": "flex", "shapes": ["amount"] },
                "amount": { "id": "amount", "name": "amount", "type": "text", $style, ${content(main, 14)} }
              } } }
            } }
            """
        val screens: String =
            """
            { "name": "Screens", "data": { "pagesIndex": { "p": { "objects": {
              "$Root": { "shapes": ["home", "phone"] },
              "phone": { "id": "phone", "name": "Home [narrow]", "type": "frame", "layout": "flex", "layoutFlexDir": "column" },
              "home": { "id": "home", "name": "Home [wide]", "type": "frame", "layout": "flex", "layoutFlexDir": "column", "shapes": ["copy"] },
              "copy": { "id": "copy", "name": "total", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "componentId": "c", "shapeRef": "main", "shapes": ["text"] },
              "text": {
                "id": "text", "name": "amount", "type": "text", "shapeRef": "amount",
                "touched": ["content-group", "text-content-attribute"], $style, ${content(align, size)}
              }
            } } } } }
            """
        return json(
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                libraryFile = library,
                image = { id -> id.encodeToByteArray() },
            )
        )
    }

    private fun JsonObject.amount(): JsonObject =
        objects("screens")
            .single { it.string("width") == "wide" }
            .child("root")!!
            .objects("children")
            .single()
            .objects("children")
            .single()

    @Test
    fun `a text aligned in a copy has its alignment besides its token 1`() {
        extracted("left").amount().strings("changed").shouldBeEmpty()
        val aligned: JsonObject = extracted("right").amount()
        aligned.string("textAlign").shouldBe("right")
        PenpotLayerStyles.changes(aligned, main = null)
            .shouldBe(mapOf(PenpotLayerStyle.Text to true))
        // As in its main, for a style that the list around it gives
        with(extracted("right", main = "right").amount()) {
            strings("changed").shouldBeEmpty()
            string("textAlign").shouldBe("right")
        }
        extracted("left", main = "right").amount().string("textAlign").shouldBe("left")
        // The size isn't the one of its token
        PenpotLayerStyles.changes(extracted("left", size = 18).amount(), main = null)
            .shouldBe(mapOf(PenpotLayerStyle.Text to false))
    }

    @Test
    fun `the alignment that a copy gives to a text is in the code 1`() {
        val json: JsonObject = extracted("right")
        val (name: String, api: PenpotComponentApi) =
            ScreenFixture.api(
                "Cards / total",
                ScreenFixture.parameter("amount", "String", PenpotParameterContent.Text("amount")),
                ScreenFixture.parameter(
                    name = "amountTextStyle",
                    type = "TextStyle?",
                    content = PenpotParameterContent.LayerStyle("amount", PenpotLayerStyle.Text),
                    hasDefault = true,
                    kind = PenpotComponentParameter.Kind.Style,
                ),
            )
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screensJson = json.toString(),
                    tokensJson = tokens,
                    apis = mapOf(name to api),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.map { it.message }.shouldBeEmpty()
        generated.mismatches.map { it.message }.shouldBeEmpty()
        generated.files
            .getValue("HomeScreen.kt")
            .shouldContain(
                "amountTextStyle = SampleTheme.type.body.copy(textAlign = TextAlign.End),"
            )
    }

    @Test
    fun `a component draws the alignment of its text unless a copy gives another style 1`() {
        fun code(styled: Set<PenpotStyledLayer>): String =
            PenpotComponentGenerator(
                    sources =
                        PenpotComponents.parse(
                            """
                            { "components": { "Cards / total": [{ "properties": {}, "root": {
                              "name": "total", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 60, "height": 20,
                              "children": [{
                                "name": "amount", "type": "text", "growType": "auto-width", "width": 60, "height": 20,
                                "textStyles": [{ "textAlign": "center" }],
                                "appliedTokens": { "typography": "type.body", "fill": "color.ink" }
                              }]
                            } }] } }
                            """
                        ),
                    tokens = PenpotTokens.parse(tokens),
                    config =
                        PenpotComponentsConfig(
                            packageName = "com.example.design",
                            themeName = "Sample",
                        ),
                    screenStyledLayers = styled,
                )
                .generate()
                .files
                .single { it.fileName == "Total.kt" }
                .content
        code(emptySet()).shouldContain("textAlign = TextAlign.Center)")
        code(setOf(PenpotStyledLayer("Cards / total", "amount", PenpotLayerStyle.Text)))
            .shouldContain(
                "(amountTextStyle ?: SampleTheme.type.body.copy(textAlign = TextAlign.Center))"
            )
    }

    private companion object {
        const val Root: String = "00000000-0000-0000-0000-000000000000"
    }
}
