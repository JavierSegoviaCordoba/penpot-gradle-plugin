package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The boards that are a state of another screen, as `Log in · Error [wide] @state`: the screen is
 * the name without its last part, or the one that `@state: Log in` says, and the state is the rest
 * of the name. A state is still generated as a screen of its own.
 */
internal object PenpotStates {

    /**
     * A state of a [screen], as the screen that [PenpotOverlayKind.screen] names, by its [name].
     */
    class State(
        /** The screen that it is a state of, as the keys of the boards name it. */
        val screen: String,
        /** The screen, as it is written in a `@navigate`, as `Log in`. */
        val screenName: String,
        /** The short name of the state, as `Error`: what a `@state` on a click says. */
        val name: String,
    )

    /**
     * The state that the board named [board], with the [marks] after its width, is, or null if it
     * isn't a state. A state with no screen in its name, as `Error`, has an empty [State.screen].
     */
    fun of(board: String, marks: List<String>): State? {
        val own: PenpotMarks = PenpotMarks.ofScreen(marks)
        if (!own.isState) return null
        val isOverlay: Boolean = PenpotOverlayKind.of(board) != null
        val plain: String = PenpotOverlayKind.withoutKind(board)
        val written: String = own.state?.takeIf(String::isNotBlank)?.trim().orEmpty()
        val screen: String = written.ifEmpty { plain.substringBeforeLast(Separator, "") }
        val name: String =
            if (screen.isEmpty()) plain
            else plain.removePrefix("$screen$Separator").takeIf { it != plain } ?: plain
        val key: String =
            when {
                screen.isEmpty() -> ""
                isOverlay -> PenpotOverlayKind.overlay(PenpotOverlayKind.withoutKind(screen))
                else -> screen
            }
        return State(screen = key, screenName = screen, name = name)
    }

    /** What the parts of the name of a screen are separated with. */
    private const val Separator: String = " · "
}

/**
 * What the design says about where its screens open from, apart from each click, which the
 * generation reads: every screen is opened by some click, or by the app from outside with `@entry`,
 * or is the state of another one; a state has a screen; and a state keeps the clicks that its
 * screen has.
 */
internal object PenpotNavigationRules {

    /** The faults, and the states that no click opens, which only inform. */
    class Result(val violations: List<PenpotScreenViolation>, val closedStates: List<String>)

    private val Opening: Set<String> = setOf("navigate", "open-overlay", "toggle-overlay")

    /** The screens file [root], with its links resolved: see [PenpotScreenLinks.resolved]. */
    fun check(root: JsonObject): Result {
        val screens: List<JsonObject> = root.objects("screens")
        val boards: Map<String, List<JsonObject>> = screens.groupBy {
            PenpotOverlayKind.screen(it.string("screen").orEmpty())
        }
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
        val entries: Set<String> =
            boards
                .filterValues { ofScreen ->
                    ofScreen.any { PenpotMarks.ofScreen(it.strings("marks")).isEntry }
                }
                .keys
        val openedBy: Map<String, Set<String>> = openers(screens)
        fun name(key: String): String = boards.getValue(key).first().string("screen").orEmpty()
        val violations: MutableList<PenpotScreenViolation> = mutableListOf()
        for (key: String in boards.keys) {
            if (key in states || key in entries || openedBy[key].orEmpty().any { it != key }) {
                continue
            }
            violations +=
                PenpotScreenViolation(
                    name(key),
                    PenpotScreenRule.Navigation,
                    "no click opens `${name(key)}`: link a click to it in the prototype, or write " +
                        "`${PenpotMarks.mark(PenpotMarks.Navigate, PenpotOverlayKind.withoutKind(name(key)))}` " +
                        "in the name of the layer that opens it. If the app opens it from outside, " +
                        "mark its board as `${boardMark(name(key), PenpotMarks.Entry)}`, and if it is " +
                        "a state of another screen, as `${boardMark(name(key), PenpotMarks.State)}`",
                )
        }
        for ((key: String, state: PenpotStates.State) in states) {
            if (state.screen.isEmpty() || state.screen !in boards) {
                violations +=
                    PenpotScreenViolation(
                        name(key),
                        PenpotScreenRule.Navigation,
                        if (state.screen.isEmpty()) {
                            "it is marked `${PenpotMarks.State}` and its name has no screen: " +
                                "write it as `<screen> · ${state.name}`, or mark it as " +
                                "`${PenpotMarks.mark(PenpotMarks.State, "<screen>")}`"
                        } else {
                            "it is a state of the screen `${state.screenName}`, which no file of " +
                                "the design has: rename its board after the name of its screen, " +
                                "or write the one that it is a state of, as " +
                                "`${PenpotMarks.mark(PenpotMarks.State, "<screen>")}`"
                        },
                    )
                continue
            }
            violations += lostClicks(name(key), boards.getValue(key), boards.getValue(state.screen))
        }
        val closed: List<String> =
            states.filterKeys { key -> openedBy[key].orEmpty().none { it != key } }.keys.map(::name)
        return Result(violations, closed)
    }

    /** `Home [wide] @entry`, how the board of a screen is marked. */
    private fun boardMark(screen: String, mark: String): String =
        "${PenpotOverlayKind.withoutKind(screen)} [wide] ${PenpotMarks.mark(mark)}"

    /** The screens that open each screen, by the screen that they open. */
    private fun openers(screens: List<JsonObject>): Map<String, Set<String>> {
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
                        "`${lost.names.joinToString(" › ")}` has no link nor mark, and the same " +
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
            click.string(PenpotScreenLinks.MarkKey)?.let { "has `$it`" }
                ?: when (click.string("action")) {
                    "back",
                    "close-overlay" -> "goes back"
                    else -> "links to `${click.string("screen")}`"
                }
        }
}
