package com.javiersc.penpot.gradle.plugin.internal

/** A drawing with the [path] of names that read it, and its name in Penpot. */
internal class PenpotNamedDrawing(
    val component: String,
    val variant: Map<String, String>,
    val path: List<String>,
    val drawing: PenpotDrawing,
    /** If the theme paints it in each component: see [PenpotDrawnComponent.mask]. */
    val isMask: Boolean = false,
) {
    /** Its name in Penpot, as `Icons / icon (name=home)`. */
    val label: String =
        if (variant.isEmpty()) component
        else "$component (" + variant.entries.joinToString { (name, value) -> "$name=$value" } + ")"

    /** It can't be drawn as in Penpot, so a crossed box is in its place. */
    fun boxed(): PenpotNamedDrawing {
        val (width: Double, height: Double) = drawing.width to drawing.height
        val box =
            PenpotDrawnPath(
                data =
                    "M1 1H${width - 1}V${height - 1}H1ZL${width - 1} ${height - 1}" +
                        "M${width - 1} 1L1 ${height - 1}",
                isEvenOdd = false,
                fill = null,
                stroke =
                    PenpotDrawnStroke(
                        paint = PenpotPaint(color = null, gradient = null, opacity = 1.0),
                        width = 1.0,
                        cap = null,
                        join = null,
                        miter = null,
                    ),
            )
        return PenpotNamedDrawing(
            component,
            variant,
            path,
            drawing.copy(layers = listOf(box), unsupported = emptyList()),
        )
    }
}
