package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotOverlayExits
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class PenpotOverlayExitsTest {

    private fun missing(name: String, interaction: String): String? =
        PenpotOverlayExits.missing(
            name,
            Json.parseToJsonElement(
                    """
                    {
                      "width": "wide",
                      "root": { "children": [{ "name": "header", "children": [
                        { "name": "x", "interactions": [$interaction] }
                      ] }] }
                    }
                    """
                )
                .jsonObject,
        )

    @Test
    fun `an overlay without a layer that closes it or goes to a screen is said 1`() {
        val message =
            "Share (panel) [wide]: nothing in it closes the panel or goes to a screen, so only a click outside, Escape and going back close it: give its close button the interaction `Close overlay`"
        missing("Share (panel)", "").shouldBe(message)
        missing("Share (panel)", """{ "action": "navigate", "screen": "Sent (panel)" }""")
            .shouldBe(message)
        missing("Share (panel)", """{ "action": "close-overlay" }""").shouldBe(null)
        missing("Share (panel)", """{ "action": "navigate", "screen": "Home" }""").shouldBe(null)
        missing("Home", "").shouldBe(null)
        missing("Sort (menu)", "").shouldBe(null)
    }

    @Test
    fun `the name of a close button is one of its words 1`() {
        PenpotOverlayExits.isCloseName(listOf("header", "button close")).shouldBe(true)
        PenpotOverlayExits.isCloseName(listOf("actions", "Cancel")).shouldBe(true)
        PenpotOverlayExits.isCloseName(listOf("close", "row")).shouldBe(false)
        PenpotOverlayExits.isCloseName(listOf("closed days")).shouldBe(false)
    }
}
