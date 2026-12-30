package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * The stroke: `border` inside, or a helper that draws it outside or centered on the outline; at the
 * root of a component that takes it, its border, with the design's stroke as its default.
 */
internal fun PenpotVariantWriter.border(shape: PenpotShape, shapeExpression: String?): List<Call> {
    if (shape.strokes.size > 1) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}it has ${shape.strokes.size} strokes: use one",
        )
        return emptyList()
    }
    val stroke: JsonObject? = shape.strokes.singleOrNull()
    val alignment: String = stroke?.text("alignment")?.ifEmpty { null } ?: "inner"
    fun shapeArgument(): String =
        shapeExpression
            ?: "RectangleShape".also { writing.imports += PenpotComponentImports.RectangleShape }
    stateBorder(shape)?.let {
        return listOf(borderHelper("inner", it, shapeArgument()))
    }
    if (shape === variant.root && writing.style.border) {
        styleDefault("border") {
            stroke?.let {
                borderStroke(shape, it, shape.tokens, shape.strokeWidthToken)
            } ?: "null"
        }
        if (stroke != null && stroke.isInnerDashes) {
            writing.imports += dashesImports(stroke) + PenpotComponentImports.BorderStroke
            writing.helpers += dashes(stroke, DashesStroke.Border)
            return listOf(
                Call(
                    "${stroke.strokeStyle}Border",
                    listOf(Arg(null, "border"), Arg(null, shapeArgument())),
                )
            )
        }
        return listOf(borderHelper(alignment, "border", shapeArgument()))
    }
    copyBorder(shape)?.let {
        return listOf(borderHelper(alignment, it, shapeArgument()))
    }
    if (stroke == null) return emptyList()
    stroke.child(PenpotSideBorder.Key)?.let { sides ->
        return listOfNotNull(sideBorder(shape, stroke, sides, alignment))
    }
    val strokeStyle: String = stroke.strokeStyle
    if (strokeStyle in DashStyles) {
        if (alignment != "inner") {
            problem(
                PenpotComponentRule.Unsupported,
                "${shape.prefix()}the $strokeStyle stroke is `$alignment`: align it inside",
            )
            return emptyList()
        }
        val (width: String, color: String) =
            strokeTokens(shape, stroke, shape.tokens, shape.strokeWidthToken) ?: return emptyList()
        writing.imports += dashesImports(stroke)
        val helper: String = dashes(stroke, DashesStroke.Tokens)
        val helperOrNone: String = dashes(stroke, DashesStroke.TokensOrNone)
        if (canBeHairline(shape.strokeWidthToken)) {
            writing.helpers -= helper
            writing.helpers += helperOrNone
        } else if (helperOrNone !in writing.helpers) {
            writing.helpers += helper
        }
        return listOf(
            Call(
                "${strokeStyle}Border",
                listOf(
                    Arg("width", width),
                    Arg("color", color),
                    Arg("shape", shapeArgument()),
                ),
            )
        )
    }
    if (alignment == "inner" && !canBeHairline(shape.strokeWidthToken)) {
        val (width: String, color: String) =
            strokeTokens(shape, stroke, shape.tokens, shape.strokeWidthToken) ?: return emptyList()
        writing.imports += PenpotComponentImports.Border
        return listOf(
            Call(
                "border",
                listOfNotNull(
                    Arg("width", width),
                    Arg("color", color),
                    shapeExpression?.let { Arg("shape", it) },
                ),
            )
        )
    }
    val border: String =
        borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken) ?: return emptyList()
    return listOf(borderHelper(alignment, border, shapeArgument()))
}

/** The `sideBorder(color = …, bottom = …)` of a stroke of some [sides] of [shape]. */
internal fun PenpotVariantWriter.sideBorder(
    shape: PenpotShape,
    stroke: JsonObject,
    sides: JsonObject,
    alignment: String,
): Call? {
    val isSquare: Boolean = shape.radius.values.all { it == 0.0 }
    val isSolid: Boolean = stroke.text("style").ifEmpty { "solid" } == "solid"
    if (alignment != "inner" || !isSolid || !isSquare) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}its stroke has another width at each side: make it " +
                "solid, inside and with square corners, or give the four sides one " +
                "width",
        )
        return null
    }
    val color: String =
        tokenReference(
            shape,
            shape.tokens["strokeColor"],
            PenpotTokenKind.Color,
            "strokeColor",
        ) {
            "${shape.prefix()}the stroke ${stroke.text("color")} has no token: " +
                generator.hints.applyColor(stroke.text("color"))
        } ?: return null
    val widths: List<Arg> =
        PenpotSideBorder.drawn(sides).map { (key, width) ->
            val side: String = PenpotSideBorder.Sides.getValue(key)
            val token: String =
                tokenReference(shape, shape.tokens[key], PenpotTokenKind.Dp, key) {
                    "${shape.prefix()}the stroke width ${width.designNumber()} at its $side " +
                        "has no token: " +
                        generator.hints.apply(PenpotTokenHints.Kind.Border, width)
                } ?: return null
            Arg(side, token)
        }
    writing.imports += PenpotSideBorder.Imports
    writing.helpers += PenpotSideBorder.modifier("sideBorder", "private")
    return Call("sideBorder", listOf(Arg("color", color)) + widths)
}

/** The border of [shape] if a copy changes it, over the one of the design; else null. */
internal fun PenpotVariantWriter.copyBorder(shape: PenpotShape): String? {
    val parameter: String = styleParameter(shape, PenpotLayerStyle.Border) ?: return null
    val stroke: JsonObject = shape.strokes.singleOrNull() ?: return parameter
    val design: String =
        borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken) ?: return parameter
    return "$parameter ?: $design"
}

/** `innerBorder`, `outerBorder` or `centerBorder`, which draw a `BorderStroke?`. */
internal fun PenpotVariantWriter.borderHelper(
    alignment: String,
    border: String,
    shape: String,
): Call {
    writing.imports += PenpotComponentImports.BorderStroke
    val function: String =
        when (alignment) {
            "outer" ->
                "outerBorder"
                    .also {
                        writing.imports += OuterBorderImports
                        writing.helpers += OuterBorder
                    }
            "center" ->
                "centerBorder"
                    .also {
                        writing.imports += CenterBorderImports
                        writing.helpers += CenterBorder
                    }
            else ->
                "innerBorder"
                    .also {
                        writing.imports += InnerBorderImports
                        writing.helpers += InnerBorder
                    }
        }
    return Call(function, listOf(Arg(null, border), Arg(null, shape)))
}

/**
 * `BorderStroke(width, color)` of a stroke, with its tokens. One that isn't solid is only the
 * border of a root, which draws its dashes, or of a copy of it.
 */
internal fun PenpotVariantWriter.borderStroke(
    shape: PenpotShape,
    stroke: JsonObject,
    tokens: Map<String, String>,
    widthToken: String?,
): String? {
    val strokeStyle: String = stroke.strokeStyle
    val isDrawn: Boolean =
        shape.component != null ||
            shape === variant.root && writing.style.border && stroke.isInnerDashes
    if (strokeStyle != "solid" && !isDrawn) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}the stroke is `$strokeStyle`, and only a solid one is " +
                "supported here: make it solid",
        )
        return null
    }
    val (width: String, color: String) =
        strokeTokens(shape, stroke, tokens, widthToken) ?: return null
    writing.imports += PenpotComponentImports.BorderStroke
    val border = "BorderStroke($width, $color)"
    if (!canBeHairline(widthToken)) return border
    writing.imports += PenpotComponentImports.Dp
    return "$border.takeIf { it.width > 0.dp }"
}

/** The width of a stroke is 0 in some theme, which Compose draws as a hairline. */
internal fun PenpotVariantWriter.canBeHairline(widthToken: String?): Boolean =
    widthToken != null && generator.themes.canBe(widthToken, 0.0)

/** The width and color tokens of a stroke, or null with a problem. */
internal fun PenpotVariantWriter.strokeTokens(
    shape: PenpotShape,
    stroke: JsonObject,
    tokens: Map<String, String>,
    widthToken: String?,
): Pair<String, String>? {
    val strokeStyle: String = stroke.strokeStyle
    if (stroke.containsKey("gradient")) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}its stroke is a gradient, which is not supported: apply a " +
                "color token to it",
        )
        return null
    }
    if (strokeStyle !in setOf("solid", "dashed", "dotted")) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}the stroke is `$strokeStyle`, and only solid, dashed " +
                "and dotted ones are supported: use one of them",
        )
    }
    val width: Double = (stroke["width"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
    val color: String? =
        tokenReference(
            shape,
            tokens["strokeColor"],
            PenpotTokenKind.Color,
            "strokeColor",
        ) {
            "${shape.prefix()}the stroke ${stroke.text("color")} has no token: " +
                generator.hints.applyColor(stroke.text("color"))
        }
    val widthReference: String? =
        tokenReference(shape, widthToken, PenpotTokenKind.Dp, "strokeWidth") {
            "${shape.prefix()}the stroke width ${width.designNumber()} has no token: " +
                generator.hints.apply(PenpotTokenHints.Kind.Border, width)
        }
    if (color == null || widthReference == null) return null
    return widthReference to color
}
