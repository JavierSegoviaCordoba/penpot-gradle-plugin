package com.javiersc.penpot.gradle.plugin.internal

/**
 * Whether the component of the copy [shape] already has, by itself, the size that the copy has
 * along one axis: the same token in all its variants, without filling its parent. The slot of that
 * copy doesn't repeat it, so whatever else the caller passes keeps its own size, as a button in the
 * slot of a divider 1 tall.
 */
internal fun PenpotVariantWriter.hasOwnSize(shape: PenpotShape, horizontal: Boolean): Boolean {
    val key: String = if (horizontal) "width" else "height"
    val token: String = shape.tokens[key] ?: return false
    val component: PenpotComponent = generator.componentsByName[shape.component] ?: return false
    return component.variants.all { variant ->
        val root: PenpotShape = variant.root
        val sizing: String = if (horizontal) root.horizontalSizing else root.verticalSizing
        root.tokens[key] == token && sizing != "fill"
    }
}
