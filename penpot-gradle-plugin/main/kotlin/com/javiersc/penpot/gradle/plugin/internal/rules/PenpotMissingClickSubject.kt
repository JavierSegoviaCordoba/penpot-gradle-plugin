package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickAnswer

/** A click whose screen isn't drawn yet. */
internal class PenpotMissingClickSubject(
    val screen: String,
    val layers: List<String>,
    val answer: PenpotClickAnswer,
    /** What the fault says of the click, as ``"`list` "``. */
    val what: String,
    /** The build goes on without the screen. */
    val allowsMissing: Boolean,
)
