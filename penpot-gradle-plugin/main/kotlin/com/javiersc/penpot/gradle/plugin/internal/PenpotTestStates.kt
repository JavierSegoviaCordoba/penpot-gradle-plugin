package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.ceil
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A state of a component, one of its variants, alone in a board, as its screenshot test draws it.
 */
internal data class PenpotTestState(
    /** The Penpot name of the component, as `Inputs / tag`. */
    val component: String,
    /** The values of the variant by property, empty for a component without variants. */
    val properties: Map<String, String>,
    /** The name of its board, as `Inputs / tag 2`. */
    val screen: String,
    /** Its [label] when it isn't the one of its properties, as `lg` for a token. */
    private val title: String? = null,
) {
    /** What tells it from the other states, as `size lg, state hover`. */
    val label: String =
        title
            ?: properties.entries
                .joinToString { (name, value) -> "$name $value".replace(Unnamed, " ").trim() }
                .ifEmpty { "default" }

    /** The file of its picture of Penpot, as `inputs/tag/size-lg-state-hover.png`. */
    val picture: String =
        PenpotComponentFiles.path(component).removeSuffix(".json") +
            "/${PenpotDesignJson.slug(label)}.png"

    private companion object {
        /** What the name of a function of the JVM can't have, and what isn't read well in it. */
        val Unnamed: Regex = Regex("[^\\p{L}\\p{N} -]+")
    }
}

/**
 * The states of the components as boards with a copy of each variant and nothing else, which the
 * generator of the screens reads as any other one: so the data of the samples is the one that the
 * design has in its mains, and nobody writes it.
 */
internal object PenpotTestStates {

    /** The states of the components of [names] of the [components], in their order. */
    fun of(components: String, names: Set<String>): List<PenpotTestState> =
        mains(components)
            .filterKeys(names::contains)
            .toSortedMap()
            .flatMap { (component, variants) -> variants.map { component to properties(it) } }
            .groupBy({ it.first }, { it.second })
            .flatMap { (component, variants) ->
                variants.distinct().mapIndexed { index, properties ->
                    PenpotTestState(component, properties, "$component ${index + 1}")
                }
            }

    /**
     * Of the [states], the ones that are only a smaller drawing of their component, as its mark
     * `@scaled` says: no code chooses them, as the component scales itself.
     */
    fun scaled(
        components: String,
        states: List<PenpotTestState>,
        customMarks: Set<String>,
    ): Set<PenpotTestState> {
        val marks: Map<String, PenpotStateVariant> =
            mains(components)
                .mapNotNull { (name, variants) ->
                    variants
                        .firstNotNullOfOrNull { it.child("copy")?.string("annotation") }
                        ?.let { PenpotMarks(it, customMarks).scaled }
                        ?.let { name to it }
                }
                .toMap()
        return states
            .filter { state ->
                marks[state.component]?.let { state.properties[it.property] == it.drawn } ?: false
            }
            .toSet()
    }

    /**
     * The [states] of a drawing that show each value of its properties once, as each icon in a
     * color and each color in an icon: all the pairs are the same drawing many times.
     */
    fun eachValue(states: List<PenpotTestState>): List<PenpotTestState> {
        val shown: MutableSet<Triple<String, String, String>> = mutableSetOf()
        return states.filter { state ->
            val values = state.properties.map { Triple(state.component, it.key, it.value) }
            // Not `any`, which would leave out the ones after the first new value
            values.isEmpty() || values.count(shown::add) > 0
        }
    }

    /**
     * The file of the screens with a board for each one of the [states] of [components], which show
     * the [photos], by Penpot id. The [drawings] go without the shadow of their board, which is of
     * the place where they are and not of the drawing.
     */
    fun screens(
        components: String,
        states: List<PenpotTestState>,
        photos: Map<String, JsonElement> = emptyMap(),
        drawings: Boolean = false,
    ): String {
        val mains: Map<String, List<JsonObject>> = mains(components)
        val differences = PenpotCopyDifferences(PenpotComponentFiles.finder(mains))
        return PenpotScreensExtractor.whole(
            screens =
                states.map { state ->
                    val main: JsonObject =
                        mains.getValue(state.component).first {
                            properties(it) == state.properties
                        }
                    screen(state, differences.restore(board(state, main, drawings)))
                },
            ignored = emptyList(),
            images = photos,
            mains = mains,
        )
    }

    /** The [root] board of a [state] as one of the design. */
    fun screen(state: PenpotTestState, root: JsonObject): JsonObject =
        JsonObject(
            mapOf(
                "file" to JsonPrimitive("States"),
                "screen" to JsonPrimitive(state.screen),
                "width" to JsonPrimitive("wide"),
                "root" to root,
            )
        )

    /** The board of a [state], as big as its [main], with a copy that has its size. */
    private fun board(state: PenpotTestState, main: JsonObject, isDrawing: Boolean): JsonObject {
        fun sizing(key: String): String = main.string(key) ?: "fix"
        fun size(key: String): JsonElement =
            JsonPrimitive(ceil((main.double(key) ?: 0.0) - Tolerance).toInt())
        val copy: Map<String, JsonElement> = buildMap {
            put("name", JsonPrimitive(state.component.substringAfterLast("/").trim()))
            put("copy", JsonPrimitive(state.component))
            main.child("copy")?.get("properties")?.let { put("variant", it) }
            put("width", main["width"] ?: JsonNull)
            put("height", main["height"] ?: JsonNull)
            // The width of a component is the one of its place, which here is the board
            put(
                "layoutItemHSizing",
                JsonPrimitive(sizing("layoutItemHSizing").takeIf { it != "fix" } ?: "fill"),
            )
            // And so is its height, when it doesn't come from its content
            put(
                "layoutItemVSizing",
                JsonPrimitive(sizing("layoutItemVSizing").takeIf { it != "fix" } ?: "fill"),
            )
            if (isDrawing) put("shadows", JsonNull)
        }
        return JsonObject(
            mapOf(
                "name" to JsonPrimitive("${state.screen} [wide]"),
                "type" to JsonPrimitive("frame"),
                "width" to size("width"),
                "height" to size("height"),
                "layout" to JsonPrimitive("flex"),
                "layoutFlexDir" to JsonPrimitive("column"),
                "layoutItemHSizing" to JsonPrimitive("fix"),
                "layoutItemVSizing" to JsonPrimitive("fix"),
                "showContent" to JsonPrimitive(true),
                StateKey to JsonPrimitive(true),
                "children" to JsonArray(listOf(JsonObject(copy))),
            )
        )
    }

    /** The components that have a main to copy. */
    fun names(components: String): Set<String> = mains(components).keys

    private fun mains(components: String): Map<String, List<JsonObject>> =
        PenpotComponentFiles.mains(Json.parseToJsonElement(components) as JsonObject)

    private fun properties(main: JsonObject): Map<String, String> {
        val properties: JsonObject = main.child("copy")?.child("properties") ?: return emptyMap()
        return properties.keys.associateWith { properties.string(it).orEmpty() }
    }

    /**
     * The board of a state is as big as its component, so it never scrolls: a scroll would cut what
     * goes out of it, as a shadow.
     */
    const val StateKey: String = "isState"

    /** The noise of the sizes that Penpot calculates, as 47.999996. */
    private const val Tolerance: Double = 0.01
}
