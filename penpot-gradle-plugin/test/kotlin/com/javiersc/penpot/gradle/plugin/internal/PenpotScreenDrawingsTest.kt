package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/**
 * What a screen draws itself, out of the components: icons, images and the strokes of its boards.
 */
internal class PenpotScreenDrawingsTest {

    private val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
            "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "40" } },
            "radius": { "lg": { "${'$'}type": "borderRadius", "${'$'}value": "16" } },
            "border": { "thin": { "${'$'}type": "borderWidth", "${'$'}value": "1" } },
            "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } }
          }
        }
        """

    private fun generate(vararg layers: String): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${ScreenFixture.screens("Home", *layers)}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokens,
                apis = emptyMap(),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()

    private fun PenpotGeneratedScreens.faults(): List<String> =
        (drawingViolations + mismatches).map { it.message }.distinct()

    private fun PenpotGeneratedScreens.home(): String = files.getValue("HomeScreen.kt")

    /**
     * The icon `next` of a component of 24, drawn at [size] with a line that has [strokeTokens].
     */
    private fun icon(size: Int, vararg strokeTokens: Pair<String, String>): String {
        val tokens: String = strokeTokens.joinToString { (key, token) -> "\"$key\": \"$token\"" }
        return """
        {
          "name": "next", "type": "frame", "width": $size, "height": $size,
          "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
          "appliedTokens": { "width": "size.md", "height": "size.md" },
          "copy": {
            "component": "Icons / icon", "group": "Icons", "properties": { "name": "arrow-right" },
            "mainWidth": 24, "mainHeight": 24
          },
          "children": [
            { "name": "line", "type": "path", "strokes": 1, "appliedTokens": { $tokens } }
          ]
        }
        """
    }

    private val color: Pair<String, String> = "strokeColor" to "color.ink"

    @Test
    fun `an icon straight in a screen is drawn as the ones of the components 1`() {
        val generated: PenpotGeneratedScreens =
            generate(icon(size = 40, color, "strokeWidthTop" to "border.thin"))
        generated.faults().shouldBeEmpty()
        generated
            .home()
            .shouldContain(
                """
                |SampleIcon(
                |            imageVector = SampleTheme.icon.arrowRight,
                |            tint = SampleTheme.color.ink,
                |            modifier = Modifier
                |                .width(SampleTheme.size.md)
                |                .height(SampleTheme.size.md),
                |            stroke = SampleTheme.border.thin,
                |        )
                """
                    .trimMargin()
            )
    }

    @Test
    fun `an icon without the tokens of its drawing is a fault 1`() {
        generate(icon(size = 24))
            .faults()
            .single()
            .shouldBe(
                "the color of the icon `next` has no token: apply a color token to its drawing"
            )
        // At the size of its component, its stroke is the one of the drawing
        generate(icon(size = 24, color)).faults().shouldBeEmpty()
        generate(icon(size = 40, color))
            .faults()
            .single()
            .shouldContain("the width of its stroke has no token: apply one border token")
    }

    @Test
    fun `an image straight in a screen is an image with its corners 1`() {
        val code: String =
            """
            {
              "name": "map", "type": "frame", "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
              "copy": { "component": "Images / map", "group": "Images", "properties": {} }
            }
            """
        val generated: PenpotGeneratedScreens = generate(code)
        generated.faults().shouldBeEmpty()
        generated
            .home()
            .shouldContain(
                """
                |Image(
                |            painter = SampleTheme.image.map,
                |            contentDescription = null,
                |            modifier = Modifier
                |                .fillMaxWidth(),
                |        )
                """
                    .trimMargin()
            )
    }

    @Test
    fun `the border of an image of another size than its main goes round its own corners 1`() {
        fun map(width: Int): String =
            """
            {
              "name": "map", "type": "frame", "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
              "width": $width, "height": $width, "strokes": 1, "strokeWidth": 1,
              "r1": 16, "r2": 16, "r3": 16, "r4": 16,
              "copy": {
                "component": "Images / map", "group": "Images", "properties": {},
                "mainWidth": 40, "mainHeight": 40
              },
              "appliedTokens": {
                "width": "size.md", "height": "size.md", "strokeColor": "color.ink",
                "strokeWidth": "border.thin", "r1": "radius.lg", "r2": "radius.lg",
                "r3": "radius.lg", "r4": "radius.lg"
              }
            }
            """
        val shape = "RoundedCornerShape(size = SampleTheme.radius.lg)"
        val border =
            "border(width = SampleTheme.border.thin, color = SampleTheme.color.ink, shape = $shape)"
        val scaled: PenpotGeneratedScreens = generate(map(width = 20))
        scaled.faults().shouldBeEmpty()
        scaled.home().replace(Regex("\\s+"), "").run {
            shouldContain(".clip($shape).$border".replace(" ", ""))
        }
        // At its own size, the stroke is already in the drawing
        generate(map(width = 40)).home().shouldNotContain("border(")
    }

    /** A board with a stroke, with the other properties of its JSON, [more]. */
    private fun board(tokens: String, more: String = ""): String =
        """
        {
          "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
          "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "strokes": 1, $more
          "appliedTokens": { "strokeColor": "color.ink", $tokens }
        }
        """

    @Test
    fun `the stroke of a board is its border 1`() {
        val generated: PenpotGeneratedScreens = generate(board(""""strokeWidth": "border.thin""""))
        generated.faults().shouldBeEmpty()
        generated
            .home()
            .shouldContain("border(width = SampleTheme.border.thin, color = SampleTheme.color.ink)")
        generate(board(""""strokeWidth": "border.thin"""", """"strokeKind": "outer","""))
            .faults()
            .single()
            .shouldContain("draws one solid stroke, inside it")
        generate(board(""""fill": "color.ink""""))
            .faults()
            .single()
            .shouldContain("`card`: the width of its stroke has no token")
    }

    @Test
    fun `the stroke of some sides of a board is drawn at them 1`() {
        val sides =
            """"strokeSides": { "strokeWidthLeft": 1, "strokeWidthTop": 0, "strokeWidthRight": 0, "strokeWidthBottom": 1 },"""
        val both = """"strokeWidthLeft": "border.thin", "strokeWidthBottom": "border.thin""""
        val generated: PenpotGeneratedScreens = generate(board(both, sides))
        generated.faults().shouldBeEmpty()
        generated
            .home()
            .shouldContain(
                "penpotScreenSideBorder(color = SampleTheme.color.ink, start = SampleTheme.border.thin, bottom = SampleTheme.border.thin)"
            )
        generated.files
            .getValue("PenpotScreenSideBorder.kt")
            .shouldContain("internal fun Modifier.penpotScreenSideBorder(")
        generate(board(""""strokeWidthLeft": "border.thin"""", sides))
            .faults()
            .single()
            .shouldContain("`card`: the width of its stroke at the bottom has no token")
        generate(board(both, "$sides \"r1\": 8,"))
            .faults()
            .last()
            .shouldContain("in square corners")
    }

    @Test
    fun `stretched layers that already fill their board are drawn 1`() {
        fun list(sizing: String): String =
            """
            {
              "name": "list", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "layoutAlignItems": "stretch",
              "children": [{
                "name": "row", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "$sizing", "layoutItemVSizing": "auto"
              }]
            }
            """
        generate(list("fill")).faults().shouldBeEmpty()
        generate(list("auto")).faults().single().shouldContain("aligns its layers as `stretch`")
    }

    @Test
    fun `a link of a copy in a slot that its component does not click is a click of the screen 1`() {
        val row: Pair<String, PenpotComponentApi> =
            ScreenFixture.api(
                "Cards / row",
                ScreenFixture.parameter(
                    name = "more",
                    type = "@Composable (onClick: (() -> Unit)?) -> Unit",
                    content = PenpotParameterContent.Slot("more", takes = listOf("onClick")),
                    kind = PenpotComponentParameter.Kind.Slot,
                ),
            )
        val button: Pair<String, PenpotComponentApi> =
            ScreenFixture.api(
                "Buttons / button",
                ScreenFixture.parameter(
                    name = "onClick",
                    type = "(() -> Unit)?",
                    content = PenpotParameterContent.Callback,
                    kind = PenpotComponentParameter.Kind.Click,
                ),
            )
        fun home(link: String): String =
            ScreenFixture.screens(
                "Home",
                ScreenFixture.copy(
                    "trip",
                    "Cards / row",
                    ScreenFixture.copy("more", "Buttons / button", more = link),
                ),
            )
        val menu: String = ScreenFixture.screens("Menu", ScreenFixture.row("title"))
        with(ScreenFixture.generate("${home(ScreenFixture.link("Menu"))}, $menu", row, button)) {
            faults().shouldBeEmpty()
            home().shouldContain("more = { _ ->")
            home().shouldContain("onClick = onMoreClick")
        }
        // Without a link, the click is the one that the component gives
        ScreenFixture.generate("${home("")}, $menu", row, button)
            .home()
            .shouldContain("onClick = onClick")
    }

    @Test
    fun `a stroke of some sides of a component is drawn at them 1`() {
        fun code(tokens: String): PenpotGeneratedComponents =
            PenpotComponentGenerator(
                    sources =
                        PenpotComponents.parse(
                            """
                            { "components": { "Cards / panel": [{ "properties": {}, "root": {
                              "name": "panel", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 60, "height": 20,
                              "strokes": [{
                                "color": "#1c2b33", "width": 0, "alignment": "inner", "style": "solid",
                                "sides": { "strokeWidthLeft": 1, "strokeWidthTop": 0, "strokeWidthRight": 0, "strokeWidthBottom": 0 }
                              }],
                              "appliedTokens": { "strokeColor": "color.ink" $tokens }
                            } }] } }
                            """
                        ),
                    tokens = PenpotTokens.parse(this.tokens),
                    config =
                        PenpotComponentsConfig(
                            packageName = "com.example.design",
                            themeName = "Sample",
                        ),
                )
                .generate()
        val panel: PenpotGeneratedComponents = code(""", "strokeWidthLeft": "border.thin"""")
        panel.drawingViolations.map { it.message }.shouldBeEmpty()
        val file: String = panel.files.single { it.fileName == "Panel.kt" }.content
        file.shouldContain(
            "sideBorder(color = SampleTheme.color.ink, start = SampleTheme.border.thin)"
        )
        file.shouldContain("private fun Modifier.sideBorder(")
        code("")
            .drawingViolations
            .single()
            .message
            .shouldContain("the stroke width 1 at its start has no token")
    }
}
