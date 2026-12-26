package com.javiersc.penpot.gradle.plugin.internal.rules

/** A component that is drawn, and what it needs to be written among the other ones. */
internal class PenpotResultSubject(
    val component: String,
    val functionName: String,
    /** The components whose generated code it uses. */
    val uses: Set<String>,
    /** The components that are generated. */
    val valid: Set<String>,
    /** The components with violations. */
    val failed: Set<String>,
    /** The other components with the same [functionName]. */
    val namesakes: List<String>,
)
