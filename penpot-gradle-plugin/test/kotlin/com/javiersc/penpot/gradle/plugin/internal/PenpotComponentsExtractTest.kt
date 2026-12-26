package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class PenpotComponentsExtractTest {

    /**
     * A file with `Navigation / sidebar`, whose main hides its `subtitle`, and `Navigation /
     * shell`, with a copy of the sidebar that shows it.
     */
    private val file: String =
        """
        {
          "data": {
            "components": {
              "c-sidebar": { "name": "sidebar", "path": "Navigation", "mainInstanceId": "m-sidebar", "mainInstancePage": "p" },
              "c-shell": { "name": "shell", "path": "Navigation", "mainInstanceId": "m-shell", "mainInstancePage": "p" }
            },
            "pagesIndex": {
              "p": {
                "objects": {
                  "m-sidebar": { "name": "sidebar", "type": "frame", "shapes": ["m-subtitle", "m-logo"] },
                  "m-logo": { "name": "logo", "type": "text" },
                  "m-subtitle": { "name": "subtitle", "type": "text", "hidden": true },
                  "m-shell": { "name": "shell", "type": "frame", "shapes": ["s-sidebar"] },
                  "s-sidebar": {
                    "name": "sidebar", "type": "frame", "componentId": "c-sidebar",
                    "shapeRef": "m-sidebar", "shapes": ["s-subtitle", "s-logo"]
                  },
                  "s-logo": { "name": "logo", "type": "text", "shapeRef": "m-logo" },
                  "s-subtitle": { "name": "subtitle", "type": "text", "shapeRef": "m-subtitle" }
                }
              }
            }
          }
        }
        """

    private val components: JsonObject by lazy {
        val extracted = Json.parseToJsonElement(PenpotComponents.extract(file)) as JsonObject
        extracted["components"] as JsonObject
    }

    private fun root(component: String): JsonObject =
        ((components[component] as JsonArray).single() as JsonObject)["root"] as JsonObject

    private fun JsonObject.children(): List<JsonObject> =
        (this["children"] as JsonArray).map { it as JsonObject }

    @Test
    fun `a layer hidden in a main is kept as hidden 1`() {
        root("Navigation / sidebar").children().map { it["name"] to it["hidden"] } shouldBe
            listOf(JsonPrimitive("logo") to null, JsonPrimitive("subtitle") to JsonPrimitive(true))
    }

    @Test
    fun `a copy that shows a layer hidden in its main says it 1`() {
        root("Navigation / shell").children().single()["layers"] shouldBe
            JsonArray(
                listOf(
                    JsonObject(
                        mapOf("name" to JsonPrimitive("subtitle"), "shown" to JsonPrimitive(true))
                    )
                )
            )
    }

    /** `Cards / card` has copies of `Cards / thumb`, whose main has a photo as large as it. */
    @Test
    fun `a copy says the resized photos that cover their board 1`() {
        fun copy(name: String, size: Int, photo: Int, showContent: Boolean): String =
            """
            "$name": {
              "name": "$name", "type": "frame", "componentId": "c-thumb", "shapeRef": "m-thumb",
              "width": $size, "height": $size, "showContent": $showContent, "shapes": ["$name-photo"]
            },
            "$name-photo": {
              "name": "photo", "type": "frame", "componentId": "c-place", "shapeRef": "m-photo",
              "parentId": "$name", "width": $photo, "height": $photo
            }
            """
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-place": { "name": "place", "path": "Images", "mainInstanceId": "m-place", "mainInstancePage": "p" },
                  "c-thumb": { "name": "thumb", "path": "Cards", "mainInstanceId": "m-thumb", "mainInstancePage": "p" },
                  "c-card": { "name": "card", "path": "Cards", "mainInstanceId": "m-card", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-place": { "name": "place", "type": "frame", "width": 600, "height": 600 },
                      "m-thumb": { "name": "thumb", "type": "frame", "width": 64, "height": 64, "shapes": ["m-photo"] },
                      "m-photo": {
                        "name": "photo", "type": "frame", "componentId": "c-place", "shapeRef": "m-place",
                        "parentId": "m-thumb", "width": 64, "height": 64
                      },
                      "m-card": {
                        "name": "card", "type": "frame", "shapes": ["clipped", "same", "larger"]
                      },
                      ${copy("clipped", size = 56, photo = 80, showContent = false)},
                      ${copy("same", size = 56, photo = 56, showContent = true)},
                      ${copy("larger", size = 56, photo = 80, showContent = true)}
                    }
                  }
                }
              }
            }
            """
        val card: PenpotComponent =
            PenpotComponents.parse(PenpotComponents.extract(file)).single {
                it.name == "Cards / card"
            }
        card.variants.single().root.children.associate { copy ->
            copy.name to copy.layers.single { it.name == "photo" }.covers
        } shouldBe mapOf("clipped" to true, "same" to true, "larger" to false)
    }

    /** What the drawing of `<path> / place` can't draw, with [shadow] in its board or in a layer. */
    private fun unsupported(path: String, root: String = "", layer: String = ""): List<String> {
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-place": { "name": "place", "path": "$path", "mainInstanceId": "m-place", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-place": { "name": "place", "type": "frame", "width": 60, "height": 60, "shapes": ["sun"] $root },
                      "sun": {
                        "name": "sun", "type": "rect", "parentId": "m-place", "x": 0, "y": 0,
                        "width": 20, "height": 20, "fills": [{ "fillColor": "#ffcc00", "fillOpacity": 1 }] $layer
                      }
                    }
                  }
                }
              }
            }
            """
        val drawn: PenpotDrawings =
            PenpotComponents.parseDrawings(PenpotComponents.extract(file))
        return (drawn.icons + drawn.images).flatMap { it.drawings }.flatMap { it.unsupported }
    }

    @Test
    fun `the shadow around an image is of its copies and not of its drawing 1`() {
        fun shadow(style: String): String =
            ", \"shadow\": [{ \"style\": \"$style\", \"offsetX\": 0, \"offsetY\": 4, \"blur\": 12, " +
                "\"spread\": 0, \"color\": { \"color\": \"#80709f\", \"opacity\": 0.6 } }]"
        unsupported("Images", root = shadow("drop-shadow")) shouldBe emptyList()
        fun problem(layer: String): List<String> =
            listOf("layer `$layer` has a shadow, which a vector can't draw: remove it")
        unsupported("Images", root = shadow("inner-shadow")) shouldBe problem("place")
        unsupported("Images", layer = shadow("drop-shadow")) shouldBe problem("sun")
        unsupported("Icons", root = shadow("drop-shadow")) shouldBe problem("place")
    }

    /** The fills of a path without one of its own, with its [attributes], in a group. */
    private fun inherited(group: String, attributes: String): List<Pair<String?, Double>> {
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-place": { "name": "place", "path": "Images", "mainInstanceId": "m-place", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-place": { "name": "place", "type": "frame", "width": 60, "height": 60, "shapes": ["art"] },
                      "art": { "name": "art", "type": "group", "parentId": "m-place", "shapes": ["window"] $group },
                      "window": {
                        "name": "window", "type": "rect", "parentId": "art", "x": 0, "y": 0,
                        "width": 20, "height": 20, "fills": [], "svgAttrs": { $attributes }
                      }
                    }
                  }
                }
              }
            }
            """
        return PenpotComponents.parseDrawings(PenpotComponents.extract(file))
            .images
            .flatMap { it.drawings }
            .flatMap { it.layers }
            .filterIsInstance<PenpotDrawnPath>()
            .mapNotNull { it.fill }
            .map { it.color to it.opacity }
    }

    @Test
    fun `a shape without a fill is painted with the one of its group, as in Penpot 1`() {
        val svg = ", \"svgAttrs\": { \"width\": \"60\" }"
        val blue = ", \"svgAttrs\": { \"fill\": \"#0000ff\", \"fillOpacity\": \"0.5\" }"
        val opacity = "\"fillOpacity\": \".18\""
        inherited(group = "", attributes = opacity) shouldBe emptyList()
        inherited(group = svg, attributes = "\"fill\": \"none\"") shouldBe emptyList()
        inherited(group = svg, attributes = opacity).map { it.second } shouldBe listOf(1.0)
        inherited(group = blue, attributes = opacity).map { it.second } shouldBe listOf(0.5)
    }

    /** The copy of `Inputs / button` in `Cards / card`, with the effects of both and of a layer. */
    private fun button(copy: String = "", main: String = "", layer: String = ""): PenpotShape {
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-button": { "name": "button", "path": "Inputs", "mainInstanceId": "m-button", "mainInstancePage": "p" },
                  "c-card": { "name": "card", "path": "Cards", "mainInstanceId": "m-card", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-button": { "name": "button", "type": "frame", "shapes": ["m-glow"] $main },
                      "m-glow": { "name": "glow", "type": "frame", "opacity": 0.5 },
                      "m-card": { "name": "card", "type": "frame", "shapes": ["next"] },
                      "next": {
                        "name": "next", "type": "frame", "componentId": "c-button",
                        "shapeRef": "m-button", "shapes": ["next-glow"] $copy
                      },
                      "next-glow": { "name": "glow", "type": "frame", "shapeRef": "m-glow", "opacity": 0.5 $layer }
                    }
                  }
                }
              }
            }
            """
        return PenpotComponents.parse(PenpotComponents.extract(file))
            .single { it.name == "Cards / card" }
            .variants
            .single()
            .root
            .children
            .single()
    }

    @Test
    fun `a copy says the opacity and the blur that its main doesn't have 1`() {
        button().run {
            opacity shouldBe 1.0
            layerEffects shouldBe emptyList()
        }
        val token = "\"appliedTokens\": { \"opacity\": \"opacity.disabled\" }"
        button(copy = ", \"opacity\": 0.38, $token").run {
            opacity shouldBe 0.38
            tokens["opacity"] shouldBe "opacity.disabled"
            mainEffects shouldBe null
        }
        // Its component draws it
        button(copy = ", \"opacity\": 0.38", main = ", \"opacity\": 0.38").opacity shouldBe 1.0
        button(main = ", \"opacity\": 0.38").mainEffects shouldBe "the opacity"
        val blur = "\"blur\": { \"type\": \"layer-blur\", \"value\": 4, \"hidden\": false }"
        button(copy = ", $blur").blur?.value shouldBe 4.0
        button(layer = ", $blur").layerEffects shouldBe listOf("the blur of `glow`")
    }

    /** `Cards / card` has a copy of `Inputs / check`, whose label wraps in it. */
    @Test
    fun `a copy says the texts that have more lines than in their main 1`() {
        fun label(height: Int): String =
            """
            "type": "text", "name": "label", "height": $height, "content": { "children": [{ "children": [
              { "text": "A label", "fontSize": "10", "lineHeight": "1.2" }
            ] }] }
            """
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-check": {
                    "name": "check", "path": "Inputs", "mainInstanceId": "m-check", "mainInstancePage": "p",
                    "variantProperties": [{ "name": "checked", "value": "yes" }]
                  },
                  "c-card": { "name": "card", "path": "Cards", "mainInstanceId": "m-card", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-check": { "name": "check", "type": "frame", "shapes": ["m-label"] },
                      "m-label": { ${label(height = 12)} },
                      "m-card": { "name": "card", "type": "frame", "shapes": ["terms", "offers"] },
                      "terms": {
                        "name": "terms", "type": "frame", "componentId": "c-check", "shapeRef": "m-check",
                        "shapes": ["terms-label"]
                      },
                      "terms-label": { "shapeRef": "m-label", ${label(height = 24)} },
                      "offers": {
                        "name": "offers", "type": "frame", "componentId": "c-check", "shapeRef": "m-check",
                        "shapes": ["offers-label"]
                      },
                      "offers-label": { "shapeRef": "m-label", ${label(height = 12)} }
                    }
                  }
                }
              }
            }
            """
        val json: String = PenpotComponents.extract(file)
        val card: PenpotComponent =
            PenpotComponents.parse(json).single { it.name == "Cards / card" }
        val copies: List<PenpotShape> = card.variants.single().root.children
        copies.associate { it.name to PenpotTextLines.ofCopy(it.wrappedTexts, card.name) } shouldBe
            mapOf(
                "offers" to emptyList(),
                "terms" to
                    listOf(
                        PenpotWrappedText(
                            component = "Inputs / check",
                            properties = mapOf("checked" to "yes"),
                            layer = "label",
                            lines = 2,
                            place = "Cards / card",
                        )
                    ),
            )
    }

    /** `Cards / line` has a copy of `Inputs / select` that is narrower and has another height. */
    @Test
    fun `the width that a layer of a copy fills isn't one that it changes 1`() {
        fun field(name: String, ref: String, width: Int, height: Int): String =
            """
            "$name": {
              "name": "field", "type": "frame", $ref "width": $width, "height": $height,
              "layoutItemHSizing": "fill", "layoutItemVSizing": "fix",
              "appliedTokens": { "height": "size.$height" }
            }
            """
        val file: String =
            """
            {
              "data": {
                "components": {
                  "c-select": { "name": "select", "path": "Inputs", "mainInstanceId": "m-select", "mainInstancePage": "p" },
                  "c-line": { "name": "line", "path": "Cards", "mainInstanceId": "m-line", "mainInstancePage": "p" }
                },
                "pagesIndex": {
                  "p": {
                    "objects": {
                      "m-select": { "name": "select", "type": "frame", "width": 320, "height": 56, "shapes": ["m-field"] },
                      ${field("m-field", "", width = 320, height = 56)},
                      "m-line": { "name": "line", "type": "frame", "shapes": ["l-select"] },
                      "l-select": {
                        "name": "select", "type": "frame", "componentId": "c-select", "shapeRef": "m-select",
                        "width": 298, "height": 48, "shapes": ["l-field"]
                      },
                      ${field("l-field", "\"shapeRef\": \"m-field\",", width = 298, height = 48)}
                    }
                  }
                }
              }
            }
            """
        val extracted = Json.parseToJsonElement(PenpotComponents.extract(file)) as JsonObject
        val line: JsonObject =
            ((extracted["components"] as JsonObject)["Cards / line"] as JsonArray).single()
                as JsonObject
        val layers = (line["root"] as JsonObject).children().single()["layers"] as JsonArray
        fun size(width: Int, height: Int) =
            JsonObject(mapOf("width" to JsonPrimitive(width), "height" to JsonPrimitive(height)))
        with(layers.single() as JsonObject) {
            this["size"] shouldBe size(width = 298, height = 48)
            this["mainSize"] shouldBe size(width = 298, height = 56)
        }
    }
}
