package com.javiersc.penpot.gradle.plugin.internal

/**
 * The alignment of a layer in a board without layout, or with an absolute position in one with it,
 * as `Alignment.TopEnd`, or null at the top start. It comes only from its Penpot constraints, as
 * Penpot resizes it: the edge of each one, where it is at no distance, its center, or both edges,
 * which it fills. Any other place is a [PenpotComponentRule.Layout] problem, as a distance needs a
 * token, which only the padding of a layout has: see also [outset].
 */
internal fun PenpotVariantWriter.boxAlignment(shape: PenpotShape, parent: PenpotShape): String? {
    val axes: List<AxisPlacement> =
        listOf(
            axisPlacement(shape, parent, horizontal = true),
            axisPlacement(shape, parent, horizontal = false),
        )
    val distances: List<Distance> =
        axes
            .zip(listOf(true, false).map { outset(shape, parent, horizontal = it) })
            .filter { (axis, outset) -> axis.constraint == null && outset.isEmpty() }
            .flatMap { (axis) -> axis.distances }
    fun List<Distance>.text(): String {
        val texts: List<String> = map {
            val side: String = if (it.value < 0) "outside the ${it.from}" else "from the ${it.from}"
            "${kotlin.math.abs(it.value).designNumber()} $side"
        }
        if (texts.size == 1) return texts.single()
        return texts.dropLast(1).joinToString() + " and " + texts.last()
    }
    axes.forEach { axis ->
        val constraint: String = axis.constraint ?: return@forEach
        problem(
            PenpotComponentRule.Layout,
            "${shape.what()} is ${axis.distances.text()} of ${parent.what()}: set its " +
                "constraint to $constraint, which is where it is",
        )
    }
    if (distances.isNotEmpty()) {
        val fix: String =
            if (distances.any { it.value < 0 && it.from != BoardCenter }) {
                val paddings: List<String> =
                    OutsetPaddingSides.filter { shape.tokens[it] != null }
                        .mapNotNull { shape.padding[it]?.designNumber() }
                        .distinct()
                // A layer has no token for its place, so its padding is the one of it
                "move it to the edge, or make it stick out as much as one of its " +
                    "paddings with a token" +
                    if (paddings.isEmpty()) ""
                    else
                        ", which ${if (paddings.size == 1) "is" else "are"} " +
                            paddings.joinToString(" and ")
            } else {
                "put it in an `overlay` board over ${parent.what()}, with the " +
                    "constraints Left & Right and Top & Bottom at 0 from its edges, a " +
                    "flex layout, and a `space.*` token as its padding"
            }
        problem(
            PenpotComponentRule.Layout,
            "${shape.what()} is ${distances.text()} of ${parent.what()}: $fix",
        )
    }
    val (horizontal: String, vertical: String) = axes.map { it.alignment }
    return when {
        vertical == "Center" && horizontal == "Center" -> "Alignment.Center"
        vertical == "Top" && horizontal == "Start" -> null
        else -> "Alignment.$vertical$horizontal"
    }
}

/** Where [shape] is in [parent] along one axis, from its constraint. */
internal fun PenpotVariantWriter.axisPlacement(
    shape: PenpotShape,
    parent: PenpotShape,
    horizontal: Boolean,
): AxisPlacement {
    val (start: String, end: String) = if (horizontal) "left" to "right" else "top" to "bottom"
    val near: Double = if (horizontal) shape.x else shape.y
    val far: Double =
        if (horizontal) parent.width - shape.width - near else parent.height - shape.height - near
    fun atEdge(distance: Double): Boolean = kotlin.math.abs(distance) <= EdgeTolerance
    val offCenter: Double = (near - far) / 2
    val centered: Boolean = kotlin.math.abs(offCenter) <= CenterTolerance
    // The constraint of the place where the layer is, to name it in the problem
    val place: String? =
        when {
            atEdge(near) && atEdge(far) -> if (horizontal) "Left & Right" else "Top & Bottom"
            atEdge(near) -> if (horizontal) "Left" else "Top"
            atEdge(far) -> if (horizontal) "Right" else "Bottom"
            centered -> BoardCenter.replaceFirstChar(Char::uppercase)
            else -> null
        }
    fun placement(
        alignment: String,
        distances: List<Distance>,
        constraint: String? = place,
    ): AxisPlacement =
        if (distances.isEmpty()) AxisPlacement(alignment)
        else AxisPlacement(alignment, distances, constraint)
    val first: String = if (horizontal) "Start" else "Top"
    val last: String = if (horizontal) "End" else "Bottom"
    val constraint: String =
        if (horizontal) shape.horizontalConstraint else shape.verticalConstraint
    return when (constraint) {
        start -> placement(first, listOf(Distance(near, start)).filterNot { atEdge(near) })
        end -> placement(last, listOf(Distance(far, end)).filterNot { atEdge(far) })
        "center" ->
            placement(
                "Center",
                listOf(Distance(kotlin.math.abs(offCenter), BoardCenter)).filterNot {
                    centered
                },
            )
        "leftright",
        "topbottom" ->
            placement(
                first,
                listOf(Distance(near, start), Distance(far, end)).filterNot {
                    atEdge(it.value)
                },
                constraint = null,
            )
        else -> {
            val options: String =
                if (horizontal) "Left, Center, Right or Left & Right"
                else "Top, Center, Bottom or Top & Bottom"
            problem(
                PenpotComponentRule.Layout,
                "${shape.what()} has the constraint `$constraint` in " +
                    "${parent.what()}, which resizes it with the board: set it to " +
                    (place ?: options),
            )
            AxisPlacement(first)
        }
    }
}

internal fun PenpotVariantWriter.padding(
    shape: PenpotShape,
    values: Map<String, Double>,
    keys: List<String>,
    what: String,
): Call? {
    val arguments: List<Arg> = paddingArguments(shape, values, keys, what) ?: return null
    if (arguments.isEmpty()) return null
    writing.imports += PenpotComponentImports.Padding
    return Call("padding", arguments)
}

/** `PaddingValues(…)` of a padding, as the default or the override of `contentPadding`. */
internal fun PenpotVariantWriter.paddingValues(
    shape: PenpotShape,
    values: Map<String, Double>,
    keys: List<String>,
    what: String,
    tokens: Map<String, String> = shape.tokens,
): String {
    writing.imports += PenpotComponentImports.PaddingValues
    val arguments: List<Arg> =
        paddingArguments(shape, values, keys, what, tokens)?.takeIf { it.isNotEmpty() }
            ?: listOf(Arg(null, "0.dp")).also { writing.imports += PenpotComponentImports.Dp }
    return Call("PaddingValues", arguments).inline()
}

/**
 * The arguments of `padding(…)` or `PaddingValues(…)`, none without padding, or null if a side has
 * no token.
 */
internal fun PenpotVariantWriter.paddingArguments(
    shape: PenpotShape,
    values: Map<String, Double>,
    keys: List<String>,
    what: String,
    tokens: Map<String, String> = shape.tokens,
): List<Arg>? {
    // top, end, bottom, start, as Penpot's p1, p2, p3 and p4.
    val sides: List<String?> =
        keys.zip(listOf("top", "end", "bottom", "start")).map { (key, side) ->
            val value: Double = values[key] ?: 0.0
            if (value == 0.0 && !generator.canDiffer(tokens[key])) "0"
            else if (value < 0.0) {
                problem(
                    PenpotComponentRule.Layout,
                    "${shape.prefix()}$what $side ${value.designNumber()} is negative, which " +
                        "Compose doesn't draw: use an absolute position to overlap it",
                )
                null
            } else
                tokenReference(shape, tokens[key], PenpotTokenKind.Dp, key) {
                    "${shape.prefix()}$what $side ${value.designNumber()} has no token: " +
                        generator.hints.apply(PenpotTokenHints.Kind.Spacing, value)
                }
        }
    val references: List<String> = sides.filterNotNull()
    if (references.size != sides.size) return null
    val (top, end, bottom, start) = references
    if (listOf(top, end, bottom, start).all { it == "0" }) return emptyList()
    fun dp(value: String): String =
        if (value == "0") "0.dp".also { writing.imports += PenpotComponentImports.Dp } else value
    return when {
        top == end && end == bottom && bottom == start -> listOf(Arg(null, top))
        start == end && top == bottom ->
            listOfNotNull(
                Arg("horizontal", start).takeIf { start != "0" },
                Arg("vertical", top).takeIf { top != "0" },
            )
        else ->
            listOf("start" to start, "top" to top, "end" to end, "bottom" to bottom)
                .filter { it.second != "0" }
                .map { Arg(it.first, dp(it.second)) }
    }
}
