package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * What the design has and the code doesn't, by decision and not by a fault, so the check says it: a
 * kind, with what to do in Penpot if the app must have it, and where each one is.
 */
internal object PenpotScreenNotes {

    /** The key of a hidden layer with the links of the prototype that it has. */
    const val HiddenLinksKey: String = "hiddenLinks"

    /** The key of a board of a screen with the names of its hidden layers, which it leaves out. */
    const val HiddenLayersKey: String = "hiddenLayers"

    const val HiddenTexts: String =
        "Texts of the layers that a copy hides, which the screen has no parameter for: if the app " +
            "must show one later, draw it, in a screen with that state or in a variant of the " +
            "component, as `state=late`"

    const val HiddenLinks: String =
        "Links of hidden layers, which nobody can click: show the layer if the app must go there"

    const val HiddenLayers: String =
        "Hidden layers of the screens, which the code doesn't have: show them if the app needs them"

    const val FieldLinks: String =
        "Fields with a link, which open its screen and aren't written in: remove the link if they " +
            "must be"

    const val WeekendStrokes: String =
        "Strokes of the days of the weekend with the color of their fill, which aren't drawn: they " +
            "only hide the joint of the two halves"

    const val Insets: String =
        "Spaces for the bars pinned over the content with another height than their bars: the app " +
            "leaves the height that the bars have, so give the space the same one to see it so"

    const val OneSize: String =
        "Screens with a board for only one size, which the app draws at every width: add the other " +
            "board if it must look in another way there"

    const val UnnamedMenus: String =
        "Boards narrower than any window, which the app opens as a floating menu next to the layer " +
            "that opens it: say it in their name, as `Orders - Sort (menu) [wide]`, or make them as " +
            "wide as a window if they are screens"

    const val Nameless: String =
        "Clicked layers without words, a name nor a link that say what they are, so nobody who can't see " +
            "them knows it: say it in Penpot Blueprint, as what they are for a screen reader, or " +
            "name the layer after what it does, as `previous day`"

    const val Scrolled: String = "Lists drawn scrolled, which the app scrolls by itself"

    /** The hidden layers of a [board] of a screen named [name], and their links, by their kind. */
    fun of(board: JsonObject, name: String): Map<String, List<String>> {
        val links: MutableList<String> = mutableListOf()
        val layers: MutableList<String> = mutableListOf()
        fun visit(layer: JsonObject, path: List<String>) {
            fun where(names: List<String>): String = "$name: `${names.joinToString(" › ")}`"
            layer.objects(HiddenLinksKey).forEach { link ->
                val target: String =
                    link.string("screen")?.let { "`$it`" } ?: link.string("action").orEmpty()
                links += "${where(path)} → $target"
            }
            layer.strings(HiddenLayersKey).mapTo(layers) { where(path + it) }
            layer.objects("children").forEach { visit(it, path + it.string("name").orEmpty()) }
        }
        visit(board, emptyList())
        return mapOf(HiddenLinks to links, HiddenLayers to layers)
    }
}
