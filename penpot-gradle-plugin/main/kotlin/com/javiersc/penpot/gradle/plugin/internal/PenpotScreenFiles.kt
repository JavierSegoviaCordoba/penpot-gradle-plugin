package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The names of the boards of a design, as the groups of a report. */
internal object PenpotScreenFiles {

    /** The key of a board with the app of its Penpot file, if it has one. */
    const val AppKey: String = "app"

    /** What separates the parts of the name of a screen, as `Orders - Detail`. */
    private val Separator: Regex = Regex("""\s+[·/›>|\-–—]\s+""")

    /** The path of the file of a [board] of a screen. */
    fun path(board: JsonObject): String {
        val screen: String = board.string("screen").orEmpty()
        val overlay: Pair<String, PenpotOverlayKind>? = PenpotOverlayKind.of(screen)
        val parts: List<String> =
            (overlay?.first ?: screen)
                .split(Separator)
                .map(PenpotDesignJson::slug)
                .filter(String::isNotEmpty)
                .ifEmpty { listOf("screen") }
        val name: String = parts.drop(1).ifEmpty { parts }.joinToString("-")
        val suffix: String =
            listOfNotNull(overlay?.second?.suffix, board.string("width")).joinToString(".")
        val path = "${parts.first()}/$name.$suffix.json"
        return board.string(AppKey)?.let { "$it/$path" } ?: path
    }

    /** The flow of a [board], as `shop/orders`. */
    fun flow(board: JsonObject): String = path(board).substringBeforeLast("/")
}
