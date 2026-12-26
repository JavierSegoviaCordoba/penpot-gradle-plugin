package com.javiersc.penpot.gradle.plugin.internal.rules

/** What the rules of a component read once its variants are drawn. */
internal class PenpotDrawnComponentSubject(
    val component: PenpotComponentSubject,
    /** Some variant takes the color of a picture for its shadows or gradients. */
    val usesImageColor: Boolean,
)
