package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.text(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    // The placeholder of a field with a value is drawn by the field
    if (shape === placeholderLayer && valueLayer != null) return null
    if (shape === valueLayer || shape === placeholderLayer) {
        return textField(shape, parent, parentShape)
    }
    val modifiers: MutableList<Call> = mutableListOf()
    modifiers += placement(shape, parent, parentShape)
    modifiers += effects(shape)
    val lineArguments: List<Arg> = lineArguments(shape, parent, parentShape)
    val textStyle: TextStyleCall? = textStyle(shape)
    val text: String =
        param(
            shape,
            type = "String",
            kind = ParamKind.Value,
            doc = "the text of `${layerPath(shape)}`.",
            name = ownName(shape, "text"),
        ) ?: return null
    if (textStyle == null) return null
    drawnTexts[text] = DrawnText(shape, textStyle, lineArguments)
    val isMessage: Boolean = isErrorText(shape)
    val arguments: List<Arg> =
        listOf(
            Arg("text", if (isMessage) "it" else text),
            Arg("style", call = textStyle.call),
        ) + lineArguments.ofBaseText() + listOfNotNull(smallest(shape))
    if (isCollapsible(shape)) {
        modifiers.add(
            0,
            Call(PenpotCollapse.text(generator.themePrefix), listOf(Arg("text", text))),
        )
    }
    // A text that gets smaller to fit has the lines of a size that isn't known here
    if (shrinkOf(shape) == null) {
        modifiers += baseline(shape)
    }
    if (shape.growType == "auto-width") {
        writing.imports += PenpotTextWidth.Imports
        writing.helpers += PenpotTextWidth.modifier(PenpotTextWidth.Function, "private")
        modifiers += Call(PenpotTextWidth.Function)
    }
    val line: List<Arg>? =
        if (shrinkOf(shape) != null) null
        else
            PenpotTextDecoration.arguments(
                    generator.themes,
                    generator.config.fonts,
                    shape.tokens["typography"],
                )
                ?.map { (name, value) -> Arg(name, value) }
    if (line != null) writing.imports += PenpotTextDecoration.Import
    val drawn =
        Call(
            function = PenpotBaseText.function(generator.themePrefix),
            arguments = arguments + line.orEmpty(),
            modifiers = modifiers,
        )
    if (!isMessage) return drawn
    // The message of the error takes the place of the text
    if (shape in nullableLayers) {
        conditions -= shape
        animatedMessages += shape
    }
    return animatedMessage("${PenpotFieldStates.Error} ?: $text", drawn)
}

/**
 * The least size of a text that gets smaller to fit, as `@shrink: value = type.title` says: the one
 * of that token. At that size it takes more lines rather than an ellipsis.
 */
private fun PenpotVariantWriter.smallest(shape: PenpotShape): Arg? {
    val shrink: PenpotShrink = shrinkOf(shape) ?: return null
    val smallest: String =
        tokenReference(shape, shrink.token, PenpotTokenKind.Typography, "typography") ?: return null
    return Arg("smallest", "$smallest.fontSize")
}

/** The ones of the base text, which says by itself that it ends with an ellipsis. */
internal fun List<Arg>.ofBaseText(): List<Arg> = filter { it.name != "overflow" }

internal fun PenpotVariantWriter.shrinkOf(shape: PenpotShape): PenpotShrink? =
    writing.marks.shrinks
        .firstOrNull { it.layer == shape.name.trim() }
        ?.takeIf { shrink ->
            // The text of another variant can be as small as its least size already
            val least: Double? = generator.themes.fontSize(shrink.token)
            val size: Double? = shape.tokens["typography"]?.let(generator.themes::fontSize)
            least == null || size == null || size > least
        }

/** The padding with the [values] of the board [shape]: see [PenpotYieldingPadding]. */
internal fun PenpotVariantWriter.flowPadding(
    shape: PenpotShape,
    isRow: Boolean,
    values: String,
): Call {
    if (!paddingYields(shape, isRow)) return Call("padding", listOf(Arg(null, values)))
    writing.imports += PenpotYieldingPadding.Imports
    writing.helpers += PenpotYieldingPadding.Helper
    return Call(PenpotYieldingPadding.Function, listOf(Arg(null, values)))
}

/** If [shape] is a row that centers a text as wide as its letters, with only layers. */
internal fun PenpotVariantWriter.paddingYields(shape: PenpotShape, isRow: Boolean): Boolean =
    isRow &&
        shape.wrap != "wrap" &&
        shape.justifyContent == "center" &&
        ((shape.padding["p2"] ?: 0.0) > 0.0 || (shape.padding["p4"] ?: 0.0) > 0.0) &&
        shape.children.any { it.type == "text" && it.growType == "auto-width" } &&
        shape.children.none { child ->
            child.name.endsWith(ListMark) ||
                generator.isCollapsed(child) ||
                child.type == "text" &&
                    (isCollapsible(child) ||
                        shrinkOf(child) != null ||
                        child === valueLayer ||
                        child === placeholderLayer)
        }

/**
 * Rests the letters of the text [shape] where Penpot does. One that [isCentered] can be in the
 * middle of a taller box, which is a field's.
 */
internal fun PenpotVariantWriter.baseline(shape: PenpotShape, isCentered: Boolean = false): Call {
    writing.imports += PenpotTextBaseline.Imports
    writing.helpers += PenpotTextBaseline.modifier(PenpotTextBaseline.Function, "private")
    return Call(
        PenpotTextBaseline.Function,
        PenpotTextBaseline.arguments(
                generator.themes,
                generator.config.fonts,
                shape.tokens["typography"],
            )
            .map { (name, value) -> Arg(name, value) } +
            listOfNotNull(Arg("isCentered", "true").takeIf { isCentered }),
    )
}
