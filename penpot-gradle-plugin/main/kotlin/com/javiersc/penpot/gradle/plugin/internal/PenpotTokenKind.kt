package com.javiersc.penpot.gradle.plugin.internal

/** What a value of the design can be bound to. */
internal enum class PenpotTokenKind(val description: String, val types: Set<String>) {
    Color("color", setOf("color")),
    Dp(
        "dimension (spacing, sizing, radius or border width)",
        setOf("spacing", "sizing", "dimension", "borderRadius", "borderWidth"),
    ),
    Typography("typography", setOf("typography")),
    Shadow("shadow", setOf("shadow")),
    Float("number", setOf("opacity", "number")),
}
