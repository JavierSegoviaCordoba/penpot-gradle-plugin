package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.kotlinLiteral

/** The code of what the inspector knows of the design of a project. */
internal object PenpotInspectorDataCode {

    fun settings(config: PenpotInspectorConfig): String = buildString {
        appendLine(
            "/** Where the issues of the inspector go, as `penpot { inspector { } }` says. */"
        )
        appendLine("internal object PenpotInspectorSettings {")
        appendLine("    val repository: String? = ${config.repository.orNull()}")
        appendLine("    val template: String? = ${config.template.orNull()}")
        appendLine("}")
    }

    // A getter for each piece: all of them in one initializer don't fit in a method of the JVM

    fun components(components: List<PenpotInspectorPieces.Component>): String = buildString {
        appendLine("/** The components of the design. */")
        append("internal object ${PenpotInspectedCalls.Components}")
        pieces(components, type = "PenpotInspectedComponent", name = { it.function }) {
            appendLine("                name = ${it.function.kotlinLiteral()},")
            appendLine("                group = ${it.group.kotlinLiteral()},")
            appendLine("                penpot = ${it.penpot.kotlinLiteral()},")
            appendLine("                storybook = ${it.storybook.orNull()},")
        }
    }

    fun screens(screens: List<PenpotInspectorPieces.Screen>): String = buildString {
        appendLine("/** The boards of the screens and the overlays of the design. */")
        append("internal object ${PenpotInspectedCalls.Screens}")
        pieces(
            pieces = screens,
            type = "PenpotInspectedScreen",
            name = { PenpotInspectedCalls.screen(it.function, it.width) },
        ) {
            appendLine("                name = ${it.name.kotlinLiteral()},")
            appendLine("                width = ${it.width.kotlinLiteral()},")
            appendLine("                isOverlay = ${it.isOverlay},")
            appendLine("                penpot = ${it.penpot.kotlinLiteral()},")
        }
    }

    private fun <T> StringBuilder.pieces(
        pieces: List<T>,
        type: String,
        name: (T) -> String,
        arguments: StringBuilder.(T) -> Unit,
    ) {
        if (pieces.isEmpty()) {
            appendLine()
            return
        }
        appendLine(" {")
        pieces.sortedBy(name).forEach { piece ->
            appendLine("    val ${name(piece)}: $type")
            appendLine("        get() =")
            appendLine("            $type(")
            arguments(piece)
            appendLine("            )")
        }
        appendLine("}")
    }

    private fun String?.orNull(): String = this?.kotlinLiteral() ?: "null"
}
