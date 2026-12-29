package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs

/**
 * The variants of a component that are only drawings, as its caller doesn't choose them:
 * - The `focused` and the `error` ones of a field marked with `@focused` and `@error: <text>`: the
 *   field draws the first one while it has the focus, and the second one while it has an error.
 * - The `hover` ones: the component draws the fill of their board while the pointer is over it, and
 *   the pictures in it react to the pointer anywhere over it. Only the variants that change on a
 *   hover need one.
 * - The ones of `@scaled: size = compact`, a calendar drawn smaller, as Penpot can't scale a copy.
 *
 * The [component] is the one without them, and without the properties that only tell them apart.
 */
internal class PenpotDrawnStates
private constructor(
    val component: PenpotComponent,
    /** The value that a copy has in the code for each one of these, by property. */
    private val values: Map<String, Map<String, String>>,
    /** The drawing of each variant of [component] with the focus, in their order. */
    val focused: List<State>,
    /** The drawing of each variant of [component] with an error, in their order. */
    val error: List<State>,
    /** The drawing of each variant of [component] under the pointer, in their order. */
    val hover: List<State?>,
    /** The property and the value of the error, as `state` and `error`. */
    private val errorValue: Pair<String, String>?,
    /** The property and the value of the smaller drawing, as `size` and `compact`. */
    private val scaledValue: Pair<String, String>?,
    /** The smaller drawing of `@scaled`, null without it. */
    val scaled: PenpotShape?,
    /** Why the marks don't fit the variants. */
    val problems: List<String>,
) {

    /** The variant [drawn] in a state, over the one without it, [default]. */
    class State(val label: String, val default: PenpotShape, val drawn: PenpotShape) {

        /**
         * The layer of [default] and the one of [drawn] that are at the [path] of names from the
         * root, or null if one of them doesn't have it.
         */
        fun layers(path: List<String>): Pair<PenpotShape, PenpotShape>? {
            fun PenpotShape.at(names: List<String>): PenpotShape? =
                if (names.isEmpty()) this
                else children.firstOrNull { it.name == names.first() }?.at(names.drop(1))
            return (default.at(path) ?: return null) to (drawn.at(path) ?: return null)
        }

        /**
         * If the state draws [drawn] out of the place that [default] has: as an absolute layer, or
         * higher, lower, taller or shorter in a board without a layout, [parent]. See `lifted`.
         */
        fun isLifted(default: PenpotShape, drawn: PenpotShape, parent: Parents?): Boolean {
            if (default.isAbsolute) return false
            if (drawn.isAbsolute) return true
            if (parent == null || parent.default.layout != null) return false
            val top: Double = default.y - parent.default.y - (drawn.y - parent.drawn.y)
            return abs(top) > Tolerance || abs(drawn.height - default.height) > Tolerance
        }

        /** The boards that a layer is in, at rest and in the state. */
        data class Parents(val default: PenpotShape, val drawn: PenpotShape)

        /**
         * What the state changes that isn't a color nor a border, as "`p2` of `field`": the field
         * would move while it is edited. The text [message] is only drawn with the state, and a
         * copy of another field can be in that state too, as [isSameCopy] says: with [isOverCopy],
         * what is over it follows its box in the code, wherever the state draws it.
         */
        fun changes(
            message: String?,
            isOverCopy: Boolean,
            isSameCopy: (PenpotShape, PenpotShape) -> Boolean,
            lifts: Boolean = false,
        ): List<String> {
            fun compare(
                default: PenpotShape,
                drawn: PenpotShape,
                name: String,
                parents: Parents? = null,
            ): List<String> {
                if (lifts && isLifted(default, drawn, parents)) return emptyList()
                val isMessage: Boolean = message != null && default.name.trim() == message
                if (isOverCopy && default.isAbsolute && drawn.isAbsolute) return emptyList()
                val ignored: Set<String> = buildSet {
                    if (isMessage) add("hidden")
                    if (default.component != null && isSameCopy(default, drawn)) {
                        addAll(listOf("properties", "variant", "mainWidth", "mainHeight"))
                    }
                }
                val own: List<String> = default.changesIn(drawn, ignored).map { "`$it` of $name" }
                val before: List<String> = default.children.map { it.name }
                val after: List<String> = drawn.children.map { it.name }
                val layers: List<String> =
                    if (before != after) listOf("the layers of $name")
                    else
                        default.children.zip(drawn.children).flatMap { (one, other) ->
                            compare(one, other, "`${one.name}`", Parents(default, drawn))
                        }
                return own + layers
            }
            return compare(default, drawn, "its root board")
        }
    }

    /** The properties of a variant or of a copy, as [component] has them. */
    fun properties(properties: Map<String, String>): Map<String, String> =
        properties
            .mapValues { (property, value) -> values[property]?.get(value) ?: value }
            .filterKeys { it in names || it !in values }

    private val names: Set<String> = component.variants.flatMap { it.properties.keys }.toSet()

    /** What a copy in the screens needs to be called, or null for a component without states. */
    fun api(): PenpotComponentStates? =
        if (values.isEmpty()) null else PenpotComponentStates(values, errorValue, scaledValue)

    companion object {

        const val Focused: String = "focused"
        const val Error: String = "error"
        private const val Default: String = "default"
        private val Hover: Set<String> = setOf("hover", "hovered")

        fun of(source: PenpotComponent): PenpotDrawnStates {
            val marks: PenpotMarks = source.marks
            val problems: MutableList<String> = mutableListOf()
            /** The property and the value, as it is written, of the variants of a state. */
            fun value(
                mark: String,
                wanted: String,
                property: String? = null,
            ): Pair<String, String>? {
                val found: List<Pair<String, String>> =
                    source.variants
                        .flatMap { it.properties.entries }
                        .filter { (name, value) ->
                            value.trim().equals(wanted, ignoreCase = true) &&
                                (property == null || name.equals(property, ignoreCase = true))
                        }
                        .map { it.key to it.value }
                        .distinct()
                if (found.size == 1) return found.single()
                problems +=
                    if (found.isEmpty()) {
                        val example = "${property ?: "state"}=$wanted"
                        "the component has `$mark`, and no variant is `$example`: draw it, or " +
                            "remove it"
                    } else {
                        "the component has `$mark`, and ${found.joinToString(" and ") { "`${it.first}=${it.second}`" }} " +
                            "are variants: keep one"
                    }
                return null
            }
            val focused: Pair<String, String>? =
                if (!marks.focused) null
                else {
                    val variant: PenpotStateVariant? = marks.focusedVariant
                    value(
                        PenpotMarks.said(PenpotMarks.Focused, marks.focusedChange),
                        variant?.drawn ?: Focused,
                        variant?.property,
                    )
                }
            val error: Pair<String, String>? =
                marks.error?.let { text ->
                    val variant: PenpotStateVariant? = marks.errorVariant
                    val written: String = listOfNotNull(text, variant?.value).joinToString(" | ")
                    value(
                        PenpotMarks.said(PenpotMarks.Error, written),
                        variant?.drawn ?: Error,
                        variant?.property,
                    )
                }
            val scaled: Pair<String, String>? =
                marks.scaled?.let {
                    value(PenpotMarks.said(PenpotMarks.Scaled, it.value), it.drawn, it.property)
                }
            val hover: Pair<String, String>? =
                source.variants
                    .flatMap { it.properties.entries }
                    .firstOrNull { it.value.trim().lowercase() in Hover }
                    ?.let { it.key to it.value }
            val drawn: Map<String, Set<String>> =
                listOfNotNull(focused, error, scaled, hover)
                    .groupBy({ it.first }, { it.second })
                    .mapValues { it.value.toSet() }
            fun plain(): PenpotDrawnStates =
                PenpotDrawnStates(
                    component = source,
                    values = emptyMap(),
                    focused = emptyList(),
                    error = emptyList(),
                    hover = emptyList(),
                    errorValue = null,
                    scaledValue = null,
                    scaled = null,
                    problems = problems,
                )
            if (drawn.isEmpty() || problems.isNotEmpty()) return plain()
            // The value that each state is drawn over
            val bases: Map<String, String> = drawn.mapValues { (property, values) ->
                val others: List<String> =
                    source.variants.mapNotNull { it.properties[property] }.distinct() - values
                others.firstOrNull { it.trim().equals(Default, ignoreCase = true) }
                    ?: others.singleOrNull()
                    ?: run {
                        problems +=
                            "`$property` has the values ${others.joinToString { "`$it`" }}, and " +
                                "${values.joinToString { "`$it`" }} is drawn over one of them: " +
                                "name `$Default` that one"
                        return plain()
                    }
            }
            fun PenpotVariant.with(property: String, value: String): PenpotVariant? {
                val wanted: Map<String, String> = properties + (property to value)
                return source.variants.firstOrNull { it.properties == wanted }
            }
            val kept: List<PenpotVariant> =
                source.variants.filter { variant ->
                    drawn.none { (property, values) -> variant.properties[property] in values }
                }
            fun states(state: Pair<String, String>?): List<State> {
                val (property: String, value: String) = state ?: return emptyList()
                return kept.mapNotNull { variant ->
                    val default: PenpotVariant? = variant.with(property, bases.getValue(property))
                    val drawing: PenpotVariant? = variant.with(property, value)
                    if (default == null || drawing == null) {
                        val missing: Map<String, String> =
                            variant.properties +
                                (property to
                                    if (default == null) bases.getValue(property) else value)
                        problems +=
                            "there is no variant " +
                                missing.entries.joinToString(prefix = "`", postfix = "`") {
                                    "${it.key}=${it.value}"
                                } +
                                ": draw it"
                        null
                    } else {
                        State(drawing.label(), default.root, drawing.root)
                    }
                }
            }
            val hoverStates: List<State?> =
                hover?.let { (property, value) ->
                    kept.map { variant ->
                        val base: String = bases.getValue(property)
                        if (variant.properties[property] != base) return@map null
                        val drawing: PenpotVariant =
                            variant.with(property, value) ?: return@map null
                        State(drawing.label(), variant.root, drawing.root)
                    }
                } ?: emptyList()
            val focusedStates: List<State> = states(focused)
            val errorStates: List<State> = states(error)
            if (problems.isNotEmpty()) return plain()
            // A property with one value left tells nothing
            val alone: Set<String> =
                drawn.keys
                    .filter { property ->
                        kept.mapNotNull { it.properties[property] }.distinct().size == 1
                    }
                    .toSet()
            return PenpotDrawnStates(
                component =
                    source.copy(
                        variants = kept.map { it.copy(properties = it.properties - alone) }
                    ),
                values =
                    drawn.mapValues { (property, values) ->
                        values.associateWith { bases.getValue(property) }
                    },
                focused = focusedStates,
                error = errorStates,
                hover = hoverStates,
                errorValue = error,
                scaledValue = scaled,
                scaled =
                    scaled?.let { (property, value) ->
                        source.variants.first { it.properties[property] == value }.root
                    },
                problems = emptyList(),
            )
        }
    }
}

/** The variants that a copy of a component can have and its composable doesn't: see [of]. */
internal data class PenpotComponentStates(
    /** The value that the composable has for each one of them, by property. */
    private val values: Map<String, Map<String, String>>,
    /** The property and the value of the copies with an error, as `state` and `error`. */
    private val error: Pair<String, String>?,
    /** The same for the ones drawn smaller, as `size` and `compact`. */
    private val scaled: Pair<String, String>?,
) {
    /** The [value] of [property] of a copy, in the composable. */
    fun of(property: String, value: String?): String? = values[property]?.get(value) ?: value

    /** If a copy with these [properties] is drawn with an error. */
    fun hasError(properties: (String) -> String?): Boolean =
        error != null && properties(error.first) == error.second

    /** If a copy with these [properties] is a smaller drawing of its component. */
    fun isScaled(properties: (String) -> String?): Boolean =
        scaled != null && properties(scaled.first) == scaled.second
}

private const val Tolerance: Double = 0.5
