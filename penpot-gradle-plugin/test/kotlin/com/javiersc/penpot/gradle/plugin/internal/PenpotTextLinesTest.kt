package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal class PenpotTextLinesTest {

    // region lines of a Penpot text

    @Test
    fun `the lines of a text are its height by the height of a line 1`() {
        fun lines(height: Number, more: String = ""): Int? =
            PenpotTextLines.of(
                json(
                    """{ "type": "text", "height": $height, $more "content": { "children": [
                    { "type": "paragraph", "fontSize": "14", "lineHeight": "1.5", "children": [{ "text": "Hi" }] }
                    ] } }"""
                )
            )
        lines(21).shouldBe(null)
        lines(21.6).shouldBe(null)
        lines(42).shouldBe(2)
        lines(62.4).shouldBe(3)
        // Its height is the one of its board
        lines(42, more = "\"layoutItemVSizing\": \"fill\",").shouldBe(null)
    }

    @Test
    fun `the line of a text of several sizes is the one of the largest 1`() {
        PenpotTextLines.of(
                json(
                    """{ "type": "text", "height": 48, "content": { "children": [{ "children": [
                    { "text": "", "fontSize": "80" },
                    { "text": "9", "fontSize": "40" },
                    { "text": "€", "fontSize": "20" }
                    ] }] } }"""
                )
            )
            .shouldBe(null)
        PenpotTextLines.of(json("""{ "type": "frame", "height": 48 }""")).shouldBe(null)
    }

    @Test
    fun `the texts of the copies of the screens are of the nearest copy 1`() {
        val screens =
            """
            { "screens": [{ "screen": "Home", "width": "narrow", "root": {
              "name": "Home [narrow]", "children": [
                { "name": "title", "type": "text", "lines": 2 },
                {
                  "name": "card", "copy": { "component": "Cards / card" }, "children": [
                    { "name": "title", "type": "text", "lines": 3 },
                    { "name": "caption", "type": "text" },
                    { "name": "hint", "type": "text", "lines": 2, "hidden": true },
                    {
                      "name": "terms",
                      "copy": { "component": "Inputs / check", "properties": { "checked": "yes" } },
                      "children": [{ "name": "label", "type": "text", "lines": 2 }]
                    }
                  ]
                }
              ]
            } }] }
            """
        PenpotTextLines.ofScreens(screens)
            .shouldContainExactly(
                PenpotWrappedText("Cards / card", emptyMap(), "title", 3, "Home [narrow]"),
                PenpotWrappedText(
                    "Inputs / check",
                    mapOf("checked" to "yes"),
                    "label",
                    2,
                    "Home [narrow]",
                ),
            )
    }

    // endregion

    // region texts of the components

    @Test
    fun `a text of auto width is one line without a copy that wraps it 1`() {
        val result: PenpotGeneratedComponents = generate(check("no") + check("yes"))
        result.violations.shouldBeEmpty()
        result.lineArguments().shouldContainExactly(mapOf("maxLines = 1," to 1, Ellipsis to 1))
    }

    @Test
    fun `a text of auto width wraps in every variant if a copy of one wraps it 1`() {
        val result: PenpotGeneratedComponents =
            generate(check("no") + check("yes"), wrapped("label", "checked" to "yes"))
        result.violations.shouldBeEmpty()
        result.lineArguments().shouldContainExactly(mapOf("maxLines = 1," to 0, Ellipsis to 0))
    }

    @Test
    fun `a text of auto width with line breaks in its main wraps 1`() {
        val result: PenpotGeneratedComponents =
            generate(component(text("label", height = 28, more = "\"lines\": 2,")))
        result.violations.shouldBeEmpty()
        result.lineArguments().shouldContainExactly(mapOf("maxLines = 1," to 0, Ellipsis to 0))
    }

    @Test
    fun `a variant of one line doesn't follow another one whose main wraps 1`() {
        val hint: String =
            text("label", growType = "auto-height", more = "\"layoutItemHSizing\": \"fill\",")
        val result: PenpotGeneratedComponents =
            generate(
                component(hint, "\"style\": \"hint\"") +
                    component(text("label"), "\"style\": \"overline\""),
                wrapped("label", "style" to "hint"),
            )
        result.violations.shouldBeEmpty()
        result.lineArguments().shouldContainExactly(mapOf("maxLines = 1," to 1, Ellipsis to 1))
    }

    @Test
    fun `the label of a row gives way and its value stays whole 1`() {
        val price: String = text("price", more = "\"value\": true,")
        val label: String = text("label")
        fun yielding(layers: String, vararg wrapped: PenpotWrappedText): List<String> {
            val result: PenpotGeneratedComponents = generate(component(layers), *wrapped)
            result.violations.shouldBeEmpty()
            return Regex("""text = (\w+),\s+modifier =\s+Modifier\s*\.weight\(1f, fill = false\)""")
                .findAll(result.code)
                .map { it.groupValues[1] }
                .toList()
        }
        yielding("$label, $price").shouldContainExactly("label")
        yielding("$label, $price", wrapped("label")).shouldContainExactly("label")
        yielding("$price, $label, ${text("hint")}").shouldContainExactly("label")
        // The last layer of a row already has the width that the others leave
        yielding("$price, $label").shouldBeEmpty()
        // The one that wraps in a copy, before the others
        yielding("$label, ${text("hint")}, $price", wrapped("hint")).shouldContainExactly("hint")
    }

    @Test
    fun `a row that hugs its layers has its own width when one gives way 1`() {
        val row: String = component(text("label") + ", " + text("price"))
        generate(row).code.shouldContain("width(IntrinsicSize.Max)")
        generate(component(text("label"))).code.shouldNotContain("IntrinsicSize")
    }

    @Test
    fun `a text as wide as its letters has the width of Penpot 1`() {
        val hugs: String = generate(component(text("label"))).code
        hugs.shouldContain(".designTextWidth()")
        hugs.shouldContain("private fun Modifier.designTextWidth(): Modifier")
        // The letters in whole units, and the one that Penpot leaves after them
        hugs.shouldContain("(ceil(text.width.toDp().value - 0.01f) + 1).dp.roundToPx()")
        val wraps: String =
            text("label", growType = "auto-height", more = "\"layoutItemHSizing\": \"fill\",")
        generate(component(wraps)).code.shouldNotContain("designTextWidth")
    }

    @Test
    fun `the letters of a text rest in a whole unit as in Penpot 1`() {
        val code: String = generate(component(text("label"))).code
        code.shouldContain(".designBaseline(")
        code.shouldContain("private fun Modifier.designBaseline(")
        code.shouldContain(".value.roundToInt().dp.roundToPx() - baseline")
    }

    @Test
    fun `the sides of a board give way before the text that it centers is cut 1`() {
        fun option(justify: String): String =
            component(
                text("label"),
                root =
                    "\"layoutItemVSizing\": \"auto\", \"layoutJustifyContent\": \"$justify\", " +
                        "\"layoutPadding\": { \"p2\": 16, \"p4\": 16 },",
                tokens = "\"p2\": \"space.md\", \"p4\": \"space.md\"",
            )
        val centered: String = generate(option("center")).code
        centered.shouldContain(".designPadding(")
        centered.shouldContain("private fun Modifier.designPadding(padding: PaddingValues)")
        generate(option("start")).code.shouldNotContain("designPadding")
    }

    @Test
    fun `a text that would take the width of a layer that fills it is a violation 1`() {
        val fills: String =
            text("price", growType = "auto-height", more = "\"layoutItemHSizing\": \"fill\",")
        val layers: String = text("label") + ", " + fills
        generate(component(layers)).violations.shouldBeEmpty()
        generate(component(layers), wrapped("label"))
            .violations
            .single()
            .message
            .shouldBe(
                "text `label` is cut to 1 line, and it has 2 in `Home [narrow]`: it would take " +
                    "the width of text `price` in the root board: make text `label` fill the " +
                    "width of its row in the main, with auto height"
            )
    }

    @Test
    fun `a text in a column before the next layer of its row wraps 1`() {
        fun column(sizing: String): String =
            """{
                "name": "texts", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "layoutItemHSizing": "$sizing", "layoutItemVSizing": "auto",
                "children": [${text("label")}, ${text("hint")}]
            }"""
        listOf("auto", "fill").forEach { sizing ->
            val result: PenpotGeneratedComponents =
                generate(component(column(sizing) + ", " + text("price")), wrapped("label"))
            result.violations.shouldBeEmpty()
            // The ones of `hint` and `price`
            result.lineArguments().shouldContainExactly(mapOf("maxLines = 1," to 2, Ellipsis to 2))
        }
    }

    @Test
    fun `a text in a row that scrolls is a violation 1`() {
        generate(component(text("label"), annotation = "@scroll: horizontal"), wrapped("label"))
            .violations
            .single()
            .message
            .shouldContain("the root board scrolls its layers, which gives it no width")
    }

    @Test
    fun `a board with the height of one line grows with its text 1`() {
        val board = "\"layoutItemVSizing\": \"fix\", \"height\": 20,"
        val button: String =
            component(text("label"), root = board, tokens = "\"height\": \"size.sm\"")
        listOf(generate(button), generate(button, wrapped("label"))).forEach { result ->
            result.violations.shouldBeEmpty()
            // A copy can give the root a smaller height
            result.code.shouldContain("defaultMinSize(minHeight = SampleTheme.size.sm)")
        }
        generate(button)
            .lineArguments()
            .shouldContainExactly(mapOf("maxLines = 1," to 1, Ellipsis to 1))
        generate(button, wrapped("label"))
            .lineArguments()
            .shouldContainExactly(mapOf("maxLines = 1," to 0, Ellipsis to 0))
    }

    @Test
    fun `a board inside another one has its token as its minimum height 1`() {
        fun board(children: String): String =
            """{
                "name": "body", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "fix", "height": 20,
                "appliedTokens": { "height": "size.sm" }, "children": [$children]
            }"""
        val texts: String = generate(component(board(text("label")))).code
        texts.shouldContain("heightIn(min = SampleTheme.size.sm)")
        // One without texts has nothing that grows
        val empty: String = generate(component(board("") + ", " + text("label"))).code
        empty.shouldContain(".height(SampleTheme.size.sm)")
        empty.shouldNotContain("heightIn")
    }

    @Test
    fun `a text cut with an ellipsis before the lines of a copy is a violation 1`() {
        val twoLines: String =
            component(
                text(
                    "label",
                    growType = "fixed",
                    height = 28.8,
                    more = "\"layoutItemHSizing\": \"fill\", \"lines\": 2,",
                )
            )
        generate(twoLines, wrapped("label", lines = 2)).violations.shouldBeEmpty()
        generate(twoLines, wrapped("label", lines = 3))
            .violations
            .single()
            .message
            .shouldContain("text `label` is cut to 2 lines, and it has 3 in `Home [narrow]`")
    }

    @Test
    fun `a copy smaller than its main has that height if its text fits at any font scale 1`() {
        val main: String =
            component(
                text("label"),
                root = "\"layoutItemVSizing\": \"fix\", \"height\": 40,",
                tokens = "\"height\": \"size.lg\"",
            )
        fun card(height: Int, token: String): String {
            val copy: String =
                """{
                    "name": "check", "type": "frame", "component": "$Component",
                    "layoutItemHSizing": "auto", "layoutItemVSizing": "fix",
                    "height": $height, "mainHeight": 40, "appliedTokens": { "height": "$token" }
                }"""
            val result: PenpotGeneratedComponents =
                generate(main, others = """, "Cards / card": [${component(copy).trim().drop(1)}]""")
            result.violations.shouldBeEmpty()
            return result.files.single { it.fileName == "Card.kt" }.content
        }
        // Twice a line of 14.4 is 28.8
        card(height = 30, token = "size.md").shouldContain(".height(SampleTheme.size.md)")
        card(height = 20, token = "size.sm").shouldContain("heightIn(min = SampleTheme.size.sm)")
    }

    // endregion

    // region the most lines of a text

    @Test
    fun `the lines mark of a main limits its text with an ellipsis 1`() {
        val marked: List<PenpotGeneratedComponents> =
            listOf(
                generate(component(text("label"), annotation = "@lines: 2")),
                generate(component(text("label"), annotation = "@lines: label = 2")),
                generate(component(text("label @lines: 2"))),
            )
        marked.forEach { result ->
            result.violations.shouldBeEmpty()
            result.code.shouldContain("text = label,")
            result.code.shouldContain("maxLines = 2,")
            result.lineArguments().getValue(Ellipsis).shouldBe(1)
        }
    }

    @Test
    fun `the lines of a text that a copy limits are a parameter 1`() {
        val result: PenpotGeneratedComponents =
            generate(
                component(text("label")),
                limited = listOf(PenpotLimitedText(Component, layer = null)),
            )
        result.violations.shouldBeEmpty()
        result.code.shouldContain("labelMaxLines: Int = 1,")
        result.code.shouldContain("maxLines = labelMaxLines,")
    }

    @Test
    fun `a lines mark without its text is a violation 1`() {
        fun violation(annotation: String, limited: List<PenpotLimitedText> = emptyList()): String =
            generate(
                    component(text("title") + ", " + text("hint"), annotation = annotation),
                    limited = limited,
                )
                .violations
                .single()
                .message
        violation("@lines: 2").shouldContain("it has several texts: say which one")
        violation("@lines: label = 2").shouldContain("there is no text `label`")
        violation("", listOf(PenpotLimitedText(Component, "label")))
            .shouldContain("a copy has `@lines: label = 2` in its name")
    }

    @Test
    fun `the copies of the screens say the texts that they limit 1`() {
        val screens =
            """
            { "screens": [{ "screen": "Home", "width": "narrow", "root": { "children": [
              { "copy": { "component": "Cards / card" }, "marks": ["@lines: title = 2"] },
              { "copy": { "component": "Inputs / check" }, "marks": ["@enter: next"] }
            ] } }] }
            """
        PenpotTextLines.limitedInScreens(screens)
            .shouldContainExactly(PenpotLimitedText("Cards / card", "title"))
    }

    @Test
    fun `three or more copies of a component in a row are equals 1`() {
        PenpotTextLines.areEquals(listOf("chip", "chip", "chip")).shouldBe(true)
        PenpotTextLines.areEquals(listOf("chip", "chip")).shouldBe(false)
        PenpotTextLines.areEquals(listOf("chip", "chip", "button")).shouldBe(false)
        // The texts of a row aren't copies
        PenpotTextLines.areEquals(listOf(null, null, null)).shouldBe(false)
    }

    @Test
    fun `a value has no fewer digits than letters 1`() {
        listOf("1.290 €", "18 / 30", "+12 %", "4h").all(PenpotTextLines::isValue).shouldBe(true)
        listOf("Total", "—", "", "Room 4", "8 Sep").any(PenpotTextLines::isValue).shouldBe(false)
    }

    // endregion

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private val PenpotGeneratedComponents.code: String
        get() = files.single { it.fileName == "Check.kt" }.content

    /** How many times the file of the component limits its texts to one line, with an ellipsis. */
    private fun PenpotGeneratedComponents.lineArguments(): Map<String, Int> {
        return listOf("maxLines = 1,", Ellipsis).associateWith { code.split(it).size - 1 }
    }

    private fun wrapped(
        layer: String,
        vararg properties: Pair<String, String>,
        lines: Int = 2,
    ): PenpotWrappedText =
        PenpotWrappedText(Component, properties.toMap(), layer, lines, "Home [narrow]")

    @Test
    fun `the decoration of a text is the one of its typography token 1`() {
        fun violations(decoration: String, token: String): List<String> =
            generate(
                    component(
                        text("label")
                            .replace("\"12\",", "\"12\", \"textDecoration\": \"$decoration\",")
                            .replace("type.body", token)
                    )
                )
                .violations
                .map { it.message }
        violations("line-through", "type.cancelled").shouldBeEmpty()
        violations("line-through", "type.struck").shouldBeEmpty()
        violations("none", "type.body").shouldBeEmpty()
        violations("line-through", "type.body")
            .shouldContainExactly(
                "text `label` has the text decoration `line-through`, which its typography token doesn't have: remove it, or apply a token with it"
            )
        violations("underline", "type.cancelled")
            .shouldContainExactly(
                "text `label` has the text decoration `underline`, which its typography token doesn't have: remove it, or apply a token with it"
            )
        violations("none", "type.cancelled")
            .shouldContainExactly(
                "text `label` has no text decoration, and its typography token has `line-through`: apply the token again, or another one"
            )
        // The style of the theme has it, and the component draws it
        generate(component(text("label").replace("type.body", "type.cancelled")))
            .files
            .joinToString { it.content }
            .shouldContain("SampleTheme.type.cancelled.copy(")
    }

    private fun check(checked: String): String =
        component(text("label"), "\"checked\": \"$checked\"")

    /** A variant of the component, a row with these [layers]. */
    private fun component(
        layers: String,
        properties: String = "",
        annotation: String = "",
        root: String = "\"layoutItemVSizing\": \"auto\",",
        tokens: String = "",
    ): String =
        """
        , {
          "annotation": "$annotation",
          "properties": { $properties },
          "root": {
            "name": "check", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
            "layoutItemHSizing": "auto", $root
            "appliedTokens": { $tokens },
            "children": [$layers]
          }
        }
        """

    private fun text(
        name: String,
        growType: String = "auto-width",
        height: Number = 14.4,
        more: String = "",
    ): String =
        """{
          "name": "$name", "type": "text", "growType": "$growType", "height": $height, $more
          "textStyles": [{ "fontSize": "12", "lineHeight": "1.2" }],
          "appliedTokens": { "fill": "color.ink", "typography": "type.body" }
        }"""

    private fun generate(
        variants: String,
        vararg wrapped: PenpotWrappedText,
        limited: List<PenpotLimitedText> = emptyList(),
        others: String = "",
    ): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """{ "components": { "$Component": [${variants.trim().removePrefix(",")}] $others } }"""
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
                screenWrappedTexts = wrapped.toList(),
                screenLimitedTexts = limited,
            )
            .generate()

    private companion object {
        const val Component: String = "Inputs / check"

        const val Ellipsis: String = "overflow = TextOverflow.Ellipsis,"

        const val Tokens: String =
            """
            {
              "base": {
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } },
                "size": {
                  "sm": { "${'$'}type": "sizing", "${'$'}value": "20" },
                  "md": { "${'$'}type": "sizing", "${'$'}value": "30" },
                  "lg": { "${'$'}type": "sizing", "${'$'}value": "40" }
                },
                "space": { "md": { "${'$'}type": "spacing", "${'$'}value": "16" } },
                "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2"
                } }, "cancelled": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2",
                  "textDecoration": "line-through"
                } }, "struck": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2",
                  "textDecoration": "strike-through"
                } } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
