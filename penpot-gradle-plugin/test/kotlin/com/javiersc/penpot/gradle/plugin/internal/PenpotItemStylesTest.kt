package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The styles that a component gives to the items of its list. */
internal class PenpotItemStylesTest {

    private fun tab(color: String): String =
        """
        {
          "name": "tab", "type": "frame", "copy": { "component": "Bars / tab", "group": "Bars" },
          "children": [{ "name": "label", "type": "text", "appliedTokens": { "fill": "$color" } }]
        }
        """

    private fun bar(tab: String, list: String): String =
        """
        {
          "name": "bar", "type": "frame", "copy": { "component": "Bars / bar", "group": "Bars" },
          "children": [{ "name": "$list", "type": "frame", "children": [$tab] }]
        }
        """

    /** The label of the item of a bar whose tab has the color `color.ink` in its own main. */
    private fun label(color: String, list: String = "tabs[]"): JsonObject {
        val root: String =
            """
            {
              "components": { "Bars / tab": [${tab("color.ink")}], "Bars / bar": [${bar(tab(color), list)}] },
              "screens": [{
                "screen": "Home", "width": "wide",
                "root": { "name": "Home [wide]", "type": "frame", "children": [${bar(tab(color), list)}] }
              }]
            }
            """
        val bar: JsonObject =
            PenpotItemStyles.inScreens(Json.parseToJsonElement(root) as JsonObject)
                .objects("screens")
                .single()
                .child("root")!!
                .objects("children")
                .single()
        return bar.objects("children")
            .single()
            .objects("children")
            .single()
            .objects("children")
            .single()
    }

    @Test
    fun `the color that a bar gives to its tabs is a change of each tab 1`() {
        with(label("color.muted")) {
            strings("changed").shouldContainExactly("fill-group")
            strings(PenpotItemStyles.GivenByKey).shouldContainExactly("Bars / bar")
        }
        label("color.ink").strings("changed").shouldBeEmpty()
        // The component draws the layers that aren't items by itself
        label("color.muted", list = "tabs").strings("changed").shouldBeEmpty()
    }

    @Test
    fun `a cell of a row with another variant has the styles of that variant 1`() {
        fun cell(role: String, color: String): String =
            """
            {
              "name": "cell", "type": "frame",
              "copy": { "component": "Lists / cell", "properties": { "role": "$role" } },
              "children": [{ "name": "value", "type": "text", "appliedTokens": { "fill": "$color" } }]
            }
            """
        fun table(cell: String): String =
            """
            {
              "name": "table", "type": "frame", "copy": { "component": "Lists / table" },
              "children": [{ "name": "rows[]", "type": "frame", "children": [${row(cell)}] }]
            }
            """
        fun value(cell: String): JsonObject {
            val body: String = cell("body", "color.ink")
            val root: String =
                """
                {
                  "components": {
                    "Lists / cell": [$body, ${cell("paid", "color.success")}],
                    "Lists / row": [${row(body)}], "Lists / table": [${table(body)}]
                  },
                  "screens": [{
                    "screen": "Home", "width": "wide",
                    "root": { "name": "Home [wide]", "type": "frame", "children": [${table(cell)}] }
                  }]
                }
                """
            var layer: JsonObject =
                PenpotItemStyles.inScreens(Json.parseToJsonElement(root) as JsonObject)
                    .objects("screens")
                    .single()
                    .child("root")!!
            while (layer.string("name") != "value") layer = layer.objects("children").single()
            return layer
        }
        value(cell("paid", "color.success")).strings("changed").shouldBeEmpty()
        value(cell("body", "color.muted")).strings("changed").shouldContainExactly("fill-group")
    }

    private fun row(cell: String): String =
        """
        {
          "name": "row", "type": "frame", "copy": { "component": "Lists / row" },
          "children": [{ "name": "line", "type": "frame", "children": [$cell] }]
        }
        """
}
