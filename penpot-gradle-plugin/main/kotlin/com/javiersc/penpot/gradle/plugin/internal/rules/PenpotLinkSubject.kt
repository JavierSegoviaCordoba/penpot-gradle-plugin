package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickLink

/** The links of a click in the boards of a screen. */
internal class PenpotLinkSubject(
    val screen: String,
    val layers: List<String>,
    val byWidth: Map<String, PenpotClickLink>,
    /** The widths of the boards with the click. */
    val clickWidths: Set<String>,
    /** The screens of the design. */
    val screens: Set<String>,
)
