package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.penpotFail

/**
 * Where each piece of the design is in the Penpot of [server], as its workspace opens it: the
 * components of the file [library] and the boards of the files [screens]. The [files] are by id.
 */
internal class PenpotInspectorAddresses(
    private val server: String,
    files: Map<String, PenpotFilePlaces>,
    library: String,
    screens: List<String>,
) {
    private val components: Map<String, String> =
        files[library]
            ?.let { file ->
                file.components.mapValues { (_, place) -> address(file, place) }
            }
            .orEmpty()

    private val boards: Map<Pair<String, String>, String> = buildMap {
        screens.distinct().mapNotNull(files::get).forEach { file ->
            file.boards.forEach { (board, place) -> putIfAbsent(board, address(file, place)) }
        }
    }

    /** The main of the component [name], or all of its variants together. */
    fun component(name: String): String =
        components[name] ?: penpotFail("The main of the component `$name` isn't in its Penpot file")

    /** The board of [width] of the screen [title], which is without the kind of an overlay. */
    fun board(title: String, width: String): String =
        boards[title to width]
            ?: penpotFail("The board `$title [$width]` isn't in the Penpot files of the screens")

    private fun address(file: PenpotFilePlaces, place: PenpotFilePlaces.Place): String {
        val query: List<Pair<String, String>> =
            listOfNotNull(
                file.team?.let { "team-id" to it },
                "file-id" to file.id,
                "page-id" to place.page,
                "board-id" to place.board,
            )
        return "${server.trimEnd('/')}/#/workspace?" +
            query.joinToString("&") { (name, value) -> "$name=$value" }
    }
}
