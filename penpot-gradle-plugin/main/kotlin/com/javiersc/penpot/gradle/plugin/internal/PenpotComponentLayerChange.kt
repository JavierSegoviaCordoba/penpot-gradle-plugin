package com.javiersc.penpot.gradle.plugin.internal

/**
 * A [style] that a copy changes in a [layer] of its component, with a token for its value or
 * without one, which the code can't pass.
 */
internal class LayerChange(
    val layer: PenpotLayerOverride,
    val style: PenpotLayerStyle,
    val hasToken: Boolean,
) {
    val name: String = layer.name.trim()
}
