package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotShape

/** Every layer inside [shape], each one before the ones that it has. */
internal fun layersOf(shape: PenpotShape): List<PenpotShape> =
    shape.children.flatMap { listOf(it) + layersOf(it) }

/** The texts inside [shape], or itself if it is one. */
internal fun textsOf(shape: PenpotShape): List<PenpotShape> =
    if (shape.type == "text") listOf(shape) else shape.children.flatMap(::textsOf)
