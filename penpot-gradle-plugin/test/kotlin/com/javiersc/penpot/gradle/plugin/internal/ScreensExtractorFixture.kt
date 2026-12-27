package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The files of Penpot of [PenpotScreensExtractorTest]. */
internal object ScreensExtractorFixture {

    val root: String = "00000000-0000-0000-0000-000000000000"

    /**
     * A library with the component `Inputs / tag`, whose main has the text `label` and a hidden
     * copy of the icon `check`, `icon`, and the icons `check` and `arrow`.
     */
    val library: String =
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
    val screens: String =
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

    val extracted: JsonObject by lazy {
        val json: String =
            PenpotScreensExtractor.extract(
                screenFiles = listOf(PenpotScreensExtractor.Source(screens)),
                libraryFile = library,
                image = { id -> "bytes of $id".encodeToByteArray() },
            )
        Json.parseToJsonElement(json) as JsonObject
    }

    /** A frame with a color and a border of 1 with tokens, and its values, which a theme gives. */
    fun chip(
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
    fun chipInRow(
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

    val swap: String = "\"swap-slot-m-status\", \"name-group\""

    /**
     * A screen whose title has a hotspot over it that links to the wide board of `Settings`, and
     * whose tag links back, in its label.
     */
    val prototype: String =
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

    /**
     * A screen with a bar pinned to its bottom, which opens the overlay `Share (sheet)`, and the
     * overlay, whose button closes it.
     */
    val overlays: String =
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

    /**
     * A screen whose content goes under the bar pinned to its bottom, with a hotspot on the bar.
     */
    val pinnedHotspot: String =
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

    /** A screen with a board without a flex layout, a picture with a label pinned over it. */
    val stacked: String =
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
}
