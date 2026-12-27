package com.javiersc.penpot.gradle.plugin.internal

/** The `ImageVector` of the drawing [named], called [name] in the code. */
internal fun StringBuilder.appendVector(
    named: PenpotNamedDrawing,
    name: String,
    indent: String,
    imports: MutableSet<String>,
    themeColors: Map<String, String> = emptyMap(),
) {
    val drawing: PenpotDrawing = named.drawing
    val colors: Map<String, String> = themeColors.entries.associate { it.value to it.key }
    appendLine("${indent}ImageVector.Builder(")
    appendLine("$indent        name = \"$name\",")
    appendLine("$indent        defaultWidth = ${drawing.width.short()}.dp,")
    appendLine("$indent        defaultHeight = ${drawing.height.short()}.dp,")
    appendLine("$indent        viewportWidth = ${drawing.width.short()}f,")
    appendLine("$indent        viewportHeight = ${drawing.height.short()}f,")
    appendLine("$indent    )")
    appendLine("$indent    .apply {")
    // The theme paints the board of a mask
    val layers: List<PenpotDrawingLayer> = if (named.isMask) drawing.maskLayers else drawing.layers
    layers.forEach { appendLayer(it, "$indent        ", imports, colors) }
    appendLine("$indent    }")
    appendLine("$indent    .build()")
}

private fun StringBuilder.appendLayer(
    layer: PenpotDrawingLayer,
    indent: String,
    imports: MutableSet<String>,
    /** The parameter with each color token of the theme. */
    colors: Map<String, String>,
) {
    when (layer) {
        is PenpotDrawnClip -> {
            imports += "androidx.compose.ui.graphics.vector.group"
            appendLine("${indent}group(clipPathData = addPathNodes(\"${layer.data}\")) {")
            layer.layers.forEach { appendLayer(it, "$indent    ", imports, colors) }
            appendLine("$indent}")
        }
        is PenpotDrawnPath -> {
            appendLine("${indent}addPath(")
            appendLine("$indent    pathData = addPathNodes(\"${layer.data}\"),")
            if (layer.isEvenOdd) {
                imports += "androidx.compose.ui.graphics.PathFillType"
                appendLine("$indent    pathFillType = PathFillType.EvenOdd,")
            }
            layer.fill?.let { fill ->
                appendLine("$indent    fill = ${brush(fill, imports, colors)},")
                if (fill.opacity != 1.0) {
                    appendLine("$indent    fillAlpha = ${fill.opacity.short()}f,")
                }
            }
            layer.stroke?.let { appendStroke(it, "$indent    ", imports, colors) }
            appendLine("$indent)")
        }
    }
}

private fun StringBuilder.appendStroke(
    stroke: PenpotDrawnStroke,
    indent: String,
    imports: MutableSet<String>,
    colors: Map<String, String>,
) {
    appendLine("${indent}stroke = ${brush(stroke.paint, imports, colors)},")
    if (stroke.paint.opacity != 1.0) {
        appendLine("${indent}strokeAlpha = ${stroke.paint.opacity.short()}f,")
    }
    appendLine("${indent}strokeLineWidth = ${stroke.width.short()}f,")
    stroke.cap?.let { cap ->
        imports += "androidx.compose.ui.graphics.StrokeCap"
        appendLine("${indent}strokeLineCap = StrokeCap.${cap.toPascalName()},")
    }
    stroke.join?.let { join ->
        imports += "androidx.compose.ui.graphics.StrokeJoin"
        appendLine("${indent}strokeLineJoin = StrokeJoin.${join.toPascalName()},")
    }
    stroke.miter?.let { appendLine("${indent}strokeLineMiter = ${it.short()}f,") }
}

private fun brush(
    paint: PenpotPaint,
    imports: MutableSet<String>,
    colors: Map<String, String>,
): String {
    imports += "androidx.compose.ui.graphics.Color"
    val gradient: PenpotDrawnGradient? = paint.gradient
    if (gradient == null) {
        imports += "androidx.compose.ui.graphics.SolidColor"
        colors[paint.token]?.let {
            return "SolidColor($it)"
        }
        return "SolidColor(${paint.color?.let { color(it, 1.0) } ?: "Color.Black"})"
    }
    imports += "androidx.compose.ui.graphics.Brush"
    imports += "androidx.compose.ui.geometry.Offset"
    fun offset(x: Double, y: Double): String = "Offset(${x.short()}f, ${y.short()}f)"
    val stops: String =
        gradient.stops.painted().joinToString { stop ->
            "${stop.offset.short()}f to ${color(stop.color, stop.opacity)}"
        }
    val start: String = offset(gradient.startX, gradient.startY)
    return if (gradient.isRadial) {
        "Brush.radialGradient($stops, center = $start, radius = ${gradient.radius.short()}f)"
    } else {
        val end: String = offset(gradient.endX, gradient.endY)
        "Brush.linearGradient($stops, start = $start, end = $end)"
    }
}

/** `#3e8e7e` with an opacity of 1 is `Color(0xFF3E8E7E)`. */
private fun color(hex: String, opacity: Double): String {
    val alpha: Int = Math.round(opacity.coerceIn(0.0, 1.0) * 255).toInt()
    val alphaHex: String = alpha.toString(16).padStart(2, '0')
    return "Color(0x${(alphaHex + hex.removePrefix("#")).uppercase()})"
}

/** `24.0` is `24`. */
private fun Double.short(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()
