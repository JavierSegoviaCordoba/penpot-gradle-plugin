package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.apis
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.buttonApis
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.generate
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.generateWith
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.tokens

/** The boards with layouts, days, menus and bars of [PenpotScreensGeneratorTest]. */
internal object ScreensLayoutFixture {

    /** The tokens of the layouts. */
    val layoutTokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
            "space": {
              "sm": { "${'$'}type": "spacing", "${'$'}value": "12" },
              "md": { "${'$'}type": "spacing", "${'$'}value": "16" }
            },
            "size": { "column": { "${'$'}type": "sizing", "${'$'}value": "256" } },
            "type": { "body": { "${'$'}type": "typography", "${'$'}value": { "fontSize": "14" } } },
            "radius": { "xl": { "${'$'}type": "borderRadius", "${'$'}value": "24" } },
            "color": { "surface": { "${'$'}type": "color", "${'$'}value": "#ffffff" } },
            "shadow": {
              "md": {
                "${'$'}type": "shadow",
                "${'$'}value": [{ "offsetX": "0", "offsetY": "4", "blur": "8", "spread": "0", "color": "#00000020" }]
              },
              "glass": {
                "${'$'}type": "shadow",
                "${'$'}value": [
                  { "offsetX": "0", "offsetY": "4", "blur": "8", "spread": "0", "color": "#00000020" },
                  { "offsetX": "0", "offsetY": "1", "blur": "2", "spread": "0", "color": "#00000020", "inset": true }
                ]
              }
            }
          }
        }
        """

    /**
     * The narrow and the wide boards of `Home`, whose root has [root] and the layers [children].
     */
    /** A day of a calendar whose `purpose` is sealed: events have a dot, a status its state. */
    val dayApis: Map<String, PenpotComponentApi> =
        mapOf(
            "Calendar / day" to
                PenpotComponentApi(
                    penpotName = "Calendar / day",
                    function = "Day",
                    typeParameters = emptyList(),
                    parameters =
                        listOf(
                            PenpotComponentParameter(
                                name = "purpose",
                                type = "DayPurpose",
                                kind = PenpotComponentParameter.Kind.Variant,
                                content = PenpotParameterContent.Variant("purpose"),
                                doc = "the `purpose` variant, with what only its variants have.",
                                hasDefault = false,
                            ),
                            PenpotComponentParameter(
                                name = "day",
                                type = "String",
                                kind = PenpotComponentParameter.Kind.Value,
                                content = PenpotParameterContent.Text("day"),
                                doc = "the text of `day`.",
                                hasDefault = false,
                            ),
                        ),
                    iconFunction = "SampleIcon",
                    itemIcons = emptyMap(),
                    variants = emptyMap(),
                    sealed =
                        mapOf(
                            "purpose" to
                                PenpotComponentSealed(
                                    type = "DayPurpose",
                                    values =
                                        mapOf(
                                            "events" to
                                                PenpotComponentSealedValue(
                                                    type = "DayPurpose.Events",
                                                    parameters =
                                                        listOf(
                                                            PenpotComponentParameter(
                                                                name = "dot",
                                                                type = "String",
                                                                kind =
                                                                    PenpotComponentParameter.Kind
                                                                        .Value,
                                                                content =
                                                                    PenpotParameterContent.Text(
                                                                        "dot"
                                                                    ),
                                                                doc = "the text of `dot`.",
                                                                hasDefault = false,
                                                            )
                                                        ),
                                                    variants = emptyMap(),
                                                ),
                                            "status" to
                                                PenpotComponentSealedValue(
                                                    type = "DayPurpose.Status",
                                                    parameters =
                                                        listOf(
                                                            PenpotComponentParameter(
                                                                name = "state",
                                                                type = "DayState",
                                                                kind =
                                                                    PenpotComponentParameter.Kind
                                                                        .Variant,
                                                                content =
                                                                    PenpotParameterContent.Variant(
                                                                        "state"
                                                                    ),
                                                                doc = "the `state` variant.",
                                                                hasDefault = false,
                                                            )
                                                        ),
                                                    variants =
                                                        mapOf(
                                                            "state" to
                                                                PenpotComponentVariant(
                                                                    enum = "DayState",
                                                                    entries =
                                                                        mapOf(
                                                                            "balanced" to
                                                                                "Balanced",
                                                                            "variance" to
                                                                                "Variance",
                                                                        ),
                                                                )
                                                        ),
                                                ),
                                            "holiday" to
                                                PenpotComponentSealedValue(
                                                    type = "DayPurpose.Holiday",
                                                    parameters = emptyList(),
                                                    variants = emptyMap(),
                                                ),
                                        ),
                                )
                        ),
                )
        )

    /** A copy of `Calendar / day` named [name], with its [properties] and its [texts]. */
    fun day(name: String, properties: String, vararg texts: Pair<String, String>): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": { "component": "Calendar / day", "group": "Calendar", "properties": { $properties } },
          "children": [${texts.joinToString { (layer, text) -> """{ "name": "$layer", "type": "text", "text": "$text" }""" }}]
        }
        """

    fun home(children: String, root: String = ""): Array<String> =
        arrayOf("narrow", "wide")
            .map { width ->
                """
                {
                  "screen": "Home", "width": "$width",
                  "root": {
                    "name": "Home [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    $root
                    "children": [$children]
                  }
                }
                """
            }
            .toTypedArray()

    /** A text with its tokens and [extra] properties. */
    fun text(name: String, extra: String = ""): String =
        """
        {
          "name": "$name", "type": "text", "text": "$name", "growType": "auto-width",
          $extra
          "appliedTokens": { "typography": "type.body", "fill": "color.surface" }
        }
        """

    /**
     * A copy of `Inputs / button` named `next`, 320 by 48 and fixed, in the row `actions`, whose
     * main is [main]: the screen keeps the size of the main of a copy, so only the main says it.
     */
    fun fixedCopy(
        main: String,
        handWritten: Set<String> = emptySet(),
    ): PenpotGeneratedScreens {
        val copy =
            """
            {
              "name": "actions", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "children": [{
                "name": "next", "type": "frame", "width": 320, "height": 48,
                "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
                "copy": { "component": "Inputs / button", "group": "Inputs", "mainWidth": 320, "mainHeight": 48 },
                "children": [{ "name": "label", "type": "text", "text": "Next" }]
              }]
            }
            """
        return PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${home(copy).joinToString()}], "components": { "Inputs / button": [$main] }, "images": {} }"""
                    ),
                tokensJson = layoutTokens,
                apis = buttonApis,
                packageName = "com.example.design",
                themeName = "Sample",
                handWritten = handWritten,
            )
            .generate()
    }

    /** A main of `Inputs / button`, 320 by 48, with [extra] properties. */
    fun buttonMain(extra: String): String =
        """
        {
          "name": "Inputs / button", "type": "frame", "layout": "flex", "width": 320, "height": 48,
          $extra
          "copy": { "component": "Inputs / button", "group": "Inputs" }
        }
        """

    /**
     * A row named `chips` with [extra] properties, as what it says, and [tokens] after the one of
     * its gap, whose layers are the texts `all`, `food` and `home`, 120 wide each.
     */
    fun chips(extra: String, tokens: String = "", children: String = chipTexts): String =
        """
        {
          "name": "chips", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
          "layoutItemVSizing": "auto", "layoutGap": { "columnGap": 12 },
          "appliedTokens": { "columnGap": "space.sm" $tokens },
          $extra
          "children": [$children]
        }
        """

    val chipTexts: String =
        listOf("all", "food", "home").joinToString { text(it, """"width": 120,""") }

    /** A bar of [height] pinned with [constraint] at [offsets] of the board. */
    fun bar(name: String, constraint: String, offsets: String): String =
        """
        {
          "name": "$name", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
          "absolute": true, "constraintsH": "leftright", "constraintsV": "$constraint",
          "layoutItemHSizing": "fix", "layoutItemVSizing": "auto",
          "offsets": $offsets,
          "children": [${text("$name label")}]
        }
        """

    /** A spacer as high as the bars pinned over the content, a copy that says it. */
    fun inset(name: String): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "fill",
          "copy": { "component": "System / bar-inset", ${says(PenpotFact.SystemBar(PenpotSystemBar.Pinned))} }
        }
        """

    /**
     * `Home`, whose wide board is a row of [menu] and `main`, with a header that doesn't scroll.
     */
    fun menuRow(
        menu: String,
        pinned: List<String> = emptyList(),
        end: List<String> = emptyList(),
    ): PenpotGeneratedScreens {
        val header: String = text("header", """"fixedScroll": true,""")
        val (narrow: String, _) = home(text("header") + "," + text("body"))
        val wide =
            """
            {
              "screen": "Home", "width": "wide",
              "root": {
                "name": "Home [wide]", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutAlignItems": "stretch", "layoutItemHSizing": "fix", "layoutItemVSizing": "auto",
                "width": 1440, "height": 1600,
                "children": [${(pinned + menu).joinToString()}, {
                  "name": "main", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                  "children": [${(listOf(header, text("body")) + end).joinToString()}]
                }]
              }
            }
            """
        return generateWith(layoutTokens, narrow, wide)
    }

    fun menu(says: PenpotFacts): String =
        """
        {
          "name": "menu", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "fill", ${says(says)},
          "children": [${text("entry")}]
        }
        """

    /**
     * A board without a flex layout, `hero`, whose layers [children] overlap: a picture under a
     * label and a badge.
     */
    fun hero(children: String): Array<String> =
        home(
            """
            {
              "name": "hero", "type": "frame", "layoutItemHSizing": "fill", "layoutItemVSizing": "fix",
              "width": 400, "height": 256, "appliedTokens": { "height": "size.column" },
              "children": [$children]
            }
            """
        )

    /** A text of a stacked board pinned as [constraints] say, at the distances [offsets]. */
    fun pinned(name: String, constraints: String, offsets: String): String =
        text(name, """$constraints "width": 80, "height": 20, "offsets": $offsets,""")

    val picture: String =
        """
        {
          "name": "picture", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
          "constraintsH": "leftright", "constraintsV": "topbottom", "width": 400, "height": 256,
          "offsets": { "top": 0, "left": 0, "bottom": 0, "right": 0 }
        }
        """

    /** `Home` and `Settings`, whose boards have a copy of `Bars / bar`, of [api], with [layers]. */
    fun bars(api: PenpotComponentApi, layers: String): PenpotGeneratedScreens {
        val bar =
            """
            {
              "name": "bar", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Bars / bar", "group": "Bars", "properties": { "type": "child" } },
              "children": [$layers]
            }
            """
        val root =
            """
            {
              "name": "bar", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Bars / bar", "group": "Bars", "properties": { "type": "root" } },
              "children": []
            }
            """
        val boards: List<String> =
            home(bar).toList() + home(root).map { it.replace("Home", "Settings") }
        return PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${boards.joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokens,
                apis = mapOf("Bars / bar" to api),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
    }

    fun barApi(
        parameters: List<PenpotComponentParameter>,
        sealed: Map<String, PenpotComponentSealed> = emptyMap(),
    ): PenpotComponentApi =
        PenpotComponentApi(
            penpotName = "Bars / bar",
            function = "Bar",
            typeParameters = emptyList(),
            parameters = parameters,
            iconFunction = "SampleIcon",
            itemIcons = emptyMap(),
            variants = emptyMap(),
            sealed = sealed,
        )
}
