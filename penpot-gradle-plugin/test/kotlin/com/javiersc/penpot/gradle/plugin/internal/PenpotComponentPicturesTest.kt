package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/**
 * The pictures of a component, their blurred copies, and the layers that are out of their board.
 */
internal class PenpotComponentPicturesTest {

    @Test
    fun `a picture and its blurred copy are one parameter 1`() {
        val thumb: String = generate(component(picture("photo"), glow(picture("shine")))).file()
        thumb.shouldContain("    photo: Painter,\n")
        thumb.shouldNotContain("shine")
        Regex("painter = photo,").findAll(thumb).count().shouldBe(2)
        // The blurred copy is cropped as its picture
        Regex("contentScale = ContentScale.Crop,").findAll(thumb).count().shouldBe(2)
    }

    @Test
    fun `an image with several sizes and one color is painted by the theme 1`() {
        fun drawing(size: String): String =
            """
            {
              "variants": [[{ "name": "size", "value": "$size" }]], "width": 64, "height": 64,
              "layers": [
                { "path": "M0 0H64V64H0Z", "root": true, "fill": { "color": "#ffffff", "token": "color.paper" } },
                { "path": "M8 8H56V56Z", "fill": { "color": "#1c2b33", "token": "color.ink" } }
              ]
            }
            """
        val thumb: String =
            generate(
                    component(picture("code", image = "Images / qr code")),
                    images = """"Images / qr code": [${drawing("small")}, ${drawing("large")}]""",
                )
                .file()
        thumb.shouldContain("colorFilter = ColorFilter.tint(SampleTheme.color.ink),")
        thumb.shouldContain(".background(color = SampleTheme.color.paper)")
    }

    @Test
    fun `a copy draws the opacity that only it has in its place 1`() {
        fun chip(more: String): String =
            """
            {
              "name": "next", "type": "frame", "component": "Cards / chip",
              "componentKind": "component", "width": 20, "height": 20,
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "constraintsH": "left", "constraintsV": "top" $more
            }
            """
        val chips: String = component(name = "Cards / chip", children = emptyList())
        val token = "\"appliedTokens\": { \"opacity\": \"opacity.disabled\" }"
        val faded: PenpotGeneratedComponents =
            generate(component(chip(""", "opacity": 0.38, $token""")), chips)
        faded.messages.shouldBeEmpty()
        faded.file().shouldContain(".alpha(SampleTheme.opacity.disabled)")
        generate(component(chip("")), chips).file().shouldNotContain("alpha(")
        generate(component(chip(""", "opacity": 0.38""")), chips)
            .messages
            .single()
            .shouldContain("the opacity 0.38 has no token: apply an opacity token to it")
        // Its component draws the ones of its main and of its layers
        generate(component(chip(""", "opacity": 1, "mainEffects": "the opacity"""")), chips)
            .messages
            .single()
            .shouldContain("changes the opacity of `Cards / chip`, which draws it")
        generate(component(chip(""", "layerEffects": ["the blur of `glow`"]""")), chips)
            .messages
            .single()
            .shouldContain("changes the blur of `glow` in `Cards / chip`, which draws it")
        // The one of a picture too
        val pale: String = picture("photo").replaceFirst("{", "{ \"opacity\": 0.38, $token,")
        generate(component(pale)).file().shouldContain(".alpha(SampleTheme.opacity.disabled)")
    }

    @Test
    fun `a blurred picture that copies none of the others keeps its parameter 1`() {
        val other: String =
            generate(component(picture("photo"), glow(picture("shine", image = "Images / map"))))
                .file()
        other.shouldContain("    photo: Painter,\n")
        other.shouldContain("    shine: Painter,\n")
        // Which one of the two it copies isn't known
        val several: String =
            generate(component(picture("photo"), picture("map"), glow(picture("shine")))).file()
        listOf("photo", "map", "shine").forEach { several.shouldContain("    $it: Painter,\n") }
    }

    @Test
    fun `a layer out of its board by its own padding is larger than it 1`() {
        val thumb: String =
            generate(component(picture("photo"), glow(picture("shine"), height = 70))).file()
        thumb.shouldContain(".outset(bottom = SampleTheme.space.sm)")
        thumb.shouldContain(".padding(top = SampleTheme.space.sm)")
        thumb.shouldContain("private fun Modifier.outset(")
        val generated: PenpotGeneratedComponents =
            generate(component(picture("photo"), glow(picture("shine"), height = 74)))
        generated.messages
            .single()
            .shouldContain(
                "is 10 outside the bottom of the root board: move it to the edge, or make it stick " +
                    "out as much as one of its paddings with a token, which is 6"
            )
        // The distance of any other padding of the layer is good too
        val inset: String =
            glow(picture("shine"), height = 70)
                .replace(
                    "\"p1\": 6, \"p2\": 0, \"p3\": 0, \"p4\": 0",
                    "\"p1\": 0, \"p2\": 6, \"p3\": 0, \"p4\": 6",
                )
                .replace("\"p1\": \"space.sm\"", "\"p2\": \"space.sm\", \"p4\": \"space.sm\"")
        generate(component(picture("photo"), inset))
            .file()
            .shouldContain(".outset(bottom = SampleTheme.space.sm)")
    }

    @Test
    fun `a band out of both sides of a row by its own padding is wider than it 1`() {
        fun band(padding: Int): String =
            """
            {
              "name": "band", "type": "frame", "width": 76, "height": 64, "x": -6, "y": 0,
              "layoutItemAbsolute": true,
              "constraintsH": "leftright", "constraintsV": "topbottom",
              "layout": "flex", "layoutFlexDir": "column",
              "layoutPadding": { "p1": 0, "p2": $padding, "p3": 0, "p4": $padding },
              "appliedTokens": { "p2": "space.sm", "p4": "space.sm" }
            }
            """
        fun row(padding: Int): String =
            component(band(padding), picture("photo"))
                .replaceFirst("\"name\": \"root\",", "\"name\": \"root\", \"layout\": \"flex\",")
        val generated: PenpotGeneratedComponents = generate(row(padding = 6))
        generated.messages.shouldBeEmpty()
        generated
            .file()
            .shouldContain(".outset(start = SampleTheme.space.sm, end = SampleTheme.space.sm)")
        generate(row(padding = 4))
            .messages
            .single()
            .shouldContain("is 6 outside the left and 6 outside the right of the root board")
    }

    @Test
    fun `a copy hidden in the main is an optional slot 1`() {
        fun badge(hidden: Boolean): String =
            """
            {
              "name": "badge", "type": "frame", "component": "Cards / badge", "hidden": $hidden,
              "touched": ["name-group", "visibility-group"], "width": 20, "height": 20,
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto"
            }
            """
        val badges: String = component(name = "Cards / badge", children = emptyList())
        val hidden: PenpotGeneratedComponents =
            generate(component(picture("photo"), badge(hidden = true)), badges)
        hidden.messages.shouldBeEmpty()
        hidden.file().shouldContain("    badge: (@Composable () -> Unit)? = null,\n")
        // A variant that hides what another one draws doesn't have it
        val variants: String =
            component(
                name = "Cards / thumb",
                children = listOf(picture("photo"), badge(hidden = false)),
                others = listOf(listOf(picture("photo"), badge(hidden = true))),
            )
        val generated: PenpotGeneratedComponents = generate(variants, badges)
        generated.messages.shouldBeEmpty()
        generated.file().shouldContain("public val badge: @Composable () -> Unit,\n")
        generated.file().shouldContain("public data object Kind1 : ThumbKind\n")
    }

    @Test
    fun `the slot of a copy takes the colors that only some variants override 1`() {
        fun status(color: String?): String =
            """
            {
              "name": "status", "type": "frame", "component": "Cards / chip",
              "componentKind": "component", "width": 20, "height": 20,
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              ${
                if (color == null) ""
                else """"touched": ["fill-group"], "overrides": {
                    "fills": [{ "color": "#ffffff", "opacity": 1 }],
                    "appliedTokens": { "fill": "$color" }
                },"""
            }
              "constraintsH": "left", "constraintsV": "top"
            }
            """
        val chip: String =
            component(name = "Cards / chip", children = emptyList())
                .replace(
                    "\"height\": \"size.md\" }",
                    "\"height\": \"size.md\", \"fill\": \"color.ink\" }, " +
                        "\"fills\": [{ \"color\": \"#1c2b33\", \"opacity\": 1 }]",
                )
        val generated: PenpotGeneratedComponents =
            generate(
                component(
                    name = "Cards / thumb",
                    children = listOf(status(color = null)),
                    others = listOf(listOf(status(color = "color.paper"))),
                ),
                chip,
            )
        generated.messages.shouldBeEmpty()
        with(generated.file()) {
            shouldContain("    status: @Composable (containerColor: Color) -> Unit,\n")
            shouldContain("ThumbKind.Kind0 -> Color.Unspecified")
            shouldContain("ThumbKind.Kind1 -> SampleTheme.color.paper")
        }
    }

    @Test
    fun `the variants with the same layers share a call and the others have their own 1`() {
        val generated: PenpotGeneratedComponents =
            generate(
                component(
                    name = "Cards / thumb",
                    children = listOf(picture("photo"), glow(picture("shine"), height = 70)),
                    others =
                        listOf(
                            listOf(picture("photo")),
                            listOf(picture("photo"), glow(picture("shine"), height = 70, blur = 4)),
                        ),
                )
            )
        generated.messages.shouldBeEmpty()
        with(generated.file()) {
            shouldContain("ThumbKind.Kind0, ThumbKind.Kind2 -> Box(")
            shouldContain("ThumbKind.Kind1 -> ")
            shouldContain("when (kind) { ThumbKind.Kind0 -> LayerBlur8; else -> LayerBlur4 }")
        }
    }

    @Test
    fun `each variant of a very long component is in its own function 1`() {
        fun pictures(count: Int): List<String> =
            (1..count).map {
                picture("photo $it", image = "Images / place $it")
            }
        fun file(count: Int): String =
            generate(
                    component(
                        name = "Cards / thumb",
                        children = pictures(count),
                        others = listOf(pictures(count - 1)),
                    )
                )
                .file()
        file(count = 2).shouldNotContain("fun Variant()")
        with(file(count = 90)) {
            shouldContain(
                "ThumbKind.Kind1 -> {\n            @Composable\n            fun Variant() {\n"
            )
            shouldContain("            }\n            Variant()\n        }\n")
        }
    }

    @Test
    fun `stretched layers that already fill their board are drawn 1`() {
        fun column(sizing: String): String =
            """
            {
              "name": "lines", "type": "frame", "width": 64, "height": 64,
              "constraintsH": "leftright", "constraintsV": "topbottom",
              "layout": "flex", "layoutFlexDir": "column", "layoutAlignItems": "stretch",
              "children": [{
                "name": "line", "type": "rect", "width": 64, "height": 20,
                "layoutItemHSizing": "$sizing", "layoutItemVSizing": "fix",
                "appliedTokens": { "width": "size.sm", "height": "size.sm" }
              }]
            }
            """
        generate(component(column("fill"))).messages.shouldBeEmpty()
        generate(component(column("fix")))
            .messages
            .single()
            .shouldContain("align items `stretch` is not supported")
    }

    @Test
    fun `the glow of a picture is drawn with the picture that the component takes 1`() {
        val thumb: PenpotGeneratedComponents =
            generate(component(glowing("photo @glow: reflection")))
        thumb.messages.shouldBeEmpty()
        val code: String = thumb.file()
        code.shouldContain("    photo: Painter,\n")
        val glow: String =
            code.substringAfter(".imageGlow(").substringBefore("crops = true").collapsed()
        glow.shouldBe(
            """
            image = photo,
            shape = RoundedCornerShape(SampleTheme.space.sm),
            shadows = listOf(
                Shadow(
                    radius = 28.dp,
                    color = Color(0xFFB3402A),
                    offset = DpOffset(0.dp, 16.dp),
                    alpha = 0.6f
                )
            ),
            reflects = true,
            """
                .collapsed()
        )
        // The color of the design is only drawn to compare with the image of Penpot
        code.shouldContain("val design: Color? = LocalSampleDesignGlow.current\n")
        thumb.files.map { it.fileName }.shouldContain("SampleDesignGlow.kt")
        code.shouldContain("private fun Modifier.imageGlow(")
        code.shouldContain("private fun rememberImageColor(")
        val color: String = generate(component(glowing("photo @glow: color"))).file()
        color.collapsed().shouldContain("reflects=false,")
    }

    @Test
    fun `the glow of the photo of a layer and of the picture of a board 1`() {
        val photo =
            """
            {
              "name": "photo @glow: reflection", "type": "rect", "width": 64, "height": 64,
              "x": 0, "y": 0, "constraintsH": "leftright", "constraintsV": "topbottom",
              "fills": [{ "image": true }], $Shadows
            }
            """
        val ofPhoto: PenpotGeneratedComponents = generate(component(photo))
        ofPhoto.messages.shouldBeEmpty()
        ofPhoto.file().collapsed().shouldContain("imageGlow(image=photo,")
        val cover =
            """
            {
              "name": "cover @glow: color", "type": "frame", "width": 64, "height": 64,
              "x": 0, "y": 0, "constraintsH": "leftright", "constraintsV": "topbottom",
              $Shadows, "children": [${picture("photo")}]
            }
            """
        val ofBoard: PenpotGeneratedComponents = generate(component(cover))
        ofBoard.messages.shouldBeEmpty()
        ofBoard.file().collapsed().shouldContain("imageGlow(image=photo,")
        Regex("    photo: Painter,\n").findAll(ofBoard.file()).count().shouldBe(1)
    }

    @Test
    fun `a glow without a picture, a shadow or a value says what to do 1`() {
        fun message(name: String, shadows: String = Shadows): String =
            generate(component(glowing(name, shadows))).messages.single()
        message("photo @glow").shouldContain("write `@glow: reflection` or `@glow: color`")
        message("photo @glow: sun").shouldContain("write `@glow: reflection` or `@glow: color`")
        message("photo @glow: color", shadows = """"opacity": 1""")
            .shouldContain("is `@glow: color`, and it has no drop shadow, which gives the glow")
        val empty =
            """
            {
              "name": "cover @glow: color", "type": "frame", "width": 64, "height": 64,
              "x": 0, "y": 0, "constraintsH": "leftright", "constraintsV": "topbottom", $Shadows
            }
            """
        generate(component(picture("photo"), empty))
            .messages
            .single()
            .shouldContain("it has no picture: write the mark in the name of the picture")
    }

    /** A copy of an image with the raw drop shadow of its drawing, and its own corners. */
    private fun glowing(name: String, shadows: String = Shadows): String {
        val corners: List<String> = listOf("r1", "r2", "r3", "r4")
        val radius: String = corners.joinToString { "\"$it\": 6" }
        val tokens: String = corners.joinToString { "\"$it\": \"space.sm\"" }
        return picture("photo")
            .replace("\"name\": \"photo\"", "\"name\": \"$name\"")
            .replaceFirst("{", "{ $radius, $shadows, \"appliedTokens\": { $tokens },")
    }

    /** The code without its spaces, nor the commas that the formatter adds. */
    private fun String.collapsed(): String = replace(Regex("""\s+"""), "").replace(",)", ")")

    /** A copy of [image] that covers its board. */
    private fun picture(name: String, image: String = "Images / place"): String =
        """
        {
          "name": "$name", "type": "frame", "component": "$image", "componentKind": "image",
          "proportionLock": ${name != "shine"}, "width": 64, "height": 64,
          "constraintsH": "leftright", "constraintsV": "topbottom",
          "layoutItemHSizing": "fill", "layoutItemVSizing": "fill"
        }
        """

    /** The blurred board with [picture], as the glow behind a photo, 6 lower than it. */
    private fun glow(picture: String, height: Int = 64, blur: Int = 8): String =
        """
        {
          "name": "glow", "type": "frame", "width": 64, "height": $height, "x": 0, "y": 0,
          "constraintsH": "leftright", "constraintsV": "topbottom",
          "blur": { "type": "layer-blur", "value": $blur },
          "layout": "flex", "layoutFlexDir": "column",
          "layoutPadding": { "p1": 6, "p2": 0, "p3": 0, "p4": 0 },
          "appliedTokens": { "p1": "space.sm" },
          "children": [$picture]
        }
        """

    private fun component(vararg children: String): String =
        component(name = "Cards / thumb", children = children.toList())

    /** A component of 64 with [children], and a variant for each one of the [others]. */
    private fun component(
        name: String,
        children: List<String>,
        others: List<List<String>> = emptyList(),
    ): String {
        val variants: List<String> =
            (listOf(children) + others).mapIndexed { index, layers ->
                val properties: String = if (others.isEmpty()) "" else "\"kind\": \"kind $index\""
                """
                {
                  "properties": { $properties },
                  "root": {
                    "name": "root", "type": "frame", "width": 64, "height": 64,
                    "appliedTokens": { "width": "size.md", "height": "size.md" },
                    "children": [${layers.joinToString()}]
                  }
                }
                """
            }
        return "\"$name\": [${variants.joinToString()}]"
    }

    private fun generate(
        vararg components: String,
        images: String = "",
    ): PenpotGeneratedComponents {
        val json = """{ "components": { ${components.joinToString()} }, "images": { $images } }"""
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                drawings = PenpotComponents.parseDrawings(json),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
    }

    private val PenpotGeneratedComponents.messages: List<String>
        get() = violations.map { it.toString() }

    private fun PenpotGeneratedComponents.file(): String =
        files.single { it.fileName.endsWith("Thumb.kt") }.content

    private companion object {
        /** A raw drop shadow, as the one of a drawing in one of its colors. */
        const val Shadows: String =
            """
            "shadows": [
              {
                "style": "drop-shadow", "offsetX": 0, "offsetY": 16, "blur": 28, "spread": 0,
                "color": "#b3402a", "opacity": 0.6
              }
            ]
            """

        const val Tokens: String =
            """
            {
              "base": {
                "size": {
                  "sm": { "${'$'}type": "sizing", "${'$'}value": "20" },
                  "md": { "${'$'}type": "sizing", "${'$'}value": "64" }
                },
                "color": {
                  "ink": { "${'$'}type": "color", "${'$'}value": "#1c2b33" },
                  "paper": { "${'$'}type": "color", "${'$'}value": "#ffffff" }
                },
                "opacity": {
                  "disabled": { "${'$'}type": "opacity", "${'$'}value": "0.38" }
                },
                "space": { "sm": { "${'$'}type": "spacing", "${'$'}value": "6" } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
