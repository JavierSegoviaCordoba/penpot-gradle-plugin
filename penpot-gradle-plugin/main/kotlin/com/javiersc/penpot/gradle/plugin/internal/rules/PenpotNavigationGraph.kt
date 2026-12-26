package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenLinks
import com.javiersc.penpot.gradle.plugin.internal.PenpotStates
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonObject

/**
 * Where the screens of the screens file open from, apart from each click, which the generation
 * reads: with its links resolved, see [PenpotScreenLinks.resolved].
 */
internal class PenpotNavigationGraph(root: JsonObject) {

    private val screens: List<JsonObject> = root.objects("screens")

    /** The boards of each screen. */
    val boards: Map<String, List<JsonObject>> = screens.groupBy {
        PenpotOverlayKind.screen(it.string("screen").orEmpty())
    }

    /** The ones that are a state of another screen. */
    val states: Map<String, PenpotStates.State> =
        boards
            .mapNotNull { (key, ofScreen) ->
                ofScreen
                    .firstNotNullOfOrNull {
                        PenpotStates.of(it.string("screen").orEmpty(), it.strings("marks"))
                    }
                    ?.let { key to it }
            }
            .toMap()

    /** The ones that the app opens from outside, with `@entry`. */
    val entries: Set<String> =
        boards
            .filterValues { ofScreen ->
                ofScreen.any { PenpotMarks.ofScreen(it.strings("marks")).isEntry }
            }
            .keys

    private val openedBy: Map<String, Set<String>> = openers()

    fun name(key: String): String = boards.getValue(key).first().string("screen").orEmpty()

    /** Some click of another screen opens the screen [key]. */
    fun isOpened(key: String): Boolean = openedBy[key].orEmpty().any { it != key }

    /** The states that no click opens, which only inform. */
    val closedStates: List<String>
        get() = states.filterKeys { !isOpened(it) }.keys.map(::name)

    /** The screens that open each screen, by the screen that they open. */
    private fun openers(): Map<String, Set<String>> {
        val out: MutableMap<String, MutableSet<String>> = mutableMapOf()
        for (board: JsonObject in screens) {
            val from: String = PenpotOverlayKind.screen(board.string("screen").orEmpty())
            fun visit(layer: JsonObject) {
                layer
                    .objects("interactions")
                    .filter {
                        it.string("event") == null &&
                            PenpotScreenLinks.ProblemKey !in it &&
                            it.string("action") in Opening
                    }
                    .mapNotNull { it.string("screen") }
                    .forEach { out.getOrPut(PenpotOverlayKind.screen(it), ::mutableSetOf) += from }
                layer.objects("children").forEach(::visit)
            }
            board.child("root")?.let(::visit)
        }
        return out
    }

    private companion object {
        val Opening: Set<String> = setOf("navigate", "open-overlay", "toggle-overlay")
    }
}
