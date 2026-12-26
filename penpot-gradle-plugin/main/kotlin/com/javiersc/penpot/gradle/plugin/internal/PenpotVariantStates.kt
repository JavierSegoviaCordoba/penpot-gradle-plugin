package com.javiersc.penpot.gradle.plugin.internal

/** The names of the boards from the root to [shape], and its own one. */
internal fun PenpotVariantWriter.pathOf(
    shape: PenpotShape,
    from: PenpotShape = variant.root,
): List<String>? {
    if (shape === from) return emptyList()
    return from.children.firstNotNullOfOrNull { child ->
        pathOf(shape, child)?.let { listOf(child.name) + it }
    }
}

/**
 * The name of the value of [shape] that changes with the states of a field, over [base], or null if
 * [read] gives them the same one: [read] is what they change, and [write] its code.
 */
internal fun <T> PenpotVariantWriter.stateValue(
    shape: PenpotShape,
    kind: StateValue.Kind,
    read: (PenpotShape) -> T,
    write: (PenpotShape) -> String?,
    base: () -> String?,
): String? {
    if (focusedState == null && errorState == null) return null
    val path: List<String> = pathOf(shape) ?: return null
    fun changed(state: PenpotDrawnStates.State?): String? {
        val (default: PenpotShape, drawn: PenpotShape) = state?.layers(path) ?: return null
        return if (read(default) == read(drawn)) null else write(drawn)
    }
    val focused: String? = changed(focusedState)
    val error: String? = changed(errorState)
    if (focused == null && error == null) return null
    val layer: String = if (shape === variant.root) "" else shape.name
    val name: String = "$layer state ${kind.name}".trim().toCamelName()
    val value = StateValue(kind, base() ?: return null, focused, error)
    stateValues[name] = value
    when (kind) {
        StateValue.Kind.Color -> {
            writing.imports += PenpotFieldStates.ColorImports
            writing.helpers += PenpotFieldStates.color(writing.stateDuration)
        }
        StateValue.Kind.Border -> {
            writing.imports += PenpotFieldStates.BorderImports
            writing.helpers += PenpotFieldStates.border(writing.stateDuration)
        }
    }
    return name
}

/** The color of [shape], which is [color] but in the states of a field that change it. */
internal fun PenpotVariantWriter.stateColor(shape: PenpotShape, color: String): String {
    fun token(shape: PenpotShape): String? =
        if (shape.component != null) shape.colors.singleOrNull() else shape.tokens["fill"]
    return stateValue(
        shape,
        StateValue.Kind.Color,
        read = ::token,
        write = { tokenReference(it, token(it), PenpotTokenKind.Color, "fill") },
        base = { color },
    ) ?: color
}

/**
 * The border of [shape] if it changes with the states of a field, as `fieldStateBorder`, else null.
 */
internal fun PenpotVariantWriter.stateBorder(shape: PenpotShape): String? {
    fun stroke(shape: PenpotShape): String? =
        shape.strokes.singleOrNull().let { stroke ->
            if (stroke == null) "null"
            else borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken)
        }
    return stateValue(
        shape,
        StateValue.Kind.Border,
        read = {
            listOf(it.strokes.size, it.tokens["strokeColor"], it.strokeWidthToken)
        },
        write = { drawn ->
            if (
                drawn.strokes.any {
                    it.text("alignment").ifEmpty { "inner" } != "inner"
                }
            ) {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}the border of a state of the field isn't inside " +
                        "of it: align it inside",
                )
            }
            stroke(drawn)
        },
        base = {
            if (shape === variant.root && writing.style.border) {
                styleDefault("border") { stroke(shape) ?: "null" }
                "border"
            } else {
                // A copy changes the one without focus nor error
                copyBorder(shape) ?: stroke(shape)
            }
        },
    )
}

/** [shape] is the text with the message of the error of a field. */
internal fun PenpotVariantWriter.isErrorText(shape: PenpotShape): Boolean =
    errorState != null && shape.type == "text" && shape.name.trim() == writing.marks.error

/**
 * The drop shadows of [root], of a component marked with `@shadow-from-image`, in the most vivid
 * color of its photo, the only `Painter` parameter, `imageColor`; or null with a violation, without
 * a single photo, or with a drop shadow without a token.
 */
internal fun PenpotVariantWriter.shadowsFromImage(root: Call): Call? {
    val mark: String = PenpotMarks.mark(PenpotMarks.ShadowFromImage)
    val photos: List<Param> = params.filter {
        it.list == null && it.type.removeSuffix("?") == "Painter"
    }
    val photo: Param =
        photos.singleOrNull()
            ?: run {
                problem(
                    PenpotComponentRule.Annotations,
                    if (photos.isEmpty()) {
                        "the annotation has `$mark`, and the component has no photo " +
                            "nor copy of an image to take the color of its shadows " +
                            "and glows from: add one, or remove the mark"
                    } else {
                        "the annotation has `$mark`, and the component has the " +
                            "photos ${photos.joinToString(" and ") { "`${it.name}`" }}: " +
                            "keep one, to take the color of its shadows and glows from"
                    },
                )
                return null
            }
    imagePhoto = photo
    var hasShadows = false
    fun Call.colored(): Call {
        val isShadows: Boolean =
            function in DropShadowsFunctions && arguments.getOrNull(1)?.value == "shadows"
        if (isShadows) hasShadows = true
        return copy(
            arguments =
                if (!isShadows) arguments
                else
                    arguments.mapIndexed { index, arg ->
                        if (index == 1) arg.copy(value = "shadows.inImageColor($ImageColor)")
                        else arg
                    },
            modifiers = modifiers.map { it.colored() },
            children = children?.map { it.colored() },
        )
    }
    val colored: Call = root.colored()
    // A variant without drop shadows, as `effect=none`, doesn't read the color
    val drawsShadows: Boolean =
        variant.root.shadows.any { !it.isInner } ||
            generator.hasTokenShadow(variant.root, inner = false)
    // Its color is the photo's, so it can be raw, as a negative spread needs it to be
    if (hasShadows && drawsShadows) {
        usesImageColor = true
        writing.imports += listOf(PenpotComponentImports.Color, PenpotComponentImports.Shadow)
        writing.helpers += ShadowsInImageColor
    }
    return colored
}
