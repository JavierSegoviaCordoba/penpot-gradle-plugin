package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/**
 * The links of the layers that have several clicked layers inside, as the one of a bar over its
 * buttons, which shows its hover around all of them. A row with only one button inside is right: it
 * is clicked whole, and its button on its own.
 */
internal object PenpotLinksOverClicks : PenpotRule<PenpotBoardSubject, String> {

    override val id: String = "link-over-clicks"

    override fun check(subject: PenpotBoardSubject): List<String> =
        of(subject.name, subject.board, subject.isClicked)

    /** What to do with each one of the [board] named [name], where [isClicked] says the copies. */
    fun of(name: String, board: JsonObject, isClicked: (JsonObject) -> Boolean): List<String> {
        val found: MutableList<String> = mutableListOf()
        fun visit(layer: JsonObject, path: List<String>) {
            if (layer.flag("hidden") == true) return
            val inside: List<JsonObject> =
                if (!hasLink(layer)) emptyList()
                else
                    layer.objects("children").flatMap { child ->
                        clickedIn(child) { layer.child("copy") == null && isClicked(it) }
                    }
            if (inside.size > 1) {
                val clicked: String =
                    inside.map { "`${it.string("name")}`" }.distinct().joinToString(" and ")
                found +=
                    "$name [${board.string("width")}]: `${path.joinToString(" › ")}` has a link over " +
                        "other clicked layers, $clicked: put the link only in the layer that opens " +
                        "it, or its hover covers all of them"
            }
            layer.objects("children").forEach { visit(it, path + it.string("name").orEmpty()) }
        }
        board.child("root")?.objects("children")?.forEach {
            visit(it, listOf(it.string("name").orEmpty()))
        }
        return found
    }

    private fun clickedIn(layer: JsonObject, isClicked: (JsonObject) -> Boolean): List<JsonObject> =
        when {
            layer.flag("hidden") == true -> emptyList()
            hasLink(layer) || isClicked(layer) -> listOf(layer)
            else -> layer.objects("children").flatMap { clickedIn(it, isClicked) }
        }

    private fun hasLink(layer: JsonObject): Boolean =
        layer.objects("interactions").any { it.string("event") == null }
}
