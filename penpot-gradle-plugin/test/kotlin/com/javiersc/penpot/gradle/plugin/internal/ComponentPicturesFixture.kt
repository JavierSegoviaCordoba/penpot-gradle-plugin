package com.javiersc.penpot.gradle.plugin.internal

/** The components with pictures of [PenpotComponentPicturesTest]. */
internal object ComponentPicturesFixture {

    /** A copy of an image with the raw drop shadow of its drawing, and its own corners. */
    fun glowing(glow: PenpotGlow, shadows: String = Shadows): String {
        val corners: List<String> = listOf("r1", "r2", "r3", "r4")
        val radius: String = corners.joinToString { "\"$it\": 6" }
        val tokens: String = corners.joinToString { "\"$it\": \"space.sm\"" }
        return picture("photo")
            .saying(PenpotFact.Glow(glow))
            .replaceFirst("{", "{ $radius, $shadows, \"appliedTokens\": { $tokens },")
    }

    /** This picture, whose name is `photo`, with what it says. */
    fun String.saying(vararg facts: PenpotFact): String =
        replace("\"name\": \"photo\"", "\"name\": \"photo\", ${says(*facts)}")

    /** The code without its spaces, nor the commas that the formatter adds. */
    fun String.collapsed(): String = replace(Regex("""\s+"""), "").replace(",)", ")")

    /** A copy of [image] that covers its board. */
    fun picture(name: String, image: String = "Images / place"): String =
        """
        {
          "name": "$name", "type": "frame", "component": "$image", "componentKind": "image",
          "proportionLock": ${name != "shine"}, "width": 64, "height": 64,
          "constraintsH": "leftright", "constraintsV": "topbottom",
          "layoutItemHSizing": "fill", "layoutItemVSizing": "fill"
        }
        """

    /** The blurred board with [picture], as the glow behind a photo, 6 lower than it. */
    fun glow(picture: String, height: Int = 64, blur: Int = 8): String =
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

    fun component(vararg children: String): String =
        component(name = "Cards / thumb", children = children.toList())

    /** A component of 64 with [children], and a variant for each one of the [others]. */
    fun component(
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

    fun generate(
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

    val PenpotGeneratedComponents.messages: List<String>
        get() = violations.map { it.toString() }

    fun PenpotGeneratedComponents.file(): String =
        files.single { it.fileName.endsWith("Thumb.kt") }.content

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
