package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** A value without a token is always a fault, wherever it is, and with a token it never is. */
internal class PenpotRawValuesTest {

    /** A value of a layer: how Penpot writes it, the key of its token and what the check says. */
    private class Value(val json: String, val key: String, val token: String, val says: String)

    private val values: List<Value> =
        listOf(
            Value(""""width": 33""", "width", "size.md", "its width is 33"),
            Value(""""height": 33""", "height", "size.md", "its height is 33"),
            Value(
                """"layoutItemMinW": 33""",
                "layoutItemMinW",
                "size.md",
                "its minimum width is 33",
            ),
            Value(
                """"layoutItemMaxH": 33""",
                "layoutItemMaxH",
                "size.md",
                "its maximum height is 33",
            ),
            Value(""""layoutItemMargin": { "m1": 7 }""", "m1", "space.md", "its top margin is 7"),
            Value(""""layoutItemMargin": { "m2": -7 }""", "m2", "space.md", "its end margin is -7"),
            Value(""""layoutPadding": { "p4": 7 }""", "p4", "space.md", "its start padding is 7"),
            Value(
                """"layoutGap": { "columnGap": 7, "rowGap": 0 }""",
                "columnGap",
                "space.md",
                "its gap between its columns is 7",
            ),
            Value(""""r1": 5""", "r1", "radius.md", "its top start radius is 5"),
            Value(
                """"strokes": [{ "strokeWidth": 3 }]""",
                "strokeWidth",
                "border.md",
                "its stroke width is 3",
            ),
            Value(
                """"strokes": [{ "strokeWidth": 0, "strokeColor": "#123456" }]""",
                "strokeColor",
                "color.ink",
                "",
            ),
            Value(
                """"fills": [{ "fillColor": "#123456" }]""",
                "fill",
                "color.ink",
                "its color is #123456",
            ),
        )

    private val tokens: String =
        """
        {
          "base": {
            "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "40" } },
            "space": { "md": { "${'$'}type": "spacing", "${'$'}value": "8" } },
            "radius": { "md": { "${'$'}type": "borderRadius", "${'$'}value": "6" } },
            "border": { "md": { "${'$'}type": "borderWidth", "${'$'}value": "2" } },
            "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } }
          }
        }
        """

    private val hints = PenpotTokenHints(PenpotTokens.parse(tokens))

    private val auto: String = """"layoutItemHSizing": "auto", "layoutItemVSizing": "auto""""

    private val layers: String = """"shapes": ["one", "two"]"""

    private val ones: String =
        listOf("one", "two").joinToString {
            """"$it": { "id": "$it", "name": "$it", "type": "frame", $auto, "shapes": [] }"""
        }

    private fun json(code: String): JsonObject = Json.parseToJsonElement(code) as JsonObject

    /** What the check says of the layers of the board `root` of [objects]. */
    private fun said(
        objects: String,
        mains: String = "{}",
        isImage: Boolean = false,
    ): List<String> {
        val all: JsonObject = json("{ $objects }")
        val found: JsonArray =
            PenpotRawValues.of(
                root = all.getValue("root") as JsonObject,
                objects = all,
                mains = json(mains).mapValues { it.value as JsonObject },
                isIcon = { false },
                isImage = { isImage },
                scrolls = { false },
            ) ?: return emptyList()
        val board = JsonObject(mapOf(PenpotRawValues.Key to found))
        return PenpotRawValues.read(board).flatMap { raw ->
            PenpotRawValues.faults(raw.values, hints).map {
                "${raw.layer.joinToString(" › ")}: ${it.message}"
            }
        }
    }

    private fun board(vararg layers: String): String =
        """
        "root": {
          "id": "root", "name": "Home [narrow]", "type": "frame", "layout": "flex",
          "layoutFlexDir": "column", "width": 390, "height": 844,
          "shapes": [${layers.joinToString { "\"$it\"" }}]
        }
        """

    /** A board named `card` with [value], and its token if it [hasToken]. */
    private fun card(value: Value, hasToken: Boolean, more: String = ""): String {
        val sizing: String =
            when (value.key) {
                "width" -> """"layoutItemHSizing": "fix", "layoutItemVSizing": "auto""""
                "height" -> """"layoutItemHSizing": "auto", "layoutItemVSizing": "fix""""
                else -> auto
            }
        val token: String =
            if (hasToken) """"appliedTokens": { "${value.key}": "${value.token}" },""" else ""
        return """{ "id": "card", "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "row", $token $more $sizing, ${value.json}, $layers }"""
    }

    @Test
    fun `a value of a screen without a token is a fault and with a token it is not 1`() {
        for (value: Value in values) {
            val without: List<String> =
                said("${board("card")}, \"card\": ${card(value, hasToken = false)}, $ones")
            without
                .told()
                .shouldContainExactly(listOf("card: ${value.says}").filter { it != "card: " })
            said("${board("card")}, \"card\": ${card(value, hasToken = true)}, $ones")
                .shouldBeEmpty()
        }
    }

    @Test
    fun `a layer that a copy renames is said with both names 1`() {
        val card: String = card(values.first(), hasToken = false, more = "\"shapeRef\": \"main\",")
        said(
                objects = "${board("card")}, \"card\": $card, $ones",
                mains = """{ "main": { "id": "main", "name": "status", "type": "frame" } }""",
            )
            .single()
            .run {
                shouldStartWith("status: its width is 33 without a token")
                shouldEndWith("(the layer is called `card` there)")
            }
    }

    /** What is wrong of each message, without how to mend it. */
    private fun List<String>.told(): List<String> = map { it.substringBefore(" without a token") }

    @Test
    fun `a value of a component without a token is a fault and with a token it is not 1`() {
        for (value: Value in values) {
            fun main(hasToken: Boolean): String =
                """
                "root": {
                  "id": "root", "name": "tag", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "componentId": "c-tag", "mainInstance": true, $auto, "shapes": ["card"]
                },
                "card": ${card(value, hasToken)}, $ones
                """
            said(main(hasToken = false))
                .told()
                .shouldContainExactly(listOf("card: ${value.says}").filter { it != "card: " })
            said(main(hasToken = true)).shouldBeEmpty()
        }
    }

    @Test
    fun `a copy that changes a value to one without a token is a fault 1`() {
        for (value: Value in values.filter { it.says.isNotEmpty() }) {
            val mainValue: String =
                value.json
                    .replace(Regex("33|-?7|5(?=$)|(?<=: )3"), "40")
                    .replace("123456", "1c2b33")
            val mains: String =
                """
                {
                  "main": { "id": "main", "name": "tag", "type": "frame", "layout": "flex", $auto },
                  "card": { "id": "card", "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                    "appliedTokens": { "${value.key}": "${value.token}" }, $mainValue }
                }
                """
            fun copy(hasToken: Boolean): String =
                """
                ${board("tag")},
                "tag": {
                  "id": "tag", "name": "tag", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "componentId": "c-tag", "shapeRef": "main", $auto, "shapes": ["card"]
                },
                "card": ${card(value, hasToken, more = """"shapeRef": "card",""")}, $ones
                """
            said(copy(hasToken = false), mains)
                .told()
                .shouldContainExactly("tag › card: ${value.says}")
            said(copy(hasToken = true), mains).shouldBeEmpty()
        }
    }

    @Test
    fun `a text without a typography nor a color token is a fault 1`() {
        fun text(tokens: String): String =
            """
            ${board("title")},
            "title": {
              "id": "title", "name": "title", "type": "text", "growType": "auto-height",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", $tokens
              "content": { "children": [{ "fills": [{ "fillColor": "#123456" }], "text": "Orders" }] }
            }
            """
        said(text(tokens = ""))
            .map { it.substringBefore(":") + ":" + it.substringAfter(":").substringBefore(":") }
            .shouldContainExactly(
                "title: its text style has no token",
                "title: its color is #123456 without a token",
            )
        said(
                text(
                    tokens =
                        """"appliedTokens": { "typography": "type.title", "fill": "color.ink" },"""
                )
            )
            .shouldBeEmpty()
    }

    @Test
    fun `a color of a border without a token is a fault 1`() {
        fun card(tokens: String): String =
            """
            ${board("card")},
            "card": {
              "id": "card", "name": "card", "type": "frame", $auto, "shapes": [],
              "strokes": [{ "strokeWidth": 2, "strokeColor": "#123456" }],
              "appliedTokens": { "strokeWidth": "border.md" $tokens }
            }
            """
        said(card(tokens = "")).told().shouldContainExactly("card: its stroke color is #123456")
        said(card(tokens = """, "strokeColor": "color.ink"""")).shouldBeEmpty()
    }

    /** A list of [width] in a board of 300 that clips it, moved by its start [margin]. */
    private fun list(margin: Int, width: Int, key: String = "m4", scrolls: Boolean = true): String =
        """
        ${board("tabs")},
        "tabs": {
          "id": "tabs", "name": "tabs"${if (scrolls) ", ${says(PenpotFact.Scrolls)}" else ""}, "type": "frame",
          "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
          "width": 300, "height": 40, "shapes": ["row"]
        },
        "row": {
          "id": "row", "name": "row", "type": "frame", $auto, "width": $width, "height": 40, "shapes": [],
          "layoutItemMargin": { "$key": $margin }
        }
        """

    @Test
    fun `only the start margin of a list drawn scrolled is its scroll position 1`() {
        said(list(margin = -195, width = 700)).shouldBeEmpty()
        val all: JsonObject = json("{ ${list(margin = -195, width = 700)} }")
        val found: JsonArray =
            PenpotRawValues.of(
                root = all.getValue("root") as JsonObject,
                objects = all,
                mains = emptyMap(),
                isIcon = { false },
                isImage = { false },
                scrolls = { false },
            )!!
        PenpotRawValues.read(JsonObject(mapOf(PenpotRawValues.Key to found))).single().let {
            it.layer.shouldBe(listOf("tabs", "row"))
            PenpotRawValues.scrolled(it.values)
                .shouldContainExactly("drawn scrolled by 195: read as the scroll position")
        }
        // One that fits, one that doesn't scroll, one moved to the end and one at another side
        said(list(margin = -20, width = 200))
            .told()
            .shouldContainExactly("tabs › row: its start margin is -20")
        said(list(margin = -195, width = 700, scrolls = false))
            .told()
            .shouldContainExactly("tabs › row: its start margin is -195")
        said(list(margin = 20, width = 700))
            .told()
            .shouldContainExactly("tabs › row: its start margin is 20")
        said(list(margin = -20, width = 700, key = "m1"))
            .told()
            .shouldContainExactly("tabs › row: its top margin is -20")
    }

    @Test
    fun `a raw shadow is a fault only if some of it can be seen 1`() {
        fun cover(size: Int = 64, radius: Int = 0, corners: Int = 0, more: String = ""): String {
            val place: Int = (64 - size) / 2
            return """
                ${placed("cover")},
                "cover": {
                  "id": "cover", "parentId": "root", "name": "cover", "type": "frame", $auto,
                  "x": $place, "y": $place, "width": $size, "height": $size, ${radius(corners)},
                  "appliedTokens": ${radiusTokens()}, "shapes": ["photo"] $more
                },
                "photo": {
                  "id": "photo", "parentId": "cover", "name": "photo", "type": "frame",
                  "constraintsH": "leftright", "constraintsV": "topbottom", "shapes": [],
                  "x": 0, "y": 0, "width": 64, "height": 64, ${radius(radius)},
                  "appliedTokens": ${radiusTokens()}, $shadow
                }
                """
        }
        val fault = "cover › photo: its shadow color is #b3402a"
        // The board cuts all of it, or it would show the corners of the photo
        said(cover()).shouldBeEmpty()
        said(cover(size = 60)).shouldBeEmpty()
        said(cover(radius = 32)).told().shouldContainExactly(fault)
        said(cover(radius = 32, corners = 32)).shouldBeEmpty()
        said(cover(size = 80)).told().shouldContainExactly(fault)
        said(cover(more = """, "showContent": true""")).told().shouldContainExactly(fault)
        said(cover(size = 80))
            .single()
            .shouldEndWith(
                "without a token: apply a shadow token to it, or, if it is the glow of a " +
                    "picture, say `effects.glow: reflection` in the picture"
            )
        // The color of a glow is the one of its picture
        said(
                cover(size = 80)
                    .replace(
                        "\"name\": \"photo\"",
                        "\"name\": \"photo\", ${says(PenpotFact.Glow(PenpotGlow.Color))}",
                    )
            )
            .shouldBeEmpty()
        said(
                cover(size = 80)
                    .replace(
                        "\"appliedTokens\": {",
                        "\"appliedTokens\": { \"shadow\": \"shadow.md\",",
                    )
            )
            .shouldBeEmpty()
    }

    @Test
    fun `the shadow of a drawing is of the copy that draws it 1`() {
        val drawing =
            """
            "main": { "id": "main", "name": "Images / place", "type": "frame", $shadow, "shapes": [] }
            """
        fun photo(vararg says: PenpotFact): String =
            """
            ${placed("photo")},
            "photo": {
              "id": "photo", "parentId": "root", "name": "photo", ${says(*says)}, "type": "frame", $auto,
              "componentId": "place", "shapeRef": "main", "x": 0, "y": 0, "width": 64, "height": 64,
              $shadow, "shapes": []
            }
            """
        said(photo(), mains = "{ $drawing }", isImage = true)
            .told()
            .shouldContainExactly("photo: its shadow color is #b3402a")
        said(photo(PenpotFact.Glow(PenpotGlow.Reflection)), mains = "{ $drawing }", isImage = true)
            .shouldBeEmpty()
    }

    @Test
    fun `a copy that swaps the picture of a glow changes nothing of its shadow 1`() {
        fun layer(color: String, blur: Int = 28, says: PenpotFacts = PenpotFacts.None): JsonObject =
            json(
                """
                {
                  "name": "photo", ${says(says)}, "type": "frame",
                  ${shadow.replace("#b3402a", color).replace("28", "$blur")}
                }
                """
            )
        val main: JsonObject =
            layer("#b3402a", says = PenpotFacts(PenpotFact.Glow(PenpotGlow.Reflection)))
        PenpotComponents.changedStyles(layer("#2a6fb3"), main).shouldBeEmpty()
        PenpotComponents.changedStyles(layer("#2a6fb3", blur = 40), main)
            .shouldContainExactly("shadow-group")
        PenpotComponents.changedStyles(layer("#2a6fb3"), layer("#b3402a"))
            .shouldContainExactly("shadow-group")
    }

    private val shadow: String =
        """
        "shadow": [
          {
            "id": "a", "style": "drop-shadow", "offsetX": 0, "offsetY": 16, "blur": 28, "spread": 0,
            "color": { "color": "#b3402a", "opacity": 0.6 }
          }
        ]
        """

    /** The board of a screen, at its place in the page. */
    private fun placed(layer: String): String =
        board(layer).replace("\"id\": \"root\"", "\"id\": \"root\", \"x\": 0, \"y\": 0")

    private fun radius(value: Int): String =
        listOf("r1", "r2", "r3", "r4").joinToString { "\"$it\": $value" }

    private fun radiusTokens(): String =
        listOf("r1", "r2", "r3", "r4").joinToString(prefix = "{", postfix = "}") {
            "\"$it\": \"radius.md\""
        }

    @Test
    fun `the values of the place of a layer need no token 1`() {
        val fills: String =
            """
            ${board("card", "photo")},
            "card": {
              "id": "card", "name": "card", "type": "frame", "layoutItemHSizing": "fill",
              "layoutItemVSizing": "auto", "width": 390, "height": 77, "shapes": []
            },
            "photo": {
              "id": "photo", "name": "photo", "type": "frame", "layoutItemHSizing": "fill",
              "layoutItemVSizing": "fix", "proportionLock": true, "width": 390, "height": 200, "shapes": []
            }
            """
        said(fills).shouldBeEmpty()
        // Without the lock its height follows nothing
        said(fills.replace(""""proportionLock": true,""", ""))
            .told()
            .shouldContainExactly("photo: its height is 200")
    }
}
