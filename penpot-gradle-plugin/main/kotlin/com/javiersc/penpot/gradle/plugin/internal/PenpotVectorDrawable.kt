package com.javiersc.penpot.gradle.plugin.internal

/**
 * Writes a drawing as a vector drawable, the XML of the vectors in the resources of Compose, which
 * draws the same in all of its platforms: the paths of the drawing with their fills, strokes and
 * gradients.
 */
internal object PenpotVectorDrawable {

    private const val Black: String = "#000000"

    fun write(
        comment: String,
        width: Double,
        height: Double,
        layers: List<PenpotDrawingLayer>,
    ): String = buildString {
        appendLine("<!-- $comment -->")
        appendLine("<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"")
        appendLine("    xmlns:aapt=\"http://schemas.android.com/aapt\"")
        appendLine("    android:width=\"${width.short()}dp\"")
        appendLine("    android:height=\"${height.short()}dp\"")
        appendLine("    android:viewportWidth=\"${width.short()}\"")
        appendLine("    android:viewportHeight=\"${height.short()}\">")
        layers.forEach { appendLayer(it, "    ") }
        appendLine("</vector>")
    }

    private fun StringBuilder.appendLayer(layer: PenpotDrawingLayer, indent: String) {
        when (layer) {
            is PenpotDrawnClip -> {
                appendLine("$indent<group>")
                appendLine("$indent    <clip-path android:pathData=\"${layer.data}\" />")
                layer.layers.forEach { appendLayer(it, "$indent    ") }
                appendLine("$indent</group>")
            }
            is PenpotDrawnPath -> appendPath(layer, indent)
        }
    }

    private fun StringBuilder.appendPath(path: PenpotDrawnPath, indent: String) {
        val fill: PenpotPaint? = path.fill
        val stroke: PenpotDrawnStroke? = path.stroke
        val attributes: List<Pair<String, String>> =
            listOfNotNull(
                "pathData" to path.data,
                ("fillType" to "evenOdd").takeIf { path.isEvenOdd },
                fill?.solid()?.let { "fillColor" to it },
                fill?.alpha()?.let { "fillAlpha" to it },
                stroke?.paint?.solid()?.let { "strokeColor" to it },
                stroke?.paint?.alpha()?.let { "strokeAlpha" to it },
                stroke?.let { "strokeWidth" to it.width.short() },
                stroke?.cap?.let { "strokeLineCap" to it },
                stroke?.join?.let { "strokeLineJoin" to it },
                stroke?.miter?.let { "strokeMiterLimit" to it.short() },
            )
        val gradients: List<Pair<String, PenpotDrawnGradient>> =
            listOfNotNull(
                fill?.gradient?.let { "fillColor" to it },
                stroke?.paint?.gradient?.let { "strokeColor" to it },
            )
        append("$indent<path")
        attributes.forEach { (name, value) -> append("\n$indent    android:$name=\"$value\"") }
        if (gradients.isEmpty()) {
            appendLine(" />")
            return
        }
        appendLine(">")
        gradients.forEach { (name, gradient) ->
            appendLine("$indent    <aapt:attr name=\"android:$name\">")
            appendGradient(gradient, "$indent        ")
            appendLine("$indent    </aapt:attr>")
        }
        appendLine("$indent</path>")
    }

    private fun StringBuilder.appendGradient(gradient: PenpotDrawnGradient, indent: String) {
        val attributes: List<Pair<String, String>> =
            if (gradient.isRadial) {
                listOf(
                    "type" to "radial",
                    "centerX" to gradient.startX.short(),
                    "centerY" to gradient.startY.short(),
                    "gradientRadius" to gradient.radius.short(),
                )
            } else {
                listOf(
                    "type" to "linear",
                    "startX" to gradient.startX.short(),
                    "startY" to gradient.startY.short(),
                    "endX" to gradient.endX.short(),
                    "endY" to gradient.endY.short(),
                )
            }
        appendLine(
            attributes.joinToString(" ", prefix = "$indent<gradient ", postfix = ">") {
                "android:${it.first}=\"${it.second}\""
            }
        )
        gradient.stops.painted().forEach { stop ->
            val color: String = color(stop.color, stop.opacity)
            appendLine(
                "$indent    <item android:offset=\"${stop.offset.short()}\" android:color=\"$color\" />"
            )
        }
        appendLine("$indent</gradient>")
    }

    /** The color without a gradient; the one of a mask is black, as the theme paints it. */
    private fun PenpotPaint.solid(): String? =
        if (gradient == null) color(color ?: Black, opacity = 1.0) else null

    private fun PenpotPaint.alpha(): String? = opacity.takeIf { it != 1.0 }?.short()

    /** `#3e8e7e` with an opacity of 1 is `#FF3E8E7E`. */
    private fun color(hex: String, opacity: Double): String {
        val alpha: Int = Math.round(opacity.coerceIn(0.0, 1.0) * 255).toInt()
        return "#" + (alpha.toString(16).padStart(2, '0') + hex.removePrefix("#")).uppercase()
    }

    /** `24.0` is `24`. */
    private fun Double.short(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()
}
