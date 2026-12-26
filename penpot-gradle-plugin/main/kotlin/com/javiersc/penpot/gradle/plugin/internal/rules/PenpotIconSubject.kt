package com.javiersc.penpot.gradle.plugin.internal.rules

/** The variants of an icon that have one name, which is one drawing. */
internal class PenpotIconSubject(
    /** The first of them, as the reports name it. */
    val label: String,
    /** The colors that the drawings keep, besides the one that the code tints. */
    val colors: List<String>,
    /** The variants of each drawing, as `size=small`. */
    val variants: List<String>,
    val imagesGroup: String,
    val nameProperty: String,
)
