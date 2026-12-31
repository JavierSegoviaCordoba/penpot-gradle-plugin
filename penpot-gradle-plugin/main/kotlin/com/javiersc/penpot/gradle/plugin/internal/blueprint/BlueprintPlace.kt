package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** Where a [layer] is, which says what Blueprint can say of it. */
internal class BlueprintPlace(
    val layer: BlueprintLayer,
    val kind: Kind,
    /** The names of the layers down to it. */
    val names: List<String>,
    /** The component whose main has it, or whose main it is. */
    val main: String?,
    /** The copy that has it, the outermost one, whose name says what is inside it. */
    val copy: BlueprintPlace?,
    /** The closest copy that has it, which can be inside [copy], as the cell of a table. */
    val closestCopy: BlueprintPlace?,
    /** It is in the main of a component, or in the board of a screen, and not in a draft. */
    val isGenerated: Boolean,
) {

    val path: String = names.joinToString(" > ")

    val isInMain: Boolean = main != null

    enum class Kind(val what: String, val says: Set<BlueprintKey>) {
        /** The main of a component. */
        Main(
            "a component",
            BlueprintKey.entries.toSet() -
                setOf(
                    BlueprintKey.Text,
                    BlueprintKey.Room,
                    BlueprintKey.Screen,
                    BlueprintKey.List,
                    BlueprintKey.Progress,
                ),
        ),
        /** The board with the variants of a component. */
        Variants("the board of the variants of a component", emptySet()),
        /** A copy in a main or in a screen, but not one inside another copy. */
        Copy(
            "a copy",
            setOf(
                BlueprintKey.Click,
                BlueprintKey.List,
                BlueprintKey.Scroll,
                BlueprintKey.Field,
                BlueprintKey.Keyboard,
                BlueprintKey.Effects,
                BlueprintKey.Picture,
                BlueprintKey.Custom,
                BlueprintKey.Navigation,
                BlueprintKey.SystemBar,
                BlueprintKey.AccessibleName,
            ),
        ),
        /** A layer inside a copy. */
        Nested(
            "a layer inside a copy",
            setOf(
                BlueprintKey.Text,
                BlueprintKey.Room,
                BlueprintKey.Click,
                BlueprintKey.Keyboard,
                BlueprintKey.Effects,
                BlueprintKey.Picture,
                BlueprintKey.AccessibleName,
            ),
        ),
        Text(
            "a text",
            setOf(BlueprintKey.Text, BlueprintKey.Room, BlueprintKey.Click),
        ),
        /** A layer of a main that is neither a text nor a copy. */
        Layer(
            "a layer of a component",
            setOf(
                BlueprintKey.Click,
                BlueprintKey.List,
                BlueprintKey.Scroll,
                BlueprintKey.Keyboard,
                BlueprintKey.Effects,
                BlueprintKey.Picture,
                BlueprintKey.AccessibleName,
                BlueprintKey.Progress,
            ),
        ),
        /** The whole board of a screen. */
        Screen("a screen", setOf(BlueprintKey.Screen, BlueprintKey.Scroll)),
        /** A board inside the one of a screen. */
        Board(
            "a board of a screen",
            setOf(
                BlueprintKey.Click,
                BlueprintKey.List,
                BlueprintKey.Scroll,
                BlueprintKey.Effects,
                BlueprintKey.Calendar,
                BlueprintKey.Navigation,
                BlueprintKey.Picture,
            ),
        ),
        /** A shape or a group of a screen. */
        Shape("a shape of a screen", setOf(BlueprintKey.Click, BlueprintKey.Picture)),
    }
}

/** Finds the place of each layer of a [file]. */
internal class BlueprintPlaces(
    private val file: BlueprintFile,
    private val reader: BlueprintReader,
) {

    /** Every layer, the ones around another one first. */
    fun all(): List<BlueprintPlace> = buildList {
        val visited: MutableSet<String> = mutableSetOf()
        fun visit(layer: BlueprintLayer, parent: BlueprintPlace?) {
            // Penpot has each layer in one place, and a wrong file has an end too
            if (!visited.add(layer.id)) return
            val place: BlueprintPlace = place(layer, parent)
            add(place)
            layer.children.mapNotNull(file.layers::get).forEach { visit(it, place) }
        }
        file.tops.forEach { visit(it, parent = null) }
    }

    private fun place(layer: BlueprintLayer, parent: BlueprintPlace?): BlueprintPlace {
        val ownMain: String? = file.mains[layer.id]
        val main: String? = ownMain ?: parent?.main
        val copy: BlueprintPlace? =
            parent?.copy ?: parent?.takeIf { it.kind == BlueprintPlace.Kind.Copy }
        val kind: BlueprintPlace.Kind =
            when {
                ownMain != null -> BlueprintPlace.Kind.Main
                layer.json.flag("isVariantContainer") == true -> BlueprintPlace.Kind.Variants
                copy != null -> BlueprintPlace.Kind.Nested
                layer.component != null -> BlueprintPlace.Kind.Copy
                layer.isText -> BlueprintPlace.Kind.Text
                main != null -> BlueprintPlace.Kind.Layer
                parent == null && layer.isFrame -> BlueprintPlace.Kind.Screen
                layer.isFrame -> BlueprintPlace.Kind.Board
                else -> BlueprintPlace.Kind.Shape
            }
        return BlueprintPlace(
            layer = layer,
            kind = kind,
            names = parent?.let { it.names + layer.name } ?: listOf(layer.name),
            main = main,
            copy = copy,
            closestCopy = parent?.takeIf { it.layer.component != null } ?: parent?.closestCopy,
            isGenerated =
                main != null ||
                    kind == BlueprintPlace.Kind.Variants ||
                    (parent?.isGenerated ?: isScreen(layer)),
        )
    }

    /** If a board has a width, in its name or in what Blueprint says of it, which goes first. */
    private fun isScreen(layer: BlueprintLayer): Boolean {
        val seen: BlueprintSeen = reader.see(layer)
        return !seen.isNotScreen &&
            (BlueprintScreenName.Suffix.containsMatchIn(layer.name) ||
                seen.find<BlueprintScreen>() != null)
    }
}

/** The name of a component with its group, as `Inputs / Text field`, which its variants share. */
internal fun BlueprintFile.fullName(component: String): String {
    val json: JsonObject = components.getValue(component)
    return listOf(json.string("path"), json.string("name"))
        .map { it.orEmpty().trim() }
        .filter(String::isNotEmpty)
        .joinToString(" / ")
}
