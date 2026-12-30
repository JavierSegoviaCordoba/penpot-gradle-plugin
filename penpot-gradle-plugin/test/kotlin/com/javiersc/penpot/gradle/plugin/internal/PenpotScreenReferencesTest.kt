package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The boards of the screens, as their references draw them. */
internal class PenpotScreenReferencesTest {

    private val screens: String =
        """
        {
          "screens": [{
            "screen": "Settings · Profile", "width": "narrow",
            "root": {
              "name": "Settings · Profile [narrow]", "type": "frame", "width": 390, "height": 843.99,
              "children": [{
                "name": "topbar", "type": "frame",
                "children": [{
                  "name": "System / status-bar", "type": "frame", "width": 390, "height": 62,
                  "copy": { "component": "System / status-bar", ${says(PenpotFact.SystemBar(PenpotSystemBar.Status))} }
                }]
              }, {
                "name": "System / home-bar", "type": "frame", "width": 390, "height": 34,
                "copy": { "component": "System / home-bar", ${says(PenpotFact.SystemBar(PenpotSystemBar.Navigation))} }
              }]
            }
          }, {
            "screen": "Settings · Profile", "width": "wide",
            "root": { "name": "Settings · Profile [wide]", "type": "frame", "width": 1440, "height": 1024 }
          }],
          "components": {},
          "images": {}
        }
        """

    @Test
    fun `the boards have their size and their system bars 1`() {
        PenpotScreenReferences.boards(parsed(screens))
            .shouldContainExactly(
                PenpotScreenBoard("Settings · Profile", "narrow", 390.0, 843.99, 62, 34),
                PenpotScreenBoard("Settings · Profile", "wide", 1440.0, 1024.0, 0, 0),
            )
        val board: PenpotScreenBoard = PenpotScreenReferences.boards(parsed(screens)).first()
        board.function.shouldBe("SettingsProfileScreen")
        board.pixels(2.0).shouldBe(780 to 1688)
        PenpotScreenReferences.path(board.width, board.function)
            .shouldBe("narrow/SettingsProfileScreen.png")
    }

    @Test
    fun `the boards of an overlay are its composable at each width 1`() {
        val overlay: String =
            """
            {
              "screens": [
                { "screen": "Share (dialog)", "width": "wide", "root": { "width": 600, "height": 415 } },
                { "screen": "Share (sheet)", "width": "narrow", "root": { "width": 390, "height": 584 } }
              ],
              "components": {},
              "images": {}
            }
            """
        PenpotScreenReferences.boards(parsed(overlay))
            .map { PenpotScreenReferences.path(it.width, it.function) }
            .shouldContainExactly("wide/ShareOverlay.png", "narrow/ShareOverlay.png")
    }

    @Test
    fun `the field that the design draws with the focus is known 1`() {
        fun field(
            name: String,
            state: String,
            hidden: Boolean = false,
            drawn: String = "focused",
        ): String =
            """
            { "name": "$name", "type": "frame", "hidden": $hidden,
              "copy": { "component": "Inputs / field", ${says(PenpotFact.Field(PenpotTextField.Plain), PenpotFact.Focused(PenpotStateVariant("state", drawn)))},
                        "properties": { "state": "$state" } } }
            """
        fun code(state: String): String =
            """
            { "name": "code", "type": "frame",
              "copy": { "component": "Inputs / code", ${says(PenpotFact.Field(PenpotTextField.Code))} },
              "children": [{ "name": "cell", "type": "frame",
                "copy": { "component": "Inputs / cell", "properties": { "state": "$state" } } }] }
            """
        fun focused(vararg layers: String): Int? =
            PenpotScreenReferences.focusedField(
                Json.parseToJsonElement("""{ "children": [${layers.joinToString()}] }""")
                    as JsonObject
            )
        focused(field("name", "default"), field("email", "focused")).shouldBe(1)
        focused(
                field("name", "focused", drawn = "typing"),
                field("email", "typing", drawn = "typing"),
            )
            .shouldBe(1)
        focused(code("active")).shouldBe(0)
        focused(field("name", "default"), code("filled")).shouldBe(null)
        // A field that isn't drawn isn't one of the screen, whatever its state is
        focused(field("name", "focused", hidden = true), code("active")).shouldBe(0)
    }
}
