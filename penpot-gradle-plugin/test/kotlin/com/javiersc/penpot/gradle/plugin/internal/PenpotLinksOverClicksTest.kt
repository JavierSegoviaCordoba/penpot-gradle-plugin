package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotLinksOverClicks
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class PenpotLinksOverClicksTest {

    private val link: String = """"interactions": [{ "action": "navigate", "screen": "Order" }]"""

    private fun links(bar: String, vararg buttons: String): List<String> =
        PenpotLinksOverClicks.of(
            name = "Orders",
            board =
                Json.parseToJsonElement(
                        """
                        {
                          "width": "wide",
                          "root": { "children": [{ "name": "days", $bar "children": [
                            { "name": "label", "type": "text" },
                            { "name": "arrows", "children": [${buttons.joinToString()}] }
                          ] }] }
                        }
                        """
                    )
                    .jsonObject,
            isClicked = { it.child("copy")?.string("component") == "Inputs / button" },
        )

    private val back: String = """{ "name": "back", $link }"""

    private fun next(component: String): String =
        """{ "name": "next", "copy": { "component": "$component" } }"""

    @Test
    fun `a link over several clicked layers says where it goes 1`() {
        val message =
            "Orders [wide]: `days` has a link over other clicked layers, `back` and `next`: put the link only in the layer that opens it, or its hover covers all of them"
        links("$link,", back, next("Inputs / button")).shouldBe(listOf(message))
        links("", back, next("Inputs / button")).shouldBe(emptyList())
        // A row that is clicked whole may have a button
        links("$link,", back, next("Inputs / tag")).shouldBe(emptyList())
        links("$link,", back, """{ "name": "next", "hidden": true, $link }""").shouldBe(emptyList())
        // The clicks of the layers of a component are the ones of its code
        links(
                """$link, "copy": { "component": "Lists / days" },""",
                back,
                next("Inputs / button"),
            )
            .shouldBe(emptyList())
    }
}
