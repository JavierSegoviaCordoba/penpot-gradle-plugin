package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * The fill: a color token, or a gradient; at the root of a component that takes it, its container
 * color or brush, with the design's fill as its default.
 */
internal fun PenpotVariantWriter.background(shape: PenpotShape, shapeExpression: String?): Call? {
    if (shape.fills.size > 1) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.prefix()}it has ${shape.fills.size} fills: use one",
        )
        return null
    }
    val fill: JsonObject? = shape.fills.singleOrNull()
    // The argument, `color` or `brush`, and its value
    val value: Pair<String, String>? =
        when {
            // A copy can give it a color
            fill == null ->
                styleParameter(shape, PenpotLayerStyle.Color)?.let {
                    "color" to "$it ?: Color.Transparent"
                }
            // The glow of a photo is a layer, as a default can't read its color
            fill.containsKey("gradient") &&
                writing.marks.shadowFromImage &&
                shape === variant.root -> {
                problem(
                    PenpotComponentRule.Annotations,
                    "the root board: the component has " +
                        "`${PenpotMarks.said(PenpotMarks.ShadowFromImage)}`, and its " +
                        "fill is a gradient, which the color of the photo can't " +
                        "change: put the glow in a layer under the photo",
                )
                return null
            }
            fill.containsKey("gradient") ->
                gradient(shape, shape, fill, inImageColor = writing.marks.shadowFromImage)?.let {
                    "brush" to it
                }
            else -> {
                val color: String = fill.text("color")
                tokenReference(
                        shape,
                        shape.tokens["fill"],
                        PenpotTokenKind.Color,
                        "fill",
                    ) {
                        "${shape.prefix()}the fill $color has no token: " +
                            generator.hints.applyColor(color)
                    }
                    ?.let { color ->
                        val isRoot: Boolean = shape === variant.root
                        "color" to
                            if (isRoot) color
                            else
                                styled(
                                    shape,
                                    PenpotLayerStyle.Color,
                                    stateColor(shape, layerColor(shape, color)),
                                )
                    }
            }
        }
    if (shape === variant.root && writing.style.container != null) {
        writing.imports += PenpotComponentImports.Background
        val brush: Boolean = writing.style.container == "Brush"
        styleDefault(writing.style.containerName) {
            when {
                value == null && brush ->
                    "SolidColor(Color.Transparent)"
                        .also {
                            writing.imports += PenpotComponentImports.SolidColor
                        }
                value == null -> "Color.Transparent"
                brush && value.first == "color" ->
                    "SolidColor(${value.second})"
                        .also { writing.imports += PenpotComponentImports.SolidColor }
                else -> value.second
            }
        }
        val fillShape: String? = if (brush) shapeExpression else fillShape(shape, shapeExpression)
        return Call(
            "background",
            listOfNotNull(
                if (brush) Arg("brush", writing.style.containerName)
                else
                    Arg(
                        "color",
                        hoverColor(shape, stateColor(shape, writing.style.containerName)),
                    ),
                fillShape?.let { Arg("shape", it) },
            ),
        )
    }
    if (value == null) return null
    writing.imports += PenpotComponentImports.Background
    val fillShape: String? =
        if (value.first == "color") fillShape(shape, shapeExpression) else shapeExpression
    return Call(
        "background",
        listOfNotNull(
            Arg(
                value.first,
                if (value.first == "color") hoverColor(shape, value.second) else value.second,
            ),
            fillShape?.let { Arg("shape", it) },
        ),
    )
}

/**
 * The shape of a fill, and of the content of a board that clips it, which end under the middle of
 * the opaque inner border of the layer, if it has one: with the same edge both are antialiased
 * there, and the fill shows as a line around the border, as a dark corner around a white one.
 */
internal fun PenpotVariantWriter.fillShape(shape: PenpotShape, shapeExpression: String?): String? {
    if (shapeExpression == null) return null
    val stroke: JsonObject? = shape.strokes.singleOrNull()
    val alignment: String = stroke?.text("alignment").orEmpty().ifEmpty { "inner" }
    if (alignment !in FillInsets) return shapeExpression
    // The fill shows between its dashes
    if (stroke != null && stroke.strokeStyle != "solid") return shapeExpression
    fun isOpaque(token: String?): Boolean =
        token != null && !generator.themes.canBeTranslucent(token)
    val border: String =
        stateBorder(shape)
            ?: copyBorder(shape)
            ?: if (shape === variant.root && writing.style.border) {
                val colors: List<String?> =
                    writing.component.variants.map { it.root.tokens["strokeColor"] } +
                        generator.copiesByComponent[writing.component.name].orEmpty().map {
                            it.overrides?.tokens?.get("strokeColor")
                        }
                if (colors.none(::isOpaque)) return shapeExpression
                "border"
            } else {
                if (stroke == null || !isOpaque(shape.tokens["strokeColor"])) {
                    return shapeExpression
                }
                // `border` reports the tokens that the stroke misses
                val color: String =
                    tokenReference(
                        shape,
                        shape.tokens["strokeColor"],
                        PenpotTokenKind.Color,
                        "strokeColor",
                    ) ?: return shapeExpression
                val width: String =
                    tokenReference(
                        shape,
                        shape.strokeWidthToken,
                        PenpotTokenKind.Dp,
                        "strokeWidth",
                    ) ?: return shapeExpression
                writing.imports += PenpotComponentImports.BorderStroke
                "BorderStroke($width, $color)"
            }
    writing.imports += FillShapeImports
    // A class of each file, as private classes of a package can't share a name
    val isOuter: Boolean = alignment == "outer"
    val shapeClass: String = writing.functionName + (if (isOuter) "Outer" else "") + FillShapeClass
    writing.helpers +=
        FillShape.replace(FillShapeClass, shapeClass)
            .replace(FillInsets.getValue("inner"), FillInsets.getValue(alignment))
    return "$shapeClass($shapeExpression, $border)"
}

/**
 * A gradient fill of [values], as `ChipFractionGradient(…)`: its ends are fractions of the size, as
 * Penpot keeps them, and its colors are raw, as Penpot can't bind tokens to the stops of a
 * gradient.
 */
internal fun PenpotVariantWriter.gradient(
    shape: PenpotShape,
    values: PenpotShape,
    fill: JsonObject,
    inImageColor: Boolean = false,
): String? {
    val gradient: JsonObject = fill["gradient"] as? JsonObject ?: return null
    fun number(key: String, default: Double = 0.0): Double =
        (gradient[key] as? JsonPrimitive)?.doubleOrNull ?: default
    val type: String = gradient.text("type")
    val radial: Boolean =
        when (type) {
            "linear" -> false
            "radial" -> {
                val square: Boolean = kotlin.math.abs(values.width - values.height) <= SizeTolerance
                if (!square || kotlin.math.abs(number("width", 1.0) - 1.0) > 0.01) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}its radial gradient is in a layer of " +
                            "${values.width.designNumber()} × ${values.height.designNumber()}, " +
                            "with width ${number("width", 1.0).designNumber()}: use a " +
                            "square layer and the width 1, or a linear gradient",
                    )
                    return null
                }
                true
            }
            else -> {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}the gradient `$type` is not supported: use a " +
                        "linear or a radial one",
                )
                return null
            }
        }
    val opacity: Double = (fill["opacity"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
    val stops: List<String> =
        (gradient["stops"] as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .sortedBy { (it["offset"] as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
            .map { stop ->
                val offset: Double = (stop["offset"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                val stopOpacity: Double = (stop["opacity"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
                val color: String =
                    rawColor(stop.text("color"), stopOpacity * opacity)
                        ?: run {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}the gradient color " +
                                    "`${stop.text("color")}` is not a color: set one",
                            )
                            return null
                        }
                "${offset.designNumber()}f to $color"
            }
    writing.imports += FractionGradientImports
    // A class of each file, as private classes of a package can't share a name
    val gradientClass = "${writing.functionName}$FractionGradientClass"
    writing.helpers += FractionGradient.replace(FractionGradientClass, gradientClass)
    fun offset(x: String, y: String): String =
        "Offset(${number(x).designNumber()}f, ${number(y).designNumber()}f)"
    // The glow of a photo is in its color, with the design's tones as the fallback
    val imageStops: String =
        if (!inImageColor) ""
        else {
            usesImageColor = true
            writing.imports += StopsInImageColorImports
            writing.helpers += StopsInImageColor
            ".inImageColorTones($ImageColor)"
        }
    return "$gradientClass(start = ${offset("startX", "startY")}, " +
        "end = ${offset("endX", "endY")}, " +
        "stops = listOf(${stops.joinToString()})$imageStops" +
        (if (radial) ", radial = true" else "") +
        ")"
}
