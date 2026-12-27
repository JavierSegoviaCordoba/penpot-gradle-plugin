package com.javiersc.penpot.gradle.plugin.internal

/**
 * The variants of a component that are only drawings, as its caller doesn't choose them:
 * - The `focused` and the `error` ones of a field marked with `@focused` and `@error: <text>`: the
 *   field draws the first one while it has the focus, and the second one while it has an error.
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
         * What the state changes that isn't a color nor a border, as "`p2` of `field`": the field
         * would move while it is edited. The text [message] is only drawn with the state, and a
         * copy of another field can be in that state too, as [isSameCopy] says: with [isOverCopy],
         * what is over it follows its box in the code, wherever the state draws it.
         */
        fun changes(
            message: String?,
            isOverCopy: Boolean,
            isSameCopy: (PenpotShape, PenpotShape) -> Boolean,
        ): List<String> {
            fun compare(default: PenpotShape, drawn: PenpotShape, name: String): List<String> {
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
                            compare(one, other, "`${one.name}`")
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
                        "the annotation has `$mark`, and no variant is `$example`: draw it, or " +
                            "remove the mark"
                    } else {
                        "the annotation has `$mark`, and ${found.joinToString(" and ") { "`${it.first}=${it.second}`" }} " +
                            "are variants: keep one"
                    }
                return null
            }
            val focused: Pair<String, String>? =
                if (!marks.focused) null
                else {
                    val variant: PenpotStateVariant? = marks.focusedVariant
                    value(
                        PenpotMarks.mark(
                            PenpotMarks.Focused,
                            variant?.value ?: marks.focusedDuration,
                        ),
                        variant?.drawn ?: Focused,
                        variant?.property,
                    )
                }
            val error: Pair<String, String>? =
                marks.error?.let { text ->
                    val variant: PenpotStateVariant? = marks.errorVariant
                    val written: String = listOfNotNull(text, variant?.value).joinToString(" | ")
                    value(
                        PenpotMarks.mark(PenpotMarks.Error, written),
                        variant?.drawn ?: Error,
                        variant?.property,
                    )
                }
            val scaled: Pair<String, String>? =
                marks.scaled?.let {
                    value(PenpotMarks.mark(PenpotMarks.Scaled, it.value), it.drawn, it.property)
                }
            val drawn: Map<String, Set<String>> =
                listOfNotNull(focused, error, scaled)
                    .groupBy({ it.first }, { it.second })
                    .mapValues { it.value.toSet() }
            fun plain(): PenpotDrawnStates =
                PenpotDrawnStates(
                    component = source,
                    values = emptyMap(),
                    focused = emptyList(),
                    error = emptyList(),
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

/**
 * What a field says of the height of the message under its box, so what another component draws
 * over the box, as the eye of a password, stays on it with an error.
 */
internal object PenpotFieldMessage {

    /** The modifier of the box of the field. */
    fun box(prefix: String): String = "${prefix.replaceFirstChar(Char::lowercaseChar)}FieldBox"

    /** The one of the field in the component that draws over it. */
    fun measured(prefix: String): String =
        "${prefix.replaceFirstChar(Char::lowercaseChar)}FieldMessage"

    /** The one of what it draws over it. */
    fun above(prefix: String): String =
        "${prefix.replaceFirstChar(Char::lowercaseChar)}AboveFieldMessage"

    const val Height: String = "messageHeight"

    val HeightImports: List<String> =
        listOf(
            "androidx.compose.runtime.MutableIntState",
            "androidx.compose.runtime.mutableIntStateOf",
            "androidx.compose.runtime.remember",
        )

    fun file(prefix: String, packageName: String): PenpotGeneratedFile {
        val content: String = buildString {
            appendLine(
                "// Generated by the Penpot Gradle plugin for the fields of the Penpot components. " +
                    "Do not edit it."
            )
            appendLine()
            if (packageName.isNotBlank()) {
                appendLine("package $packageName")
                appendLine()
            }
            append(
                """
                |import androidx.compose.runtime.IntState
                |import androidx.compose.runtime.MutableIntState
                |import androidx.compose.ui.Modifier
                |import androidx.compose.ui.layout.AlignmentLine
                |import androidx.compose.ui.layout.HorizontalAlignmentLine
                |import androidx.compose.ui.layout.IntrinsicMeasurable
                |import androidx.compose.ui.layout.IntrinsicMeasureScope
                |import androidx.compose.ui.layout.LayoutModifier
                |import androidx.compose.ui.layout.Measurable
                |import androidx.compose.ui.layout.MeasureResult
                |import androidx.compose.ui.layout.MeasureScope
                |import androidx.compose.ui.layout.layout
                |import androidx.compose.ui.unit.Constraints
                |import androidx.compose.ui.unit.constrainHeight
                |import androidx.compose.ui.unit.offset
                |
                |/** The bottom of the box of a field, over the message of its error. */
                |private val FieldBoxBottom: HorizontalAlignmentLine = HorizontalAlignmentLine(::maxOf)
                |
                |/** The box of a field, whose bottom the layouts that have the field know. */
                |internal fun Modifier.${box(prefix)}(): Modifier = layout { measurable, constraints ->
                |    val placeable = measurable.measure(constraints)
                |    layout(placeable.width, placeable.height, mapOf(FieldBoxBottom to placeable.height)) {
                |        placeable.place(0, 0)
                |    }
                |}
                |
                |/** A field that writes in [height] how much its message takes under its box. */
                |internal fun Modifier.${measured(prefix)}(height: MutableIntState): Modifier =
                |    this then FieldMessageModifier(height)
                |
                |/**
                | * Writes [height] only when the field is measured. The intrinsic sizes don't know the box: if they
                | * wrote it too, a row as high as its content would change it, and be measured again, for ever.
                | */
                |private data class FieldMessageModifier(val height: MutableIntState) : LayoutModifier {
                |
                |    override fun MeasureScope.measure(
                |        measurable: Measurable,
                |        constraints: Constraints,
                |    ): MeasureResult {
                |        val placeable = measurable.measure(constraints)
                |        val bottom: Int = placeable[FieldBoxBottom]
                |        height.intValue =
                |            if (bottom == AlignmentLine.Unspecified) 0 else placeable.height - bottom
                |        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                |    }
                |
                |    override fun IntrinsicMeasureScope.minIntrinsicWidth(
                |        measurable: IntrinsicMeasurable,
                |        height: Int,
                |    ): Int = measurable.minIntrinsicWidth(height)
                |
                |    override fun IntrinsicMeasureScope.minIntrinsicHeight(
                |        measurable: IntrinsicMeasurable,
                |        width: Int,
                |    ): Int = measurable.minIntrinsicHeight(width)
                |
                |    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                |        measurable: IntrinsicMeasurable,
                |        height: Int,
                |    ): Int = measurable.maxIntrinsicWidth(height)
                |
                |    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                |        measurable: IntrinsicMeasurable,
                |        width: Int,
                |    ): Int = measurable.maxIntrinsicHeight(width)
                |}
                |
                |/** What is drawn over a field, without the [height] of the message under its box. */
                |internal fun Modifier.${above(prefix)}(height: IntState): Modifier =
                |    layout { measurable, constraints ->
                |        val message: Int = height.intValue
                |        // With no limit of height, as inside a scroll, there is none without the message either
                |        val placeable = measurable.measure(constraints.offset(vertical = -message))
                |        layout(placeable.width, constraints.constrainHeight(placeable.height + message)) {
                |            placeable.place(0, 0)
                |        }
                |    }
                |"""
                    .trimMargin()
            )
        }
        return PenpotGeneratedFile("${prefix}FieldMessage.kt", content)
    }
}

/** The code of a field that changes with its states: its focus and its error. */
internal object PenpotFieldStates {

    /** The parameter with the message of the error. */
    const val Error: String = "error"

    /** The interactions of the field, its caller's or its own. */
    const val Source: String = "fieldSource"

    const val IsFocused: String = "isFocused"

    const val AnimatedColor: String = "animatedColor"
    const val AnimatedBorder: String = "animatedBorder"
    const val FieldError: String = "fieldError"

    val FocusImports: List<String> =
        listOf(
            "androidx.compose.foundation.interaction.collectIsFocusedAsState",
            "androidx.compose.runtime.getValue",
        )

    val ColorImports: List<String> =
        listOf(
            "androidx.compose.animation.animateColorAsState",
            "androidx.compose.animation.core.tween",
            "androidx.compose.runtime.getValue",
            "androidx.compose.ui.graphics.Color",
        )

    val BorderImports: List<String> =
        ColorImports +
            listOf(
                "androidx.compose.animation.core.animateDpAsState",
                "androidx.compose.foundation.BorderStroke",
                "androidx.compose.ui.graphics.SolidColor",
                "androidx.compose.ui.unit.Dp",
                "androidx.compose.ui.unit.dp",
            )

    val ErrorImports: List<String> =
        listOf(
            "androidx.compose.ui.semantics.error",
            "androidx.compose.ui.semantics.semantics",
        )

    /** The color of a layer, which goes to the one of the next state in [duration] milliseconds. */
    fun color(duration: String): String =
        """
        |/** [color], which changes with the state of the field, from the one that it had to the new one. */
        |@Composable
        |private fun $AnimatedColor(color: Color): Color {
        |    val animated: Color by animateColorAsState(color, tween(durationMillis = $duration))
        |    return animated
        |}
        |"""
            .trimMargin()

    /** The same for a border: it is only drawn, so the layers don't move while it is wider. */
    fun border(duration: String): String =
        """
        |/**
        | * [border], which changes with the state of the field, from the one that it had to the new one. It is
        | * only drawn, so a wider one doesn't move the text nor makes the field higher.
        | */
        |@Composable
        |private fun $AnimatedBorder(border: BorderStroke?): BorderStroke? {
        |    val solid: Color? = (border?.brush as? SolidColor)?.value
        |    val width: Dp by
        |        animateDpAsState(border?.width ?: 0.dp, tween(durationMillis = $duration))
        |    val color: Color by
        |        animateColorAsState(solid ?: Color.Transparent, tween(durationMillis = $duration))
        |    return when {
        |        border != null && solid == null -> border
        |        width > 0.dp -> BorderStroke(width, color)
        |        else -> null
        |    }
        |}
        |"""
            .trimMargin()

    const val AnimatedMessage: String = "AnimatedMessage"

    val MessageImports: List<String> =
        listOf(
            "androidx.compose.animation.AnimatedContent",
            "androidx.compose.animation.SizeTransform",
            "androidx.compose.animation.core.tween",
            "androidx.compose.animation.fadeIn",
            "androidx.compose.animation.fadeOut",
            "androidx.compose.animation.togetherWith",
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.layout.Spacer",
            "androidx.compose.foundation.layout.padding",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.dp",
        )

    /**
     * The text of a field that its error shows or changes: it takes its space and it is seen little
     * by little in [duration] milliseconds, so what is under the field doesn't jump.
     */
    fun message(duration: String): String =
        """
        |/**
        | * The [message] of a field, or none if it is null, at [gap] from the layer before it. It grows
        | * and fades in, and goes the same way, or at once if the system has no animations.
        | */
        |@Composable
        |private fun $AnimatedMessage(
        |    message: String?,
        |    modifier: Modifier = Modifier,
        |    gap: Dp = 0.dp,
        |    content: @Composable (String) -> Unit,
        |) {
        |    val millis: Int = $duration
        |    AnimatedContent(
        |        targetState = message,
        |        modifier = modifier,
        |        transitionSpec = {
        |            fadeIn(tween(millis)) togetherWith
        |                fadeOut(tween(millis)) using
        |                SizeTransform { _, _ -> tween(millis) }
        |        },
        |    ) { shown ->
        |        if (shown == null) Spacer(modifier)
        |        else Box(modifier = Modifier.padding(top = gap)) { content(shown) }
        |    }
        |}
        |"""
            .trimMargin()

    /** The field says its error to the ones who don't see it. */
    val ErrorSemantics: String =
        """
        |/** The field has the error [message], which a screen reader says, or none if it is null. */
        |private fun Modifier.$FieldError(message: String?): Modifier = semantics {
        |    if (message != null) error(message)
        |}
        |"""
            .trimMargin()
}
