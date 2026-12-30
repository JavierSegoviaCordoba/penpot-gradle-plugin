package com.javiersc.penpot.gradle.plugin.internal

/** The parameters that the style of the text [shape] reads, once it is written. */
internal fun PenpotVariantWriter.textStyles(shape: PenpotShape): Set<String> =
    drawnStyles(shape, setOf(PenpotLayerStyle.Color, PenpotLayerStyle.Text))

/**
 * The parameters that the color, the stroke and the [size] of the icon [shape] read, once they are
 * written. A side without one of the functions of [size] is only in its other modifiers.
 */
internal fun PenpotVariantWriter.iconStyles(shape: PenpotShape, size: List<Call>): Set<String> {
    val functions: Set<String> = size.map { it.function }.toSet()
    return drawnStyles(
        shape,
        setOfNotNull(
            PenpotLayerStyle.Color,
            PenpotLayerStyle.Stroke,
            PenpotLayerStyle.Width.takeIf { "size" in functions || "width" in functions },
            PenpotLayerStyle.Height.takeIf { "size" in functions || "height" in functions },
        ),
    )
}

private fun PenpotVariantWriter.drawnStyles(
    shape: PenpotShape,
    styles: Set<PenpotLayerStyle>,
): Set<String> {
    // The color that the root takes for its layers, see [layerColor]
    val colorOfRoot: String? =
        layerColorName(shape.name).takeIf {
            PenpotLayerStyle.Color in styles && shape.name in writing.style.layerColors
        }
    return styles.mapNotNull { styleParameters[shape.name.trim() to it] }.toSet() +
        listOfNotNull(colorOfRoot)
}
