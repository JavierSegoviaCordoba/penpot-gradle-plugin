package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.fullName
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonObject

/** Where the components and the boards of the Penpot file [id] are, without the file. */
internal data class PenpotFilePlaces(
    val id: String,
    /** The team that has the file, if it says it. */
    val team: String?,
    /** The main of each component, or the board of all of its variants, by its whole name. */
    val components: Map<String, Place>,
    /** The board of each screen, by its title, without the kind of an overlay, and its width. */
    val boards: Map<Pair<String, String>, Place>,
) {
    /** A [board] of a [page], by their ids. */
    data class Place(val page: String, val board: String)

    companion object {

        /** The ones of the Penpot [file] with this [id]. */
        fun of(id: String, file: JsonObject): PenpotFilePlaces {
            val data: JsonObject? = file.child("data")
            return PenpotFilePlaces(
                id = id,
                team = file.string("teamId"),
                components = data?.child("components")?.let(::components).orEmpty(),
                boards = data?.child("pagesIndex")?.let(::boards).orEmpty(),
            )
        }

        private fun components(components: JsonObject): Map<String, Place> = buildMap {
            val used: List<JsonObject> =
                components.keys.mapNotNull(components::child).filter { it.flag("deleted") != true }
            used.forEach { component ->
                val page: String = component.string("mainInstancePage") ?: return@forEach
                val board: String =
                    component.string("variantId")
                        ?: component.string("mainInstanceId")
                        ?: return@forEach
                putIfAbsent(PenpotComponents.fullName(component), Place(page, board))
            }
        }

        private fun boards(pages: JsonObject): Map<Pair<String, String>, Place> = buildMap {
            pages.keys.forEach { page ->
                val layers: JsonObject = pages.child(page)?.child("objects") ?: return@forEach
                val boards: List<String> =
                    layers.child(PenpotScreensExtractor.RootId)?.strings("shapes").orEmpty()
                boards.forEach { board ->
                    val name: String = layers.child(board)?.string("name").orEmpty()
                    val width: MatchResult =
                        PenpotScreensExtractor.SuffixRegex.find(name) ?: return@forEach
                    val screen: String = name.removeRange(width.range).trim()
                    val title: String = PenpotOverlayKind.withoutKind(screen)
                    putIfAbsent(title to width.groupValues[1], Place(page, board))
                }
            }
        }
    }
}
