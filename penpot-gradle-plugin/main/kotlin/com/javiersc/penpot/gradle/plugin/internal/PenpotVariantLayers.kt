package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.layers(shape: PenpotShape): List<PenpotShape> =
    shape.children.flatMap { listOf(it) + layers(it) }

/** The root and every layer inside, but the ones of the copies. */
internal fun PenpotVariantWriter.allLayers(): List<PenpotShape> =
    listOf(variant.root) + layers(variant.root)

/** The only layer named [name]. */
internal fun PenpotVariantWriter.layerOf(name: String): PenpotShape? =
    layers(variant.root).singleOrNull { it.name.trim().equals(name, ignoreCase = true) }

/** The color token of the fill of the layer [name], or null without one. */
internal fun PenpotVariantWriter.fillOf(name: String): String? {
    val layer: PenpotShape = layerOf(name) ?: return null
    val token: String = layer.tokens["fill"] ?: return null
    return tokenReference(layer, token, PenpotTokenKind.Color, "fill")
}

/** The copies of UI components in [shape]. */
internal fun PenpotVariantWriter.copies(shape: PenpotShape): List<PenpotShape> =
    layers(shape).filter {
        it.component != null && it.componentKind == PenpotComponentKind.Component
    }

internal fun PenpotVariantWriter.textLayer(shape: PenpotShape, name: String): PenpotShape? =
    shape.children.firstNotNullOfOrNull { child ->
        when {
            child.component != null -> null
            child.type == "text" -> child.takeIf { it.name.trim().equals(name, ignoreCase = true) }
            else -> textLayer(child, name)
        }
    }
