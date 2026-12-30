package com.javiersc.penpot.gradle.plugin.internal

/** A piece of generated [code], as `RectangleShape`, and the [imports] that it needs. */
internal data class PenpotCode(val code: String, val imports: Set<String> = emptySet()) {

    companion object {

        /** Corners that are square. */
        val RectangleShape: PenpotCode =
            PenpotCode("RectangleShape", setOf(PenpotComponentImports.RectangleShape))

        /** No distance, where the design has none. */
        val NoDp: PenpotCode = PenpotCode("0.dp", setOf(PenpotComponentImports.Dp))
    }
}

/** The code of [value] with the imports that it needs, which the component imports too. */
internal fun PenpotComponentWriter.written(value: () -> String): PenpotCode {
    val before: Set<String> = imports.toSet()
    imports.clear()
    val code: String = value()
    val needed: Set<String> = imports.toSet()
    imports += before
    return PenpotCode(code, needed)
}
