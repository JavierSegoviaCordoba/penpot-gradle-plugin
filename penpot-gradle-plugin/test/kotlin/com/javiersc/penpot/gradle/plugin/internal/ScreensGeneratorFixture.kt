package com.javiersc.penpot.gradle.plugin.internal

/** The boards, tokens and components of [PenpotScreensGeneratorTest]. */
internal object ScreensGeneratorFixture {

    val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } }
          }
        }
        """

    /** A code input whose cells are copies of `Inputs / cell`, with a state and a digit. */
    val apis: Map<String, PenpotComponentApi> =
        mapOf(
            "Inputs / code" to
                PenpotComponentApi(
                    penpotName = "Inputs / code",
                    function = "Code",
                    typeParameters = emptyList(),
                    parameters =
                        listOf(
                            PenpotComponentParameter(
                                name = "value",
                                type = "String",
                                kind = PenpotComponentParameter.Kind.Value,
                                content = PenpotParameterContent.Code,
                                doc = "the characters of the code that are written.",
                                hasDefault = false,
                            ),
                            PenpotComponentParameter(
                                name = "cell",
                                type = "@Composable (state: CellState, digit: String) -> Unit",
                                kind = PenpotComponentParameter.Kind.Slot,
                                content =
                                    PenpotParameterContent.Cell(
                                        "Inputs / cell",
                                        takes = listOf("state", "digit"),
                                    ),
                                doc = "a cell, a copy of `Inputs / cell`, with its state.",
                                hasDefault = false,
                            ),
                        ),
                    iconFunction = "SampleIcon",
                    itemIcons = emptyMap(),
                    variants = emptyMap(),
                ),
            "Inputs / cell" to
                PenpotComponentApi(
                    penpotName = "Inputs / cell",
                    function = "Cell",
                    typeParameters = emptyList(),
                    parameters =
                        listOf(
                            PenpotComponentParameter(
                                name = "state",
                                type = "CellState",
                                kind = PenpotComponentParameter.Kind.Variant,
                                content = PenpotParameterContent.Variant("state"),
                                doc = "the `state` variant.",
                                hasDefault = false,
                            ),
                            PenpotComponentParameter(
                                name = "digit",
                                type = "String",
                                kind = PenpotComponentParameter.Kind.Value,
                                content = PenpotParameterContent.Text("digit"),
                                doc = "the text of `digit`.",
                                hasDefault = false,
                            ),
                        ),
                    iconFunction = "SampleIcon",
                    itemIcons = emptyMap(),
                    variants =
                        mapOf(
                            "state" to
                                PenpotComponentVariant(
                                    enum = "CellState",
                                    entries =
                                        mapOf(
                                            "filled" to "Filled",
                                            "active" to "Active",
                                            "empty" to "Empty",
                                        ),
                                )
                        ),
                ),
        )

    fun cell(state: String, digit: String): String =
        """
        {
          "name": "cell", "type": "frame",
          "copy": { "component": "Inputs / cell", "group": "Inputs", "properties": { "state": "$state" } },
          "children": [{ "name": "digit", "type": "text", "text": "$digit" }]
        }
        """

    /** A screen with a code whose design has two filled cells, the active one and empty ones. */
    val screens: String =
        """
        {
          "screens": [{
            "screen": "Verify", "width": "narrow",
            "root": {
              "name": "Verify [narrow]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "children": [{
                "name": "code", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "copy": { "component": "Inputs / code", "group": "Inputs" },
                "children": [{
                  "name": "cells", "type": "frame",
                  "children": [
                    ${cell("filled", "4")}, ${cell("filled", "8")}, ${cell("active", "|")},
                    ${cell("empty", " ")}, ${cell("empty", "")}
                  ]
                }]
              }]
            }
          }],
          "components": {},
          "images": {}
        }
        """

    /** A button with a label and a click. */
    val buttonApis: Map<String, PenpotComponentApi> =
        mapOf(
            "Inputs / button" to
                PenpotComponentApi(
                    penpotName = "Inputs / button",
                    function = "Button",
                    typeParameters = emptyList(),
                    parameters =
                        listOf(
                            PenpotComponentParameter(
                                name = "label",
                                type = "String",
                                kind = PenpotComponentParameter.Kind.Value,
                                content = PenpotParameterContent.Text("label"),
                                doc = "the text of `label`.",
                                hasDefault = false,
                            ),
                            PenpotComponentParameter(
                                name = "onClick",
                                type = "() -> Unit",
                                kind = PenpotComponentParameter.Kind.Click,
                                content = PenpotParameterContent.Callback,
                                doc = "called on a click.",
                                hasDefault = false,
                            ),
                        ),
                    iconFunction = "SampleIcon",
                    itemIcons = emptyMap(),
                    variants = emptyMap(),
                )
        )

    /**
     * A board of [screen] with a copy of `Inputs / button`, `next`, whose label has the
     * [interactions].
     */
    fun board(screen: String, width: String, label: String, interactions: String): String =
        """
        {
          "screen": "$screen", "width": "$width",
          "root": {
            "name": "$screen [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
            "children": [{
              "name": "next", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Inputs / button", "group": "Inputs" },
              "children": [{ "name": "label", "type": "text", "text": "$label", "interactions": [$interactions] }]
            }, {
              "name": "note", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto"
            }]
          }
        }
        """

    fun navigate(screen: String): String = """{ "action": "navigate", "screen": "$screen" }"""

    fun generate(vararg boards: String): PenpotGeneratedScreens = generateWith(tokens, *boards)

    fun generateWith(tokensJson: String, vararg boards: String): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${boards.joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokensJson,
                apis = buttonApis,
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()

    /** A copy of `Inputs / button` named [name], with the text [label]. */
    fun button(name: String, label: String, hidden: Boolean = false): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": { "component": "Inputs / button", "group": "Inputs" },
          "children": [{ "name": "label", "type": "text", "text": "$label", "hidden": $hidden }]
        }
        """

    fun click(name: String, content: PenpotParameterContent): PenpotComponentParameter =
        PenpotComponentParameter(
            name = name,
            type = "() -> Unit",
            kind = PenpotComponentParameter.Kind.Click,
            content = content,
            doc = ScreenFixture.Doc,
            hasDefault = false,
        )

    fun openOverlay(screen: String): String =
        """{ "action": "open-overlay", "screen": "$screen" }"""

    val closeOverlay: String = """{ "action": "close-overlay" }"""

    /** The panel [name] of [width], [root] of whose board has its size. */
    fun panel(name: String, width: String, root: String): String =
        board("$name (panel)", width, "Close", closeOverlay)
            .replaceFirst("\"type\": \"frame\",", "\"type\": \"frame\", $root")

    val panelWidth: String = """"appliedTokens": { "width": "size.column" },"""

    fun menu(name: String, size: String): String =
        board(name, "wide", "Newest", closeOverlay)
            .replaceFirst(""""type": "frame",""", """"type": "frame", $size""")

    val hugs: String = """"width": 240, "layoutItemHSizing": "auto", "layoutItemVSizing": "auto","""
}
