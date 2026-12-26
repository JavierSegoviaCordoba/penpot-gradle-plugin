package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The copies of a design with only what they change of their components, made whole again. */
internal class PenpotCopyDifferencesTest {

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private fun icon(name: String): String =
        """
        {
          "name": "icon", "type": "frame", "constraintsH": "left", "constraintsV": "top",
          "copy": { "component": "Icons / icon", "properties": { "name": "$name" }, "mainWidth": 24 },
          "children": [{ "name": "glyph", "type": "path", "appliedTokens": { "stroke": "color.$name" } }]
        }
        """

    private fun button(
        icon: String = icon("plus"),
        text: String = "Label",
        more: String = "",
    ): String =
        """
        {
          "name": "button", "type": "frame", "layout": "flex", "height": 48,
          "constraintsH": "left", "constraintsV": "top",
          "copy": { "component": "Inputs / button", "properties": {}, "mainHeight": 48 },
          "children": [
            $icon,
            { "name": "cell", "type": "rect" },
            { "name": "cell", "type": "rect", "hidden": true },
            { "name": "label", "type": "text", "text": "$text", "appliedTokens": { "fill": "color.ink" } }$more
          ]
        }
        """

    private val mains: Map<String, List<JsonObject>> =
        mapOf(
            "Icons / icon" to listOf(json(icon("plus")), json(icon("minus"))),
            "Inputs / button" to listOf(json(button())),
        )

    private val differences = PenpotCopyDifferences(PenpotComponentFiles.finder(mains))

    private val button = """"copy": "Inputs / button", "variant": {}"""

    /** Checks that what the design has of a copy, [stored], is whole again as [layer]. */
    private fun check(layer: String, stored: String) {
        differences.restore(json(stored)).shouldBe(json(layer))
    }

    @Test
    fun `a copy that changes nothing is only its component 1`() {
        check(button(), "{ $button }")
        check(icon("minus"), """{ "copy": "Icons / icon", "variant": { "name": "minus" } }""")
    }

    @Test
    fun `a copy with another text has only it 1`() {
        check(button(text = "Save"), """{ $button, "layers": { "label": { "text": "Save" } } }""")
    }

    @Test
    fun `a layer that a copy shows again has no value for what is removed 1`() {
        check(
            button().replace(""", "hidden": true""", ""),
            """{ $button, "layers": { "cell#2": { "hidden": null } } }""",
        )
    }

    @Test
    fun `the layer that a copy swaps is the other component 1`() {
        check(
            button(icon = icon("minus")),
            """
            {
              $button,
              "layers": { "icon": { "copy": "Icons / icon", "variant": { "name": "minus" } } }
            }
            """,
        )
    }

    @Test
    fun `a copy with other layers has them all in order and the new ones whole 1`() {
        check(
            button(text = "Save", more = """, { "name": "badge", "type": "rect" }"""),
            """
            {
              $button,
              "children": [
                { "layer": "icon" },
                { "layer": "cell" },
                { "layer": "cell#2" },
                { "layer": "label", "text": "Save" },
                { "name": "badge", "type": "rect", "constraintsH": null, "constraintsV": null }
              ]
            }
            """,
        )
    }

    @Test
    fun `a copy of a component without a file is whole 1`() {
        val copy: String =
            """
            {
              "name": "tag", "type": "frame", "constraintsH": "left", "constraintsV": "top",
              "r1": 0, "r2": 0, "r3": 0, "r4": 0, "showContent": true,
              "copy": { "component": "Inputs / tag", "properties": {} }
            }
            """
        check(
            copy,
            """{ "name": "tag", "type": "frame", "copy": { "component": "Inputs / tag", "properties": {} } }""",
        )
    }

    @Test
    fun `what most layers have is only written if it is another value 1`() {
        fun row(padding: Int): String =
            """
            {
              "name": "row", "type": "frame", "layout": "flex", "constraintsH": "left",
              "constraintsV": "center", "r1": 0, "r2": 0, "r3": 0, "r4": 0, "showContent": true,
              "layoutGap": { "rowGap": 0, "columnGap": 0 }, "layoutWrapType": "nowrap",
              "layoutPadding": { "p1": $padding, "p2": 0, "p3": 0, "p4": 0 },
              "layoutAlignItems": "start", "layoutJustifyContent": "start"
            }
            """
        val same = """"name": "row", "type": "frame", "layout": "flex", "constraintsV": "center""""
        check(row(padding = 0), "{ $same }")
        check(
            row(padding = 8),
            """{ $same, "layoutPadding": { "p1": 8, "p2": 0, "p3": 0, "p4": 0 } }""",
        )
    }

    @Test
    fun `a copy of a component that the files no longer have fails with what to do 1`() {
        val stored: JsonObject = json("""{ "copy": "Inputs / old", "variant": {} }""")
        shouldThrow<PenpotGenerationException> { differences.restore(stored) }
            .message
            .orEmpty()
            .run {
                shouldContain("`Inputs / old`")
                shouldContain("isn't in the design")
            }
    }
}
