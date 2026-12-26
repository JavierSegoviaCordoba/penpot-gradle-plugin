package com.javiersc.penpot.gradle.plugin.internal.rules

/** The `include` and `exclude` of the build, and the names of what the design has. */
internal class PenpotPatternsSubject(
    val includes: List<String>,
    val excludes: List<String>,
    val names: List<String>,
)
