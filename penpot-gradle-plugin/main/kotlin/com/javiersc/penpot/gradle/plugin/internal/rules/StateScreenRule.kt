package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenLinks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotStates
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.said
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** A state has a screen, and keeps the clicks that its screen has. */
internal object StateScreenRule : PenpotRule<PenpotNavigationGraph, PenpotScreenViolation> {

    override val id: String = "state-screen"

    override fun check(subject: PenpotNavigationGraph): List<PenpotScreenViolation> =
        subject.states.entries.flatMap { (key, state) ->
            if (state.screen.isEmpty() || state.screen !in subject.boards) {
                listOf(withoutScreen(subject.name(key), state))
            } else {
                lostClicks(
                    subject.name(key),
                    subject.boards.getValue(key),
                    subject.boards.getValue(state.screen),
                )
            }
        }

    private fun withoutScreen(board: String, state: PenpotStates.State): PenpotScreenViolation =
        PenpotScreenViolation(
            board,
            PenpotScreenRule.Navigation,
            if (state.screen.isEmpty()) {
                "it is a state and its name has no screen: " +
                    "write it as `<screen> · ${state.name}`, or say " +
                    "`${PenpotMarks.said(PenpotMarks.State, "<screen>")}`"
            } else {
                "it is a state of the screen `${state.screenName}`, which no file of " +
                    "the design has: rename its board after the name of its screen, " +
                    "or say the one that it is a state of, as " +
                    "`${PenpotMarks.said(PenpotMarks.State, "<screen>")}`"
            },
        )

    /**
     * The clicks that the screen [base] has, in the layers that the board [state] draws too, and
     * that the state doesn't have: a copied board often loses them. Each width is compared with the
     * same one of the screen.
     */
    private fun lostClicks(
        state: String,
        states: List<JsonObject>,
        base: List<JsonObject>,
    ): List<PenpotScreenViolation> {
        val out: MutableList<PenpotScreenViolation> = mutableListOf()
        for (board: JsonObject in states) {
            val width: String = board.string("width").orEmpty()
            val ofScreen: JsonObject = base.firstOrNull { it.string("width") == width } ?: continue
            val before: Map<String, Placed> = placed(ofScreen.child("root") ?: continue)
            val now: Map<String, Placed> = placed(board.child("root") ?: continue)
            for ((key: String, layer: Placed) in before) {
                val lost: Placed = now[key] ?: continue
                if (clicks(layer.layer).isEmpty() || clicks(lost.layer).isNotEmpty()) continue
                out +=
                    PenpotScreenViolation(
                        "$state [$width]",
                        PenpotScreenRule.Navigation,
                        "`${lost.names.joinToString(" › ")}` goes nowhere, and the same " +
                            "layer of `${ofScreen.string("screen")}` ${describe(layer.layer)}: a " +
                            "state keeps the clicks of its screen, so give it the same one",
                        layer = lost.names,
                    )
            }
        }
        return out
    }

    /** A layer of a board, by its place: its names from the board, with the order of each one. */
    private class Placed(val names: List<String>, val layer: JsonObject)

    /** The layers of a board that are seen: nobody clicks a hidden one. */
    private fun placed(root: JsonObject): Map<String, Placed> {
        val out: MutableMap<String, Placed> = linkedMapOf()
        fun visit(layer: JsonObject, names: List<String>, key: String) {
            val seen: MutableMap<String, Int> = mutableMapOf()
            for (child: JsonObject in layer.objects("children")) {
                val name: String = child.string("name").orEmpty()
                val order: Int = seen.merge(name, 1, Int::plus)!! - 1
                if (child.flag("hidden") == true) continue
                val place: String = "$key/$name#$order"
                out[place] = Placed(names + name, child)
                visit(child, names + name, place)
            }
        }
        visit(root, emptyList(), "")
        return out
    }

    private fun clicks(layer: JsonObject): List<JsonObject> =
        layer.objects("interactions").filter { it.string("event") == null }

    /** What the clicks of a layer do, as "has `@action: pays`" or "links to `Orders`". */
    private fun describe(layer: JsonObject): String =
        clicks(layer).joinToString(" and ") { click ->
            click.string(PenpotScreenLinks.MarkKey)?.let { "has `${PenpotMarks.said(it)}`" }
                ?: when (click.string("action")) {
                    "back",
                    "close-overlay" -> "goes back"
                    else -> "links to `${click.string("screen")}`"
                }
        }
}
