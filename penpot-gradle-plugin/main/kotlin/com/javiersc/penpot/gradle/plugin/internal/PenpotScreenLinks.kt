package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The name of a layer, of any type, with the marks that say where a click on it goes, or why it
 * goes nowhere, as `pay @navigate: Payments · Card`, `pay @navigate: Orders @state: Paid`,
 * `help @external: Help center`, `language @missing: Account · Language` or `resend @action: sends
 * a new code`. The [name] is the one without them, with its other marks: they are links, as the
 * ones of the prototype, so nothing else reads them. A free text goes up to the next mark.
 */
internal class PenpotLinkMarks(layerName: String) {

    /** The layer name without its links, as `pay`. */
    val name: String

    /** Each link as it is written, as `@navigate: Payments · Card`. */
    val marks: List<String> = Mark.findAll(layerName).map { it.value.trim() }.toList()

    init {
        name = if (marks.isEmpty()) layerName else layerName.replace(Mark, "").trim()
    }

    private companion object {
        /** A link, up to the next mark: the name of a screen can have anything but an `@`. */
        val Mark: Regex =
            Regex(
                """(?:^|\s+)@(?:${PenpotMarkSets.ClickMarks.joinToString("|")})\s*(?=:|$|\s@)(?::(?:(?!\s@).)*)?""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
    }
}

/**
 * The marks that say where a click goes, which go to a screen of any page of any file of the
 * design, as `@navigate: Payments · Card`, since the prototype of Penpot only links the boards of
 * one page, or why it goes nowhere. The extractor writes each one as an interaction, `{"action":
 * "navigate", "mark": "@navigate: Payments · Card", "screen": "Payments · Card"}`, and [resolved]
 * looks for its board in all the files, so the rest of the generation reads them as the links of
 * the prototype. The others are `{"action": "external", "name": "Google"}`, `{"action": "missing"}`
 * and `{"action": "app", "text": "sends a code"}`: they are not links, and say what the click is
 * instead. `@state` goes next to a `@navigate`, and [resolved] folds it in.
 */
internal object PenpotScreenLinks {

    /** The key of a link with the mark that it is written with, null for one of the prototype. */
    const val MarkKey: String = "mark"

    /** The key of a link with why it goes nowhere. */
    const val ProblemKey: String = "problem"

    /** The key of a link of the annotation of a main, which any other link of a copy replaces. */
    const val OfMainKey: String = "ofMain"

    /** The action of the click that leaves the app: it has a `name`, and may have a link back. */
    const val External: String = "external"

    /** The action of the click that goes to a screen that isn't drawn yet. */
    const val Missing: String = "missing"

    /** The action of the click that is custom behaviour of the app, with its `text`. */
    const val App: String = "app"

    private const val NavigateAction: String = "navigate"

    private const val StateAction: String = "state"

    /** The actions of the clicks that aren't a link: they say what the click is instead. */
    val Markers: Set<String> = setOf(External, Missing, App)

    /** The links that a [mark] of the name of a layer is, as its interactions. */
    fun interaction(mark: String): JsonObject {
        val key: String = mark.removePrefix("@").substringBefore(":").trim().lowercase()
        val value: String = mark.substringAfter(":", missingDelimiterValue = "").trim()
        fun entry(name: String, optional: Boolean = false): Map<String, JsonElement> =
            if (optional && value.isEmpty()) emptyMap() else mapOf(name to JsonPrimitive(value))
        fun interaction(action: String, entries: Map<String, JsonElement>): JsonObject =
            JsonObject(
                mapOf("action" to JsonPrimitive(action), MarkKey to JsonPrimitive(mark)) + entries
            )
        return when (key) {
            PenpotMarks.State -> interaction(StateAction, entry("state"))
            PenpotMarks.External -> interaction(External, entry("name"))
            PenpotMarks.Missing -> interaction(Missing, entry("name", optional = true))
            PenpotMarks.Action -> interaction(App, entry("text", optional = true))
            else -> interaction(NavigateAction, entry("screen"))
        }
    }

    /**
     * The screens file [root] with the links of the annotations of the mains, and with the board
     * that each link with a mark goes to, or with why it goes to none.
     */
    fun resolved(root: JsonObject): JsonObject {
        val screens: List<JsonObject> = root.objects("screens")
        val resolver = Resolver(screens, ignored = root.objects(PenpotScreensExtractor.IgnoredKey))
        val out: List<JsonObject> = screens.map { screen ->
            val board: JsonObject = screen.child("root") ?: return@map screen
            val resolved: JsonObject = resolver.layer(board)
            if (resolved === board) screen else JsonObject(screen + ("root" to resolved))
        }
        return JsonObject(root + ("screens" to JsonArray(out)))
    }

    /**
     * The mark of an [interaction] of a click, as `@missing: Orders`, null for a prototype link.
     */
    fun markOf(interaction: JsonObject): String? = interaction.string(MarkKey)

    private class Resolver(screens: List<JsonObject>, private val ignored: List<JsonObject>) {

        /** The boards of each screen, and of each overlay, as [PenpotOverlayKind.screen] says. */
        private val boards: Map<String, List<JsonObject>> = screens.groupBy {
            PenpotOverlayKind.screen(it.string("screen").orEmpty())
        }

        /** The states, by the screen of their boards: see [PenpotStates]. */
        private val states: Map<String, PenpotStates.State> =
            screens
                .mapNotNull { board ->
                    PenpotStates.of(board.string("screen").orEmpty(), board.strings("marks"))?.let {
                        PenpotOverlayKind.screen(board.string("screen").orEmpty()) to it
                    }
                }
                .distinctBy { it.first }
                .toMap()

        fun layer(layer: JsonObject): JsonObject {
            val written: List<JsonObject> = layer.objects("interactions")
            val links: List<JsonObject> = resolve(written + ofMain(layer, written))
            val children: List<JsonObject> = layer.objects("children")
            val resolved: List<JsonObject> = children.map(::layer)
            // A big design is not copied: most of its layers have no link with a mark
            val hasChanged: Boolean = children.zip(resolved).any { (old, new) -> old !== new }
            val changed: Map<String, JsonElement> = buildMap {
                if (links != written) put("interactions", JsonArray(links))
                if (hasChanged) put("children", JsonArray(resolved))
            }
            return if (changed.isEmpty()) layer else JsonObject(layer + changed)
        }

        /** The link of the annotation of the main of a copy without a click of its own. */
        private fun ofMain(copy: JsonObject, written: List<JsonObject>): List<JsonObject> {
            val annotation: String = copy.child("copy")?.string("annotation") ?: return emptyList()
            if (written.any { it.string("event") == null }) return emptyList()
            if (PenpotMarks.ofCopy(copy.strings("marks")).isNotClickable) return emptyList()
            return annotation
                .lines()
                .flatMap { PenpotLinkMarks(it.trim()).marks }
                .map { JsonObject(interaction(it) + (OfMainKey to JsonPrimitive(true))) }
        }

        /**
         * The clicks of a layer with the board that each mark goes to, or with why it doesn't, and
         * the marks that contradict each other. A `@state` is part of its `@navigate`.
         */
        private fun resolve(all: List<JsonObject>): List<JsonObject> {
            val marks: List<JsonObject> = all.filter(::isMarkedClick)
            if (marks.isEmpty()) return all
            fun of(action: String): List<JsonObject> = marks.filter {
                it.string("action") == action
            }
            val navigates: List<JsonObject> = of(NavigateAction)
            val stateMarks: List<JsonObject> = of(StateAction)
            val hasPrototype: Boolean = all.any {
                it.string("event") == null && it.string(MarkKey) == null
            }
            val state: String? =
                stateMarks.singleOrNull()?.takeIf { navigates.size == 1 }?.string("state")
            val conflict: String? =
                conflict(
                    marks = marks.filter { it.string("action") != StateAction },
                    hasPrototype = hasPrototype,
                )
            return all.mapNotNull { interaction ->
                when {
                    !isMarkedClick(interaction) -> interaction
                    interaction.string("action") == NavigateAction -> {
                        val linked: JsonObject = link(interaction, state)
                        if (conflict != null) problem(linked, conflict) else linked
                    }
                    interaction.string("action") == StateAction ->
                        when {
                            state != null -> null
                            stateMarks.size > 1 ->
                                problem(
                                    interaction,
                                    "is repeated: a click goes to one state, so keep one",
                                )
                            navigates.isEmpty() ->
                                problem(
                                    interaction,
                                    "has no `@navigate` next to it: it is the state of the " +
                                        "screen that the click goes to, so write " +
                                        "`@navigate: <screen> ${interaction.string(MarkKey)}`, " +
                                        "or link the click to the board of the state in the " +
                                        "prototype and remove it",
                                )
                            else ->
                                problem(
                                    interaction,
                                    "goes with one `@navigate`, and the click has " +
                                        "${navigates.size}: keep one",
                                )
                        }
                    interaction.string("action") == Missing -> missingMark(interaction, conflict)
                    conflict != null -> problem(interaction, conflict)
                    else -> interaction
                }
            }
        }

        private fun isMarkedClick(interaction: JsonObject): Boolean =
            interaction.string("event") == null && interaction.string(MarkKey) != null

        private fun problem(interaction: JsonObject, problem: String): JsonObject =
            JsonObject(
                interaction - setOf("screen", ProblemKey) + (ProblemKey to JsonPrimitive(problem))
            )

        /**
         * Why the marks of a click contradict each other, as the same text for all of them, or
         * null: a click goes to a screen, or leaves the app, or is not drawn yet, or is what the
         * app does, and only leaving the app has a link back.
         */
        private fun conflict(marks: List<JsonObject>, hasPrototype: Boolean): String? {
            fun count(vararg actions: String): Int = marks.count { it.string("action") in actions }
            val action: Int = count(App)
            val missing: Int = count(Missing)
            val external: Int = count(External)
            val link: Int = count(NavigateAction) + if (hasPrototype) 1 else 0
            val conflicts: Boolean =
                action > 0 && missing + external + link > 0 ||
                    missing > 0 && external + link > 0 ||
                    external > 0 && action + missing > 0
            if (!conflicts) return null
            val written: List<String> =
                marks.mapNotNull { it.string(MarkKey) } +
                    listOfNotNull("a link in the prototype".takeIf { hasPrototype })
            return "contradicts the other marks of the click, ${written.joinToString(" and ")}: " +
                "a click does one thing, so keep one. Only `@external` can have a link, the one " +
                "back into the app"
        }

        private fun missingMark(interaction: JsonObject, conflict: String?): JsonObject {
            val name: String = interaction.string("name").orEmpty()
            val exists: String? = if (name.isEmpty()) null else screen(name)
            return when {
                conflict != null -> problem(interaction, conflict)
                exists != null ->
                    problem(
                        interaction,
                        "says that `$name` isn't drawn, and it is: write " +
                            "`${PenpotMarks.mark(PenpotMarks.Navigate, name)}`",
                    )
                else -> interaction
            }
        }

        private fun link(link: JsonObject, state: String?): JsonObject {
            val mark: String = link.string(MarkKey) ?: return link
            val written: String = interaction(mark).string("screen").orEmpty()
            val screen: String? = screen(written)
            val problem: String? =
                when {
                    screen == null ->
                        PenpotMarks.navigateError(written) ?: "goes nowhere: ${missing(written)}"
                    else ->
                        ambiguous(screen)?.let { "goes nowhere: $it" }
                            ?: ofState(written, screen, state)
                }
            val target: String? =
                screen
                    ?.takeIf { problem == null }
                    ?.let { name ->
                        if (state == null) name else stateBoard(name, state)
                    }
            val board: String? = target?.let(boards::getValue)?.first()?.string("screen")
            return JsonObject(
                link - setOf("screen", ProblemKey) +
                    if (problem != null) mapOf(ProblemKey to JsonPrimitive(problem))
                    else mapOf("screen" to JsonPrimitive(board.orEmpty()))
            )
        }

        /**
         * Why a click to [screen], written as [written], can't be to its [state]: the screen has
         * none like it, or the one that the click goes to is a state, whose own name isn't how to
         * write it. Null if it can.
         */
        private fun ofState(written: String, screen: String, state: String?): String? {
            val own: PenpotStates.State? = states[screen]
            if (state == null) {
                return own?.let {
                    "goes to a state of a screen, so it is written with its screen and its " +
                        "state: write `${PenpotMarks.mark(PenpotMarks.Navigate, it.screenName)} " +
                        "${PenpotMarks.mark(PenpotMarks.State, it.name)}`"
                }
            }
            if (stateBoard(screen, state) != null) return null
            val has: List<String> = states.values.filter { it.screen == screen }.map { it.name }
            return "has `${PenpotMarks.mark(PenpotMarks.State, state)}`, but the screen " +
                "`$written` has " +
                if (has.isEmpty()) "no states: mark the board of the state with `@state`"
                else "the states ${has.joinToString { "`$it`" }}"
        }

        /** The screen of the board that is the [state] of the [screen], or null if none is. */
        private fun stateBoard(screen: String, state: String): String? =
            states.entries
                .firstOrNull { (_, one) ->
                    one.screen == screen && one.name.equals(state.trim(), ignoreCase = true)
                }
                ?.key

        /**
         * The screen with the name [written], or the overlay, with its kind, as `Share (dialog)`,
         * or without it when no screen has that name.
         */
        private fun screen(written: String): String? =
            listOf(PenpotOverlayKind.screen(written), PenpotOverlayKind.overlay(written))
                .firstOrNull { it in boards }

        /** Why a [screen] isn't only one: the boards of a width are in several places. */
        private fun ambiguous(screen: String): String? {
            val same: List<JsonObject> =
                boards.getValue(screen).groupBy { it.string("width") }.values.maxBy { it.size }
            if (same.size == 1) return null
            val places: String =
                same.joinToString(" and ") {
                    "`${it.string("screen")} [${it.string("width")}]` in `${it.string("file")}`"
                }
            return "there are several boards with that name, $places, so rename one"
        }

        private fun missing(written: String): String {
            val board: JsonObject? = ignored.firstOrNull { it.string("board") == written }
            if (board != null) {
                return "the board `$written` of `${board.string("file")}` has no suffix of a " +
                    "width, so it isn't a screen: name it as `$written [narrow]` or `[wide]`"
            }
            val slug: String = PenpotDesignJson.slug(written)
            val similar: String? =
                boards.values
                    .map { PenpotOverlayKind.withoutKind(it.first().string("screen").orEmpty()) }
                    .firstOrNull { PenpotDesignJson.slug(it) == slug }
            return "no file of the design has a screen named `$written`" +
                if (similar == null) ", so write the name of its board, without its width"
                else ": did you mean `${PenpotMarks.mark(PenpotMarks.Navigate, similar)}`?"
        }
    }
}
