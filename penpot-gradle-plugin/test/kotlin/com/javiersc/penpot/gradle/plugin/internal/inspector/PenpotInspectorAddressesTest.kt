package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class PenpotInspectorAddressesTest {

    @Test
    fun `a component is its main in the page that has it`() {
        addresses
            .component("Actions / tag")
            .shouldBe(
                "https://penpot.example.com/#/workspace" +
                    "?team-id=team&file-id=library&page-id=actions&board-id=tag-main"
            )
    }

    @Test
    fun `a component with variants is the board of all of them`() {
        addresses.component("Actions / button").shouldContain("&board-id=button-variants")
    }

    @Test
    fun `a component that is deleted isn't the one with its name`() {
        addresses.component("Actions / tag").shouldContain("&board-id=tag-main")
    }

    @Test
    fun `a screen has the board of each width in any page of any file`() {
        addresses
            .board("Orders", "narrow")
            .shouldContain("file-id=shop&page-id=one&board-id=orders")
        addresses
            .board("Orders", "wide")
            .shouldContain("file-id=shop&page-id=two&board-id=orders-w")
    }

    @Test
    fun `an overlay is without its kind and a file without a team opens too`() {
        addresses
            .board("Pay", "narrow")
            .shouldBe(
                "https://penpot.example.com/#/workspace?file-id=till&page-id=one&board-id=pay"
            )
    }

    @Test
    fun `what isn't in Penpot is said`() {
        shouldThrow<PenpotGenerationException> { addresses.component("Actions / other") }
            .message
            .shouldContain("`Actions / other`")
        shouldThrow<PenpotGenerationException> { addresses.board("Pay", "wide") }
            .message
            .shouldContain("`Pay [wide]`")
    }

    private val addresses =
        PenpotInspectorAddresses(
            server = "https://penpot.example.com/",
            files =
                places(
                    "library" to
                        json(
                            """
                            {"teamId": "team", "data": {"components": {
                              "1": {"name": "tag", "path": "Actions", "deleted": true,
                                "mainInstanceId": "old", "mainInstancePage": "actions"},
                              "2": {"name": "tag", "path": "Actions",
                                "mainInstanceId": "tag-main", "mainInstancePage": "actions"},
                              "3": {"name": "button", "path": "Actions",
                                "variantId": "button-variants",
                                "mainInstanceId": "button-large", "mainInstancePage": "actions"}
                            }}}
                            """
                        ),
                    "shop" to
                        file(
                            team = "\"teamId\": \"team\",",
                            "one" to mapOf("orders" to "Orders [narrow]", "note" to "Notes"),
                            "two" to mapOf("orders-w" to "Orders [wide]"),
                        ),
                    "till" to file(team = "", "one" to mapOf("pay" to "Pay (sheet) [narrow]")),
                ),
            library = "library",
            screens = listOf("shop", "till"),
        )

    private fun places(vararg files: Pair<String, JsonObject>): Map<String, PenpotFilePlaces> =
        files.associate { (id, file) ->
            id to PenpotFilePlaces.of(id, file)
        }

    /** A file with [pages], whose boards have a name by id. */
    private fun file(team: String, vararg pages: Pair<String, Map<String, String>>): JsonObject {
        val index: String = pages.joinToString { (page, boards) ->
            val ids: String = boards.keys.joinToString { "\"$it\"" }
            val layers: String =
                boards.entries.joinToString("") { (id, name) -> """, "$id": {"name": "$name"}""" }
            """"$page": {"objects": {
                "${PenpotScreensExtractor.RootId}": {"shapes": [$ids]}$layers}}"""
        }
        return json("""{$team "data": {"pagesIndex": {$index}}}""")
    }

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject
}
