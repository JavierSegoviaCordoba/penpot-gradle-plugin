package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where the clicks of the layers go, as Penpot Blueprint says: to a screen of any page of any file
 * of the design, since the prototype of Penpot only links the boards of one page, or why they go
 * nowhere. The extractor writes each [PenpotDestination] as an interaction with an action, and
 * [resolved] looks for the board of the ones that go to a screen in all the files, so the rest of
 * the generation reads them as the links of the prototype. The others are `{"action": "external",
 * "name": "Google"}`, `{"action": "missing"}` and `{"action": "app", "text": "sends a code"}`: they
 * are not links, and say what the click is instead.
 */
internal object PenpotScreenLinks {

    /** The key of a link with its [PenpotDestination], null for one of the prototype. */
    private const val DestinationKey: String = "destination"

    /** The key of a link with why it goes nowhere. */
    const val ProblemKey: String = "problem"

    /** The key of a link that a component says, which any other link of a copy replaces. */
    const val OfMainKey: String = "ofMain"

    /** The action of the click that leaves the app: it has a `name`, and may have a link back. */
    const val External: String = "external"

    /** The action of the click that goes to a screen that isn't drawn yet. */
    const val Missing: String = "missing"

    /** The action of the click that is custom behaviour of the app, with its `text`. */
    const val App: String = "app"

    private const val NavigateAction: String = "navigate"

    /** The actions of the clicks that aren't a link: they say what the click is instead. */
    val Answers: Set<String> = setOf(External, Missing, App)

    /** The interaction of a click that goes to [destination]. */
    fun interaction(destination: PenpotDestination): JsonObject {
        val (action: String, value: Pair<String, String>?) =
            when (destination) {
                is PenpotDestination.Screen -> NavigateAction to ("screen" to destination.screen)
                is PenpotDestination.Outside -> External to ("name" to destination.name)
                is PenpotDestination.Missing -> Missing to destination.name?.let { "name" to it }
                is PenpotDestination.Action -> App to destination.text?.let { "text" to it }
            }
        return JsonObject(
            buildMap {
                put("action", JsonPrimitive(action))
                put(
                    DestinationKey,
                    Json.encodeToJsonElement(PenpotDestination.serializer(), destination),
                )
                value?.let { (key, text) -> put(key, JsonPrimitive(text)) }
            }
        )
    }

    /** Where the design says that the click of an [interaction] goes, null for a prototype link. */
    fun destination(interaction: JsonObject): PenpotDestination? =
        interaction[DestinationKey]?.let {
            Json.decodeFromJsonElement(PenpotDestination.serializer(), it)
        }

    /**
     * The screens file [root] with the links that the components say, and with the board that each
     * link goes to, or with why it goes to none.
     */
    fun resolved(root: JsonObject): JsonObject {
        val screens: List<JsonObject> = root.objects("screens")
        val resolver =
            PenpotScreenLinkResolver(
                screens = screens,
                ignored = root.objects(PenpotScreensExtractor.IgnoredKey),
            )
        val out: List<JsonObject> = screens.map { screen ->
            val board: JsonObject = screen.child("root") ?: return@map screen
            val resolved: JsonObject = resolver.layer(board)
            if (resolved === board) screen else JsonObject(screen + ("root" to resolved))
        }
        return JsonObject(root + ("screens" to JsonArray(out)))
    }
}

/** Looks for the board of each link that the design says, in the boards of all the [screens]. */
private class PenpotScreenLinkResolver(
    screens: List<JsonObject>,
    private val ignored: List<JsonObject>,
) {

    /** The boards of each screen, and of each overlay, as [PenpotOverlayKind.screen] says. */
    private val boards: Map<String, List<JsonObject>> = screens.groupBy {
        PenpotOverlayKind.screen(it.string("screen").orEmpty())
    }

    /** The states, by the screen of their boards: see [PenpotStates]. */
    private val states: Map<String, PenpotStates.State> =
        screens
            .mapNotNull { board ->
                PenpotStates.of(board)?.let {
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
        // A big design is not copied: most of its layers have no link of their own
        val hasChanged: Boolean = children.zip(resolved).any { (old, new) -> old !== new }
        val changed: Map<String, JsonElement> = buildMap {
            if (links != written) put("interactions", JsonArray(links))
            if (hasChanged) put("children", JsonArray(resolved))
        }
        return if (changed.isEmpty()) layer else JsonObject(layer + changed)
    }

    /** The links that the component of a copy without a click of its own says. */
    private fun ofMain(copy: JsonObject, written: List<JsonObject>): List<JsonObject> {
        val main: PenpotFacts = copy.child("copy")?.facts ?: return emptyList()
        if (written.any { it.string("event") == null }) return emptyList()
        if (copy.facts.isNotClicked) return emptyList()
        return main.destinations.map {
            JsonObject(
                PenpotScreenLinks.interaction(it) +
                    (PenpotScreenLinks.OfMainKey to JsonPrimitive(true))
            )
        }
    }

    /**
     * The clicks of a layer with the board that each one goes to, or with why it doesn't, also if
     * they contradict each other.
     */
    private fun resolve(all: List<JsonObject>): List<JsonObject> {
        val clicks: List<JsonObject> = all.filter { it.string("event") == null }
        val destinations: List<PenpotDestination> =
            clicks.mapNotNull(PenpotScreenLinks::destination)
        if (destinations.isEmpty()) return all
        val conflict: String? =
            conflict(destinations, hasPrototype = destinations.size < clicks.size)
        return all.map { interaction ->
            val destination: PenpotDestination? =
                interaction
                    .takeIf { it.string("event") == null }
                    ?.let(PenpotScreenLinks::destination)
            if (destination == null) interaction else resolved(interaction, destination, conflict)
        }
    }

    private fun resolved(
        interaction: JsonObject,
        destination: PenpotDestination,
        conflict: String?,
    ): JsonObject {
        val problem: String? =
            conflict
                ?: when (destination) {
                    is PenpotDestination.Screen -> problem(destination)
                    is PenpotDestination.Missing -> problem(destination)
                    is PenpotDestination.Outside,
                    is PenpotDestination.Action -> null
                }
        return when {
            problem != null ->
                JsonObject(
                    interaction - "screen" +
                        (PenpotScreenLinks.ProblemKey to JsonPrimitive(problem))
                )
            destination is PenpotDestination.Screen ->
                JsonObject(interaction + ("screen" to JsonPrimitive(board(destination))))
            else -> interaction
        }
    }

    /**
     * Why what a click does contradicts itself, as the same text for all of it, or null: a click
     * goes to a screen, or leaves the app, or is not drawn yet, or is what the app does, and only
     * leaving the app has a link back.
     */
    private fun conflict(destinations: List<PenpotDestination>, hasPrototype: Boolean): String? {
        val kinds: Int = destinations.map { it::class }.distinct().size
        val isLinked: Boolean = hasPrototype || destinations.any { it is PenpotDestination.Screen }
        val isOnlyLinked: Boolean = destinations.all {
            it is PenpotDestination.Screen || it is PenpotDestination.Outside
        }
        if (isOnlyLinked || kinds == 1 && !isLinked) return null
        val written: List<String> =
            destinations.map { "`${it.said}`" } +
                listOfNotNull("a link in the prototype".takeIf { hasPrototype })
        return "contradicts what else the click does, ${written.joinToString(" and ")}: " +
            "a click does one thing, so keep one. Only `click.outside` can have a link, the one " +
            "back into the app"
    }

    private fun problem(missing: PenpotDestination.Missing): String? {
        val name: String = missing.name?.takeIf { screen(it) != null } ?: return null
        return "says that `$name` isn't drawn, and it is: say " +
            "`${PenpotDestination.Screen(name).said}`"
    }

    private fun problem(destination: PenpotDestination.Screen): String? {
        val screen: String =
            screen(destination.screen) ?: return "goes nowhere: ${missing(destination.screen)}"
        ambiguous(screen)?.let {
            return "goes nowhere: $it"
        }
        val state: String = destination.state ?: return null
        if (stateBoard(screen, state) != null) return null
        val has: List<String> = states.values.filter { it.screen == screen }.map { it.name }
        return "goes to the state `$state`, but the screen `${destination.screen}` has " +
            if (has.isEmpty()) "no states: say `screen.state` in the board of the state"
            else "the states ${has.joinToString { "`$it`" }}"
    }

    /** The name of the board of a [destination] without a problem. */
    private fun board(destination: PenpotDestination.Screen): String {
        val screen: String = screen(destination.screen) ?: return destination.screen
        val key: String = destination.state?.let { stateBoard(screen, it) } ?: screen
        return boards.getValue(key).first().string("screen").orEmpty()
    }

    /** The screen of the board that is the [state] of the [screen], or null if none is. */
    private fun stateBoard(screen: String, state: String): String? =
        states.entries
            .firstOrNull { (_, one) ->
                one.screen == screen && one.name.equals(state, ignoreCase = true)
            }
            ?.key

    /**
     * The screen with the name [written], or the overlay, with its kind, as `Share (dialog)`, or
     * without it when no screen has that name.
     */
    private fun screen(written: String): String? =
        listOf(PenpotOverlayKind.screen(written), PenpotOverlayKind.overlay(written)).firstOrNull {
            it in boards
        }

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
            return "the board `$written` of `${board.string("file")}` isn't a screen: say its " +
                "`screen` in Penpot Blueprint"
        }
        return "no file of the design has a screen named `$written`: choose another one"
    }
}
