package com.javiersc.penpot.gradle.plugin.internal.rules

/** How the code reads an icon or an image, and what else is read so. */
internal class PenpotDrawingNameSubject(
    /** Its name in Penpot, as `Icons / icon (name=home)`. */
    val label: String,
    /** As `SampleTheme.icon.home`. */
    val access: String,
    /** Some part of its name has no letters nor numbers. */
    val isNameless: Boolean,
    /** The other ones that are read with the same [access]. */
    val namesakes: List<String>,
    /** Others are read inside it, so it is a group of them. */
    val isGroup: Boolean,
)
