package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal class PenpotScreensExtractorTest {

    private val root: String = "00000000-0000-0000-0000-000000000000"

    /**
     * A library with the component `Inputs / tag`, whose main has the text `label` and a hidden
     * copy of the icon `check`, `icon`, and the icons `check` and `arrow`.
     */
    private val library: String =
        """
        {
          "name": "Library",
          "data": {
            "components": {
              "c-tag": { "name": "tag", "path": "Inputs", "mainInstanceId": "m-tag" },
              "c-check": { "name": "icon", "path": "Icons", "mainInstanceId": "m-check" },
              "c-arrow": { "name": "icon", "path": "Icons", "mainInstanceId": "m-arrow" }
            },
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["m-tag", "m-check", "m-arrow"] },
                  "m-tag": { "name": "tag", "type": "frame", "width": 80, "height": 32, "shapes": ["m-label", "m-slot"] },
                  "m-label": { "name": "label", "type": "text" },
                  "m-slot": { "name": "icon", "type": "frame", "hidden": true, "componentId": "c-check", "shapeRef": "m-check" },
                  "m-check": { "name": "Icons / icon", "type": "frame" },
                  "m-arrow": { "name": "Icons / icon", "type": "frame" }
                }
              }
            }
          }
        }
        """

    /** A screens file with a narrow and a wide board, a hotspot and a photo in a copy. */
    private val screens: String =
        """
        {
          "name": "Screens",
          "data": {
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["narrow", "wide", "other"] },
                  "narrow": {
                    "name": "Home [narrow]", "type": "frame", "layout": "flex",
                    "layoutFlexDir": "column", "shapes": ["copy", "hotspot"]
                  },
                  "copy": {
                    "name": "tag", "type": "frame", "componentId": "c-tag", "shapeRef": "m-tag",
                    "shapes": ["copy-label", "copy-icon"]
                  },
                  "copy-icon": {
                    "name": "Icons / icon", "type": "frame", "componentId": "c-arrow", "shapeRef": "m-arrow",
                    "touched": ["geometry-group", "swap-slot-m-slot"]
                  },
                  "copy-label": {
                    "name": "renamed", "type": "text", "shapeRef": "m-label",
                    "fills": [{ "fillImage": { "id": "photo", "name": "logo", "mtype": "image/png" } }],
                    "content": { "type": "root", "children": [{ "type": "paragraph", "children": [{ "text": "New" }] }] }
                  },
                  "hotspot": { "name": "hotspot-1", "type": "rect" },
                  "wide": { "name": "Home [wide]", "type": "frame" },
                  "other": { "name": "Notes", "type": "frame" }
                }
              }
            }
          }
        }
        """

    private val extracted: JsonObject by lazy {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        Json.parseToJsonElement(json) as JsonObject
    }

    @Test
    fun `the boards with a width suffix are the screens 1`() {
        val boards: List<JsonObject> = extracted.objects("screens")
        boards
            .map { "${it.string("screen")} ${it.string("width")}" }
            .shouldContainExactly("Home narrow", "Home wide")
    }

    @Test
    fun `the icons are the ones of the group of the settings 1`() {
        fun groups(library: String, drawings: PenpotDrawingGroups): List<String?> {
            val json: String =
                PenpotScreensExtractor.extract(
                    screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                    libraryFile = library,
                    drawings = drawings,
                    image = { id -> id.encodeToByteArray() },
                )
            fun groups(layer: JsonObject): List<String?> =
                listOfNotNull(layer.child("copy")).map { it.string("group") } +
                    layer.objects("children").flatMap(::groups)
            return (Json.parseToJsonElement(json) as JsonObject).objects("screens").flatMap {
                groups(it.child("root")!!)
            }
        }
        val renamed: String = library.replace("\"path\": \"Icons", "\"path\": \"Pictograms")
        val icons: List<String?> = groups(library, PenpotDrawingGroups())
        icons.shouldContain("Icons")
        groups(renamed, PenpotDrawingGroups(icons = "Pictograms")).shouldBe(icons)
        // A group called `Icons` has components as any other one, if the icons are in another
        groups(library, PenpotDrawingGroups(icons = "Pictograms")).shouldNotContain("Icons")
    }

    @Test
    fun `the marks of a text of a copy say if they are of its name or of its main 1`() {
        fun label(library: String, screens: String): JsonObject {
            val json: String =
                PenpotScreensExtractor.extract(
                    screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                    libraryFile = library,
                    image = { id -> id.encodeToByteArray() },
                )
            return (Json.parseToJsonElement(json) as JsonObject)
                .objects("screens")
                .first()
                .child("root")!!
                .objects("children")
                .single()
                .objects("children")
                .first { it.string("type") == "text" }
        }
        val marked: String = library.replace("\"name\": \"label\"", "\"name\": \"label @data\"")
        val renamed: String =
            screens.replace(
                "\"name\": \"renamed\",",
                "\"name\": \"label @string: trips.new\", \"touched\": [\"name-group\"],",
            )
        label(library, screens).run {
            strings("marks").shouldBe(emptyList())
            strings("mainMarks").shouldBe(emptyList())
        }
        label(marked, renamed).run {
            string("name").shouldBe("label")
            strings("marks").shouldContainExactly("@string: trips.new")
            strings("mainMarks").shouldContainExactly("@data")
        }
        // The name of the copy is the one of its main, so its marks aren't of the screen
        label(marked, screens.replace("\"renamed\"", "\"label @data\"")).run {
            strings("marks").shouldBe(emptyList())
            strings("mainMarks").shouldContainExactly("@data")
        }
    }

    @Test
    fun `a copy names its layers as its component, without the hotspots 1`() {
        val narrow: JsonObject = extracted.objects("screens").first().child("root")!!
        val copy: JsonObject = narrow.objects("children").single()
        copy.child("copy")?.string("component").shouldBe("Inputs / tag")
        copy.child("copy")?.double("mainWidth").shouldBe(80.0)
        val label: JsonObject = copy.objects("children").first { it.string("name") == "label" }
        label.string("name").shouldBe("label")
        label.string("layerName").shouldBe("renamed")
        label.string("text").shouldBe("New")
        narrow.toString().shouldNotContain("hotspot")
    }

    @Test
    fun `the marks in the name of a copy aren't part of its name 1`() {
        val marked: String =
            screens.replace(
                "\"name\": \"tag\", \"type\": \"frame\", \"componentId\"",
                "\"name\": \"status @text-field: multiline\", \"type\": \"frame\", \"componentId\"",
            )
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(marked)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val copy: JsonObject = narrow.objects("children").single()
        copy.string("name").shouldBe("status")
        copy.strings("marks").shouldContainExactly("@text-field: multiline")
        copy.string("layerName").shouldBe(null)
    }

    @Test
    fun `the marks of a copy start at an at sign after a space 1`() {
        PenpotCopyMarks("status @text-field: multiline").run {
            name.shouldBe("status")
            marks.shouldContainExactly("@text-field: multiline")
        }
        PenpotCopyMarks("@text-field:multiline").run {
            name.shouldBe("")
            marks.shouldContainExactly("@text-field:multiline")
        }
        PenpotCopyMarks("mail a@b").run {
            name.shouldBe("mail a@b")
            marks.shouldContainExactly()
        }
    }

    @Test
    fun `the marks in the name of a copy inside a component come from its main 1`() {
        val marked: String =
            library.replace(
                "\"name\": \"icon\", \"type\": \"frame\", \"hidden\": true",
                "\"name\": \"icon @focus: start\", \"type\": \"frame\", \"hidden\": true",
            )
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                libraryFile = marked,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val icon: JsonObject =
            narrow.objects("children").single().objects("children").first {
                it.child("copy") != null
            }
        icon.string("name").shouldBe("icon")
        icon.strings("marks").shouldContainExactly("@focus: start")
    }

    @Test
    fun `a board inside a copy is named as in its main, without the marks of its main 1`() {
        val marked: String =
            library.replace(
                "\"name\": \"label\", \"type\": \"text\"",
                "\"name\": \"label @clickable\", \"type\": \"frame\"",
            )
        val board: String =
            screens.replace(
                "\"name\": \"renamed\", \"type\": \"text\"",
                "\"name\": \"renamed\", \"type\": \"frame\"",
            )
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(board)),
                libraryFile = marked,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val label: JsonObject =
            narrow.objects("children").single().objects("children").first {
                it.child("copy") == null
            }
        label.string("name").shouldBe("label")
        label.strings("marks").shouldContainExactly()
    }

    @Test
    fun `a copy swapped for another component keeps the name of its slot 1`() {
        val narrow: JsonObject = extracted.objects("screens").first().child("root")!!
        val copy: JsonObject = narrow.objects("children").single()
        val icon: JsonObject = copy.objects("children").first { it.child("copy") != null }
        // The arrow takes the place of the hidden check, so it is the `icon` that the copy shows
        icon.string("name").shouldBe("icon")
        icon.string("layerName").shouldBe("Icons / icon")
        icon.flag("hidden").shouldBe(null)
        icon.flag("unresolved").shouldBe(null)
    }

    /** A frame with a color and a border of 1 with tokens, and its values, which a theme gives. */
    private fun chip(
        color: String,
        values: Pair<String, String> = "#111111" to "#222222",
        border: Int = 1,
        radius: Int = 8,
    ): String =
        """
        "type": "frame", "width": 80, "height": 24, "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
        "r1": $radius, "r2": $radius, "r3": $radius, "r4": $radius,
        "fills": [{ "fillColor": "${values.first}", "fillOpacity": 1 }],
        "strokes": [{ "strokeColor": "${values.second}", "strokeOpacity": 1, "strokeWidth": $border }],
        "appliedTokens": { "fill": "color.$color", "strokeColor": "color.$color-border" }
        """

    /**
     * The copy of `chip` in a copy of `row`, whose main is `kind=good`, with [chip] as its style.
     */
    private fun chipInRow(
        kind: String,
        chip: String,
        touched: String = "",
        slot: String = """"touched": ["name-group"], ${chip("good")}""",
    ): JsonObject {
        fun variant(kind: String): String =
            """
            "c-$kind": {
              "name": "chip", "path": "Inputs", "mainInstanceId": "m-$kind",
              "variantProperties": [{ "name": "kind", "value": "$kind" }]
            }
            """
        val library =
            """
            {
              "data": {
                "components": {
                  "c-row": { "name": "row", "path": "Cards", "mainInstanceId": "m-row" },
                  ${variant("good")}, ${variant("bad")}
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-good": { "id": "m-good", "name": "chip", ${chip("good")} },
                      "m-bad": { "id": "m-bad", "name": "chip", ${chip("bad", radius = 4)} },
                      "m-row": { "id": "m-row", "name": "row", "type": "frame", "shapes": ["m-status"] },
                      "m-status": {
                        "id": "m-status", "name": "status", "componentId": "c-good", "shapeRef": "m-good",
                        $slot
                      }
                    }
                  }
                }
              }
            }
            """
        val ref: String = if (kind == "good") "m-status" else "m-$kind"
        val screens =
            """
            {
              "name": "Screens",
              "data": {
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "$root": { "shapes": ["b"] },
                      "b": { "id": "b", "name": "Home [wide]", "type": "frame", "layout": "flex", "shapes": ["row"] },
                      "row": {
                        "id": "row", "name": "row", "type": "frame", "componentId": "c-row",
                        "shapeRef": "m-row", "shapes": ["chip"]
                      },
                      "chip": {
                        "id": "chip", "name": "chip", "componentId": "c-$kind", "shapeRef": "$ref",
                        "touched": [$touched], $chip
                      }
                    }
                  }
                }
              }
            }
            """
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val board: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").single()
        return board.child("root")!!.objects("children").single().objects("children").single()
    }

    private val swap: String = "\"swap-slot-m-status\", \"name-group\""

    @Test
    fun `a copy with another variant than its slot has the style of its own variant 1`() {
        chipInRow(kind = "bad", chip = chip("bad", radius = 4), touched = swap).run {
            string("name").shouldBe("status")
            flag(PenpotScreensExtractor.OutdatedKey).shouldBe(null)
            strings(PenpotScreensExtractor.ChangedKey).shouldBe(emptyList())
        }
    }

    @Test
    fun `a copy with another variant keeps the style that the main gives to its slot 1`() {
        fun changed(slot: String): List<String> =
            chipInRow("bad", chip("bad", radius = 12), "$swap, \"radius-group\"", slot)
                .strings(PenpotScreensExtractor.ChangedKey)
        changed(
                slot = """"touched": ["name-group", "radius-group"], ${chip("good", radius = 12)}"""
            )
            .shouldBe(emptyList())
        changed(
                slot = """"touched": ["name-group", "radius-group"], ${chip("good", radius = 16)}"""
            )
            .shouldBe(listOf("radius-group"))
        changed(slot = """"touched": ["name-group"], ${chip("good")}""")
            .shouldBe(listOf("radius-group"))
    }

    @Test
    fun `a copy with another variant has the size of it in its slot 1`() {
        fun changed(kind: String, width: Int, touched: String): JsonObject =
            chipInRow(
                kind = kind,
                chip =
                    chip(kind, radius = if (kind == "bad") 4 else 8)
                        .replace("\"width\": 80", "\"width\": $width")
                        .replace("\"auto\"", "\"fix\""),
                touched = touched,
                slot =
                    """"touched": ["name-group"], ${chip("good").replace("\"auto\"", "\"fix\"")}""",
            )
        // Penpot marks it as swapped, and not its size
        changed("bad", width = 40, touched = swap).run {
            strings(PenpotScreensExtractor.ChangedKey).shouldBe(listOf(PenpotComponents.SizeGroup))
            flag(PenpotScreensExtractor.OutdatedKey).shouldBe(null)
        }
        changed("bad", width = 80, touched = swap)
            .strings(PenpotScreensExtractor.ChangedKey)
            .shouldBe(emptyList())
    }

    @Test
    fun `a copy inside another one says the opacity that it changes 1`() {
        chipInRow("good", chip("good") + ", \"opacity\": 0.38", "\"layer-effects-group\"")
            .strings(PenpotScreensExtractor.ChangedKey)
            .shouldBe(listOf(PenpotLayerEffects.OpacityGroup))
    }

    @Test
    fun `a copy without the last changes of its own variant is outdated 1`() {
        fun isOutdated(kind: String, chip: String, touched: String = ""): Boolean =
            chipInRow(kind, chip, touched).flag(PenpotScreensExtractor.OutdatedKey) == true
        // The color, the corners or the border of before the change of the library
        isOutdated("bad", chip("old", radius = 4), swap).shouldBe(true)
        isOutdated("bad", chip("bad", radius = 8), swap).shouldBe(true)
        isOutdated("good", chip("old")).shouldBe(true)
        isOutdated("good", chip("good", border = 2)).shouldBe(true)
        isOutdated("good", chip("good")).shouldBe(false)
    }

    @Test
    fun `a copy in a file that shows another theme than the library is not outdated 1`() {
        val dark: Pair<String, String> = "#eeeeee" to "#dddddd"
        chipInRow(kind = "good", chip = chip("good", values = dark)).run {
            flag(PenpotScreensExtractor.OutdatedKey).shouldBe(null)
            strings(PenpotScreensExtractor.ChangedKey).shouldBe(emptyList())
        }
    }

    @Test
    fun `a copy swapped in the main of another component keeps the name of its slot 1`() {
        // `menu` has a copy of `tag` whose icon is swapped for the arrow in its main, so a copy of
        // `menu` refers to the swapped layer, named as the component of the arrow
        val nested: String =
            library
                .replace(
                    "\"hidden\": true, \"componentId\"",
                    "\"width\": 16, \"height\": 16, \"componentId\"",
                )
                .replace(
                    "\"c-arrow\": { \"name\": \"icon\", \"path\": \"Icons\", \"mainInstanceId\": \"m-arrow\" }",
                    "\"c-arrow\": { \"name\": \"icon\", \"path\": \"Icons\", \"mainInstanceId\": \"m-arrow\" }, " +
                        "\"c-menu\": { \"name\": \"menu\", \"path\": \"Navigation\", \"mainInstanceId\": \"m-menu\" }",
                )
                .replace(
                    "\"shapes\": [\"m-tag\", \"m-check\", \"m-arrow\"] },",
                    """
                    "shapes": ["m-tag", "m-check", "m-arrow", "m-menu"] },
                    "m-menu": { "name": "menu", "type": "frame", "shapes": ["m-item"] },
                    "m-item": {
                      "name": "item", "type": "frame", "componentId": "c-tag", "shapeRef": "m-tag",
                      "touched": ["name-group"], "shapes": ["m-item-icon"]
                    },
                    "m-item-icon": {
                      "name": "Icons / icon", "type": "frame", "width": 40, "height": 40, "componentId": "c-arrow", "shapeRef": "m-arrow",
                      "touched": ["geometry-group", "swap-slot-m-slot"]
                    },
                    """
                        .trimIndent(),
                )
        val menuScreen: String =
            """
            {
              "name": "Screens",
              "data": {
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "$root": { "shapes": ["narrow"] },
                      "narrow": {
                        "name": "Home [narrow]", "type": "frame", "layout": "flex",
                        "layoutFlexDir": "column", "shapes": ["menu"]
                      },
                      "menu": {
                        "name": "menu", "type": "frame", "componentId": "c-menu", "shapeRef": "m-menu",
                        "shapes": ["item"]
                      },
                      "item": { "name": "item", "type": "frame", "shapeRef": "m-item", "shapes": ["item-icon"] },
                      "item-icon": {
                        "name": "Icons / icon", "type": "frame", "width": 40, "height": 40, "componentId": "c-arrow", "shapeRef": "m-item-icon"
                      }
                    }
                  }
                }
              }
            }
            """
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(menuScreen)),
                libraryFile = nested,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val item: JsonObject = narrow.objects("children").single().objects("children").single()
        val icon: JsonObject = item.objects("children").single()
        // The icon of the item is the `icon` of `tag`, which its component draws
        icon.string("name").shouldBe("icon")
        icon.string("layerName").shouldBe("Icons / icon")
        icon.flag("unresolved").shouldBe(null)
        // Its size is the one that `menu` gives to it, and not the one of the `icon` of `tag`
        icon.flag(PenpotScreensExtractor.OutdatedKey).shouldBe(null)

        // And so it is in the main of `menu`, whose own layers keep their names
        val menu: JsonObject =
            PenpotScreensExtractor.mains(Json.parseToJsonElement(nested) as JsonObject)
                .objects("Navigation / menu")
                .single()
        val menuItem: JsonObject = menu.objects("children").single()
        menuItem.string("name").shouldBe("item")
        menuItem.objects("children").single().string("name").shouldBe("icon")
    }

    @Test
    fun `a layer renamed in the main of another component keeps its own name 1`() {
        // The label of `tag` renamed in the main of `menu` is named as there, without a slot
        val renamed: String =
            library.replace(
                "\"m-label\": { \"name\": \"label\", \"type\": \"text\" },",
                "\"m-label\": { \"name\": \"label\", \"type\": \"text\" }, " +
                    "\"m-menu-label\": { \"name\": \"caption\", \"type\": \"text\", \"shapeRef\": \"m-label\", \"touched\": [\"name-group\"] },",
            )
        val screen: String =
            screens.replace("\"shapeRef\": \"m-label\"", "\"shapeRef\": \"m-menu-label\"")
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screen)),
                libraryFile = renamed,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val copy: JsonObject = narrow.objects("children").single()
        copy
            .objects("children")
            .mapNotNull { it.string("name") }
            .sorted()
            .shouldContainExactly("caption", "icon")
    }

    @Test
    fun `a text of a screen keeps its alignment when it isn't the one of the start 1`() {
        val screen: String =
            """
            {
              "name": "Screens",
              "data": {
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "$root": { "shapes": ["narrow"] },
                      "narrow": { "name": "Home [narrow]", "type": "frame", "shapes": ["title", "body"] },
                      "title": {
                        "name": "title", "type": "text",
                        "content": { "type": "root", "children": [{ "type": "paragraph-set", "children": [
                          { "type": "paragraph", "textAlign": "center", "children": [{ "text": "Hi", "textAlign": "left" }] }
                        ] }] }
                      },
                      "body": {
                        "name": "body", "type": "text",
                        "content": { "type": "root", "children": [{ "type": "paragraph", "textAlign": "left", "children": [{ "text": "Bye" }] }] }
                      }
                    }
                  }
                }
              }
            }
            """
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screen)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val texts: Map<String?, String?> =
            narrow.objects("children").associate { it.string("name") to it.string("textAlign") }
        texts.shouldBe(mapOf("title" to "center", "body" to null))
    }

    @Test
    fun `the texts of several lines say how many they have 1`() {
        fun text(name: String, height: Int, text: String): String =
            """
            "$name": {
              "name": "$name", "type": "text", "height": $height,
              "content": { "type": "root", "children": [{ "type": "paragraph", "lineHeight": "1.2", "children": [
                { "text": "$text", "fontSize": "10" }
              ] }] }
            }
            """
        val screen: String =
            """
            {
              "name": "Screens",
              "data": {
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "$root": { "shapes": ["narrow"] },
                      "narrow": { "name": "Home [narrow]", "type": "frame", "shapes": ["copy", "title"] },
                      ${text("title", height = 12, text = "Hi")},
                      "copy": {
                        "name": "tag", "type": "frame", "componentId": "c-tag", "shapeRef": "m-tag",
                        "shapes": ["label"]
                      },
                      ${text("label", height = 24, text = "A long label of two lines")}
                    }
                  }
                }
              }
            }
            """
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screen)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        val (title: JsonObject, copy: JsonObject) = narrow.objects("children")
        title.double("lines").shouldBe(null)
        copy.objects("children").single().double("lines").shouldBe(2.0)
        PenpotTextLines.ofScreens(json)
            .shouldContainExactly(
                PenpotWrappedText("Inputs / tag", emptyMap(), "label", 2, "Home [narrow]")
            )
    }

    @Test
    fun `the marks in the name of a board of a screen aren't its name, and it says if it shows its content 1`() {
        val screen: String =
            """
            {
              "name": "Screens",
              "data": {
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "$root": { "shapes": ["narrow"] },
                      "narrow": { "name": "Home [narrow]", "type": "frame", "shapes": ["chips", "tags", "note"] },
                      "chips": { "name": "chips @scroll: horizontal", "type": "frame", "showContent": false },
                      "tags": { "name": "tags", "type": "frame", "showContent": true },
                      "note": {
                        "name": "write to @john", "type": "text",
                        "content": { "type": "root", "children": [{ "type": "paragraph", "children": [{ "text": "Hi" }] }] }
                      }
                    }
                  }
                }
              }
            }
            """
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screen)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        val narrow: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens").first().child("root")!!
        narrow.string("name").shouldBe("Home [narrow]")
        // Penpot lists the layers from the bottom one
        val (note: JsonObject, tags: JsonObject, chips: JsonObject) = narrow.objects("children")
        chips.string("name").shouldBe("chips")
        chips.strings("marks").shouldContainExactly("@scroll: horizontal")
        chips.flag("showContent").shouldBe(null)
        tags.string("name").shouldBe("tags")
        tags.strings("marks").shouldContainExactly()
        tags.flag("showContent").shouldBe(true)
        // A text keeps its name, which Penpot writes from what it says
        note.string("name").shouldBe("write to @john")
        note.strings("marks").shouldContainExactly()
    }

    @Test
    fun `the photos of the copies are kept with their bytes 1`() {
        val photo: JsonObject = extracted.child("images")!!.child("photo")!!
        photo.string("name").shouldBe("logo")
        Base64.decode(photo.string("data")!!).decodeToString().shouldBe("bytes of photo")
    }

    /**
     * A screen whose title has a hotspot over it that links to the wide board of `Settings`, and
     * whose tag links back, in its label.
     */
    private val prototype: String =
        """
        {
          "name": "Prototype",
          "data": {
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["home", "settings"] },
                  "home": {
                    "id": "home",
                    "name": "Home [narrow]", "type": "frame", "x": 0, "y": 0, "width": 400, "height": 800,
                    "shapes": ["copy", "title", "hotspot"]
                  },
                  "copy": {
                    "id": "copy",
                    "name": "tag", "type": "frame", "componentId": "c-tag", "shapeRef": "m-tag",
                    "x": 10, "y": 10, "width": 80, "height": 32, "shapes": ["copy-label"]
                  },
                  "copy-label": {
                    "id": "copy-label",
                    "name": "label", "type": "text", "shapeRef": "m-label",
                    "x": 10, "y": 10, "width": 80, "height": 32,
                    "interactions": [{ "eventType": "click", "actionType": "prev-screen" }]
                  },
                  "title": { "id": "title", "name": "title", "type": "text", "x": 10, "y": 100, "width": 200, "height": 20 },
                  "hotspot": {
                    "id": "hotspot",
                    "name": "hotspot-1", "type": "rect", "x": 20, "y": 105, "width": 10, "height": 10,
                    "interactions": [{ "eventType": "click", "actionType": "navigate", "destination": "settings" }]
                  },
                  "settings": { "id": "settings", "name": "Settings [wide]", "type": "frame", "x": 500, "y": 0, "width": 1440, "height": 1024 }
                }
              }
            }
          }
        }
        """

    @Test
    fun `nobody clicks a hidden layer nor what is inside it 1`() {
        fun links(hidden: String): Pair<Int, List<String>> {
            fun link(id: String, more: String): String =
                """
                "$id": {
                  "id": "$id", "name": "$id", "type": "frame", "layout": "flex",
                  "layoutFlexDir": "row", $more
                  "interactions": [{ "eventType": "click", "actionType": "prev-screen" }]
                }
                """
            val screens: String =
                """
                {
                  "name": "Screens",
                  "data": { "pagesIndex": { "p": { "objects": {
                    "$root": { "shapes": ["home"] },
                    "home": {
                      "id": "home", "name": "Home [wide]", "type": "frame", "layout": "flex",
                      "layoutFlexDir": "column", "shapes": ["row"]
                    },
                    ${link("row", """"shapes": ["bell"], "hidden": ${hidden == "row"},""")},
                    ${link("bell", """"shapes": [], "hidden": ${hidden == "bell"},""")}
                  } } } }
                }
                """
            val json: String =
                PenpotScreensExtractor.extract(
                    screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                    libraryFile = library,
                    image = { id -> id.encodeToByteArray() },
                )
            val home: JsonObject =
                (Json.parseToJsonElement(json) as JsonObject).objects("screens").single()
            val notes: List<String> =
                PenpotScreenNotes.of(home.child("root")!!, "Home").values.flatten()
            return Regex(""""interactions"""").findAll(json).count() to notes
        }
        links(hidden = "").shouldBe(2 to emptyList())
        // What the screen leaves out is said
        links(hidden = "bell").shouldBe(1 to listOf("Home: `row › bell`"))
        links(hidden = "row").shouldBe(0 to listOf("Home: `row`"))
    }

    @Test
    fun `the links of the prototype are kept in the layers that they click 1`() {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(prototype)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val home: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject)
                .objects("screens")
                .first { it.string("screen") == "Home" }
                .child("root")!!
        // The hotspot links the layer under it
        val title: JsonObject = home.objects("children").first { it.string("name") == "title" }
        title
            .objects("interactions")
            .single()
            .toString()
            .shouldBe("""{"action":"navigate","screen":"Settings","width":"wide"}""")
        val label: JsonObject =
            home.objects("children").first { it.child("copy") != null }.objects("children").single()
        label.objects("interactions").single().toString().shouldBe("""{"action":"back"}""")
    }

    /**
     * A screen with a bar pinned to its bottom, which opens the overlay `Share (sheet)`, and the
     * overlay, whose button closes it.
     */
    private val overlays: String =
        """
        {
          "name": "Overlays",
          "data": {
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["home", "share"] },
                  "home": {
                    "id": "home",
                    "name": "Home [narrow]", "type": "frame", "x": 100, "y": 50, "width": 400, "height": 800,
                    "layout": "flex", "layoutFlexDir": "column", "shapes": ["bar"]
                  },
                  "bar": {
                    "id": "bar",
                    "name": "bar", "type": "frame", "x": 100, "y": 770, "width": 400, "height": 80,
                    "layoutItemAbsolute": true, "constraintsH": "leftright", "constraintsV": "bottom",
                    "interactions": [{ "eventType": "click", "actionType": "open-overlay", "destination": "share" }]
                  },
                  "share": {
                    "id": "share",
                    "name": "Share (sheet) [narrow]", "type": "frame", "x": 600, "y": 0, "width": 400, "height": 300,
                    "r1": 24, "r2": 24, "shapes": ["close"]
                  },
                  "close": {
                    "id": "close",
                    "name": "close", "type": "text", "x": 600, "y": 0, "width": 400, "height": 20,
                    "interactions": [{ "eventType": "click", "actionType": "close-overlay" }]
                  }
                }
              }
            }
          }
        }
        """

    @Test
    fun `the overlays are kept with the links that open and close them 1`() {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(overlays)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val screens: List<JsonObject> =
            (Json.parseToJsonElement(json) as JsonObject).objects("screens")
        val bar: JsonObject =
            screens
                .first { it.string("screen") == "Home" }
                .child("root")!!
                .objects("children")
                .single()
        bar.objects("interactions")
            .single()
            .toString()
            .shouldBe("""{"action":"open-overlay","screen":"Share (sheet)","width":"narrow"}""")
        val share: JsonObject =
            screens.first { it.string("screen") == "Share (sheet)" }.child("root")!!
        share.double("r1").shouldBe(24.0)
        share
            .objects("children")
            .single()
            .objects("interactions")
            .single()
            .toString()
            .shouldBe("""{"action":"close-overlay"}""")
    }

    @Test
    fun `a layer with an absolute position keeps its constraints and its distances 1`() {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(overlays)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val bar: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject)
                .objects("screens")
                .first { it.string("screen") == "Home" }
                .child("root")!!
                .objects("children")
                .single()
        bar.flag("absolute").shouldBe(true)
        bar.string("constraintsH").shouldBe("leftright")
        bar.string("constraintsV").shouldBe("bottom")
        bar.child("offsets").toString().shouldBe("""{"bottom":0,"left":0,"right":0,"top":720}""")
    }

    /**
     * A screen whose content goes under the bar pinned to its bottom, with a hotspot on the bar.
     */
    private val pinnedHotspot: String =
        """
        {
          "name": "Pinned",
          "data": {
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["home"] },
                  "home": {
                    "id": "home", "name": "Home [narrow]", "type": "frame",
                    "x": 0, "y": 0, "width": 400, "height": 800, "shapes": ["bar", "content", "hotspot"]
                  },
                  "bar": {
                    "id": "bar", "name": "bar", "type": "frame", "layoutItemAbsolute": true,
                    "x": 0, "y": 700, "width": 400, "height": 100
                  },
                  "content": {
                    "id": "content", "name": "content", "type": "frame",
                    "x": 0, "y": 0, "width": 400, "height": 800, "shapes": ["card"]
                  },
                  "card": { "id": "card", "name": "card", "type": "frame", "x": 0, "y": 600, "width": 400, "height": 200 },
                  "hotspot": {
                    "id": "hotspot", "name": "hotspot · tab", "type": "rect",
                    "x": 0, "y": 700, "width": 100, "height": 100,
                    "interactions": [{ "eventType": "click", "actionType": "prev-screen" }]
                  }
                }
              }
            }
          }
        }
        """

    @Test
    fun `a hotspot over a pinned layer links the pinned layer 1`() {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(pinnedHotspot)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val home: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject)
                .objects("screens")
                .single()
                .child("root")!!
        val bar: JsonObject = home.objects("children").first { it.string("name") == "bar" }
        bar.objects("interactions").single().toString().shouldBe("""{"action":"back"}""")
        home.toString().shouldNotContain("card\",\"interactions")
    }

    /** A screen with a board without a flex layout, a picture with a label pinned over it. */
    private val stacked: String =
        """
        {
          "name": "Stacked",
          "data": {
            "pagesIndex": {
              "p": {
                "objects": {
                  "$root": { "shapes": ["home"] },
                  "home": {
                    "id": "home", "name": "Home [narrow]", "type": "frame", "layout": "flex",
                    "x": 0, "y": 0, "width": 400, "height": 800, "shapes": ["card"]
                  },
                  "card": {
                    "id": "card", "name": "card", "type": "frame",
                    "x": 0, "y": 0, "width": 400, "height": 200, "shapes": ["label", "picture"]
                  },
                  "picture": {
                    "id": "picture", "name": "picture", "type": "frame", "constraintsH": "leftright",
                    "x": 0, "y": 0, "width": 400, "height": 200
                  },
                  "label": {
                    "id": "label", "name": "label", "type": "frame", "constraintsV": "bottom",
                    "x": 0, "y": 160, "width": 120, "height": 40
                  }
                }
              }
            }
          }
        }
        """

    @Test
    fun `the layers of a board without a flex layout keep their distances 1`() {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(stacked)),
                libraryFile = library,
                image = { ByteArray(0) },
            )
        val home: JsonObject =
            (Json.parseToJsonElement(json) as JsonObject)
                .objects("screens")
                .single { it.string("screen") == "Home" }
                .child("root")!!
        val card: JsonObject = home.objects("children").single()
        card.child("offsets").shouldBe(null)
        val label: JsonObject = card.objects("children").first { it.string("name") == "label" }
        label.string("constraintsV").shouldBe("bottom")
        label
            .child("offsets")
            .toString()
            .shouldBe("""{"bottom":0,"left":0,"right":280,"top":160}""")
    }
}
