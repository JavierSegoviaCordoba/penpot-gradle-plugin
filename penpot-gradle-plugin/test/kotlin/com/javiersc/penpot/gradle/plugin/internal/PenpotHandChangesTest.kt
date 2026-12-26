package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** What the copies change by hand of their component. */
internal class PenpotHandChangesTest {

    private fun json(code: String): JsonObject = Json.parseToJsonElement(code) as JsonObject

    /** `Cards / total`, a column with an icon and an amount, with [card] and [amount] changed. */
    private fun card(
        card: String = "",
        amount: String = "",
        color: String = "color.ink",
    ): String =
        """
        {
          "name": "total", "type": "frame", "width": 200, "height": 100, "layout": "flex",
          "layoutFlexDir": "column", "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
          "copy": { "component": "Cards / total", "group": "Cards" } $card,
          "children": [
            { "name": "icon", "type": "frame", "width": 24, "height": 24 },
            {
              "name": "amount", "type": "text", "width": 60, "height": 20,
              "appliedTokens": { "fill": "$color" } $amount
            }
          ]
        }
        """

    private val changes = PenpotHandChanges(mapOf("Cards / total" to listOf(json(card()))))

    private fun board(vararg cards: String): JsonObject =
        json(
            """
            {
              "name": "Home [wide]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "children": [${cards.joinToString()}]
            }
            """
        )

    private fun changesOf(copy: String): List<String> =
        changes.changes(board(copy)).flatten().map {
            "${it.layer.joinToString("/")} ${it.property}: ${it.main} -> ${it.copies}, ${it.isDrawn}"
        }

    @Test
    fun `a copy as its component changes nothing by hand 1`() {
        changesOf(card()).shouldBeEmpty()
        // The text, the size and the place of the copy are what a copy is for
        changesOf(card(card = """, "layoutItemMargin": { "m1": 8 }, "changed": ["size"]"""))
            .shouldBeEmpty()
    }

    @Test
    fun `where a copy puts the layers of its component is a change that the code lacks 1`() {
        changesOf(card(card = """, "layoutJustifyContent": "center""""))
            .shouldContainExactly(" alignment of its layers: at the top -> in the middle, false")
        changesOf(card(amount = """, "layoutItemAlignSelf": "end""""))
            .shouldContainExactly("amount alignment: at the start -> at the end, false")
        changesOf(card(amount = """, "layoutItemMargin": { "m1": 4, "m4": 0 }"""))
            .shouldContainExactly("amount margin: top 0 -> top 4, false")
        changesOf(card(amount = """, "layoutItemHSizing": "fill""""))
            .shouldContainExactly("amount size: has a width of its own -> fills the width, false")
    }

    @Test
    fun `an alignment that nobody sees is not a change 1`() {
        // A board that hugs its layers has no room to move them
        val hugs: String = """, "layoutItemVSizing": "auto""""
        changesOf(
                card(card = """$hugs, "layoutJustifyContent": "center"""")
                    .replaceFirst(
                        """"layoutItemVSizing": "fix"""",
                        """"hugs": true""",
                    )
            )
            .shouldBeEmpty()
        // As wide as its board
        changesOf(card(amount = """, "layoutItemAlignSelf": "end"""").replace("60", "200"))
            .shouldBeEmpty()
    }

    @Test
    fun `a copy that shows the end of a row that scrolls doesn't move its layers by hand 1`() {
        fun row(justify: String): String =
            card(card = """, "layoutJustifyContent": "$justify"""")
                .replace(""""layoutFlexDir": "column"""", """"layoutFlexDir": "row"""")
                .replace(""""width": 60""", """"width": 400""")
        fun changesOf(scrolls: Boolean): List<String> =
            PenpotHandChanges(
                    mains = mapOf("Cards / total" to listOf(json(row("start")))),
                    scrolls = { scrolls },
                )
                .changes(board(row("end")))
                .flatten()
                .map { it.property }
        changesOf(scrolls = true).shouldBeEmpty()
        changesOf(scrolls = false).shouldContainExactly("alignment of its layers")
    }

    @Test
    fun `a style that a copy changes is in the code, with its tokens 1`() {
        changesOf(card(amount = """, "changed": ["fill-group"]""", color = "color.accent"))
            .shouldContainExactly("amount color: color.ink -> color.accent, true")
        // Penpot can mark a style as changed with the one of the component
        changesOf(card(amount = """, "changed": ["fill-group"]""")).shouldBeEmpty()
    }

    @Test
    fun `the changes are counted by component and property, the most usual first 1`() {
        val colored: String =
            card(amount = """, "changed": ["fill-group"]""", color = "color.accent")
        val centered: String = card(card = """, "layoutJustifyContent": "center"""")
        // Where a copy puts its layers is a fault by itself
        PenpotHandChanges.groups(changes.changes(board(centered, colored, card(), colored)))
            .flatMap { listOf(it.sentence) + it.changes }
            .shouldContainExactly(
                "2 copies of `Cards / total` change the color by hand: put it in the component, or make a variant",
                "2 × `amount`: main color.ink, copies color.accent",
            )
    }
}
