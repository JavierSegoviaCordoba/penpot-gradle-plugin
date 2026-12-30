package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliFaultKind
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** A value without a token that `penpot-cli` finds too is told once, by its layer and property. */
internal class PenpotToldFaultsTest {

    @Test
    fun `a fault that penpot-cli tells too isn't told twice 1`() {
        val color = PenpotLayerProperty("dot", "color")
        val design: PenpotCheckedDesign = design(fault("a", color))
        design.asFaults("Library", told = setOf(color)).shouldBeEmpty()
        // Another layer with the same name, and another property of the same one, are other faults
        design
            .asFaults("Library", told = setOf(PenpotLayerProperty("dot-2", "color")))
            .size
            .shouldBe(1)
        design.asFaults("Library", told = setOf(PenpotLayerProperty("dot", "gap"))).size.shouldBe(1)
    }

    @Test
    fun `a fault of several variants stays until penpot-cli tells all of them 1`() {
        val one = PenpotLayerProperty("one", "color")
        val two = PenpotLayerProperty("two", "color")
        val design: PenpotCheckedDesign = design(fault("a", one, two))
        design.asFaults("Library", told = setOf(one)).size.shouldBe(1)
        design.asFaults("Library", told = setOf(one, two)).shouldBeEmpty()
    }

    @Test
    fun `a fault of something else always stays 1`() {
        design(fault("a"))
            .asFaults("Library", told = setOf(PenpotLayerProperty("a", "color")))
            .size
            .shouldBe(1)
    }

    @Test
    fun `a value without a token has the name that penpot-cli gives to its property 1`() {
        fun property(value: String): List<String> =
            PenpotRawValues.faults(
                    Json.parseToJsonElement(value) as JsonObject,
                    PenpotTokenHints(PenpotTokens.parse("{}")),
                )
                .map { it.property }
        property("""{ "fill": { "value": "#ff0000" } }""").shouldContainExactly("color")
        property("""{ "strokeColor": { "value": "#ff0000" } }""").shouldContainExactly("line-color")
        property("""{ "rowGap": { "value": 3 } }""").shouldContainExactly("gap")
        property("""{ "p1": { "value": 3 } }""").shouldContainExactly("padding")
        property("""{ "m1": { "value": 3 } }""").shouldContainExactly("margin")
        property("""{ "r1": { "value": 3 } }""").shouldContainExactly("corners")
    }

    @Test
    fun `each kind of fault of penpot-cli is read 1`() {
        val kinds: List<CliFaultKind> =
            Json.decodeFromString(
                """
                [ { "type": "without-token", "property": "color" },
                  { "type": "token-value", "property": "corners" },
                  { "type": "lost-token", "property": "width" },
                  { "type": "own-value", "property": "gap" }, { "type": "line-width" },
                  { "type": "out-of-box" }, { "type": "lost-piece" }, { "type": "no-theme" },
                  { "type": "rule", "rule": "text-without-kind" } ]
                """
            )
        kinds.shouldContainExactly(
            CliFaultKind.WithoutToken("color"),
            CliFaultKind.TokenValue("corners"),
            CliFaultKind.LostToken("width"),
            CliFaultKind.OwnValue("gap"),
            CliFaultKind.LineWidth,
            CliFaultKind.OutOfBox,
            CliFaultKind.LostPiece,
            CliFaultKind.NoTheme,
            CliFaultKind.Rule("text-without-kind"),
        )
    }

    private fun fault(layer: String, vararg withoutToken: PenpotLayerProperty): PenpotDesignFault =
        PenpotDesignFault(
            app = PenpotDesignFault.Components,
            flow = "cards",
            owner = "Cards / trip",
            layer = listOf(layer),
            rule = PenpotScreenRule.Tokens.name,
            message = "It has no token",
            withoutToken = withoutToken.toSet(),
        )

    private fun design(vararg faults: PenpotDesignFault): PenpotCheckedDesign =
        PenpotCheckedDesign(
            faults = faults.toList(),
            consequences = emptyList(),
            boards = emptyList(),
            components = emptyList(),
            unfinished = emptySet(),
            ignored = emptyList(),
            doubts = emptyMap(),
        )
}
