package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.fullName
import com.javiersc.penpot.gradle.plugin.internal.penpotFail
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonObject

/**
 * Where each piece of the design is in the Penpot of [server], as its workspace opens it: the
 * components of the file [library] and the boards of the files [screens]. The [files] are the ones
 * that Penpot gives, by id.
 */
internal class PenpotInspectorAddresses(
    private val server: String,
    private val files: Map<String, JsonObject>,
    library: String,
    screens: List<String>,
) {
    private val components: Map<String, String> = components(library)

    private val boards: Map<Pair<String, String>, String> = buildMap {
        screens.distinct().flatMap(::boards).forEach { (board, address) ->
            putIfAbsent(board, address)
        }
    }

    /** The main of the component [name], or all of its variants together. */
    fun component(name: String): String =
        components[name] ?: penpotFail("The main of the component `$name` isn't in its Penpot file")

    /** The board of [width] of the screen [title], which is without the kind of an overlay. */
    fun board(title: String, width: String): String =
        boards[title to width]
            ?: penpotFail("The board `$title [$width]` isn't in the Penpot files of the screens")

    private fun components(file: String): Map<String, String> = buildMap {
        val components: JsonObject = data(file)?.child("components") ?: return@buildMap
        val used: List<JsonObject> =
            components.keys.mapNotNull(components::child).filter { it.flag("deleted") != true }
        used.forEach { component ->
            val page: String = component.string("mainInstancePage") ?: return@forEach
            val board: String =
                component.string("variantId")
                    ?: component.string("mainInstanceId")
                    ?: return@forEach
            putIfAbsent(PenpotComponents.fullName(component), address(file, page, board))
        }
    }

    private fun boards(file: String): List<Pair<Pair<String, String>, String>> {
        val pages: JsonObject = data(file)?.child("pagesIndex") ?: return emptyList()
        return pages.keys.flatMap { page ->
            val layers: JsonObject = pages.child(page)?.child("objects") ?: return@flatMap listOf()
            val boards: List<String> =
                layers.child(PenpotScreensExtractor.RootId)?.strings("shapes").orEmpty()
            boards.mapNotNull { board ->
                val name: String = layers.child(board)?.string("name").orEmpty()
                val width: MatchResult =
                    PenpotScreensExtractor.SuffixRegex.find(name) ?: return@mapNotNull null
                val screen: String = name.removeRange(width.range).trim()
                val title: String = PenpotOverlayKind.withoutKind(screen)
                (title to width.groupValues[1]) to address(file, page, board)
            }
        }
    }

    private fun data(file: String): JsonObject? = files[file]?.child("data")

    private fun address(file: String, page: String, board: String): String {
        val query: List<Pair<String, String>> =
            listOfNotNull(
                files[file]?.string("teamId")?.let { "team-id" to it },
                "file-id" to file,
                "page-id" to page,
                "board-id" to board,
            )
        return "${server.trimEnd('/')}/#/workspace?" +
            query.joinToString("&") { (name, value) -> "$name=$value" }
    }
}
