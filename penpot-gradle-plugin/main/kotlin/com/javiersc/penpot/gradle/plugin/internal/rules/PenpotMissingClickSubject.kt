package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickMark

/** A click marked `@missing`: its screen isn't drawn yet. */
internal class PenpotMissingClickSubject(
    val screen: String,
    val layers: List<String>,
    val marker: PenpotClickMark,
    /** What the fault says of the click, as ``"`list` "``. */
    val what: String,
    /** The build goes on without the screen. */
    val allowsMissing: Boolean,
)
