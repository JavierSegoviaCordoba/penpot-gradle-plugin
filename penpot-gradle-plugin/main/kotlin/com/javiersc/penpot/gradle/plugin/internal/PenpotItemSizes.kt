package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The [list] of a [component] whose items have other widths in a copy, as the cells of a row. */
internal data class PenpotSizedList(val component: String, val list: String)

/**
 * The widths of the items of the lists that are a row, which a copy can change, as the ones of the
 * columns of a table, or of the tabs that share its width: a component whose copies do it takes the
 * modifier of each item.
 */
internal object PenpotItemSizes {

    /** The lists of the [components] whose items have other widths in a copy of the screens. */
    fun inScreens(
        screensJson: String,
        components: List<PenpotComponent>,
    ): Set<PenpotSizedList> {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        val mains: Map<String, List<PenpotShape>> = components.associate { component ->
            component.name to component.variants.map { it.root }
        }
        val found: MutableSet<PenpotSizedList> = linkedSetOf()
        fun visit(layer: JsonObject, component: String?) {
            val own: String? = layer.child("copy")?.string("component")
            val name: String = layer.string("name").orEmpty().trim()
            if (own == null && component != null && isRowList(layer)) {
                val list: PenpotShape? =
                    mains[component].orEmpty().firstNotNullOfOrNull { find(it, name) }
                val main: Set<String> = list?.children.orEmpty().map { it.horizontalSizing }.toSet()
                val widths: List<String> = widths(layer)
                // The items have a width to share only if the list has it
                val hasWidth: Boolean =
                    list?.horizontalSizing != Hug || layer.string("layoutItemHSizing") == Fill
                val isSized: Boolean = main.size == 1 && Fixed !in main + widths && hasWidth
                if (isSized && widths.any { it !in main }) {
                    found += PenpotSizedList(component, name)
                }
            }
            layer.objects("children").forEach { visit(it, own ?: component) }
        }
        root.objects("screens").forEach { screen -> screen.child("root")?.let { visit(it, null) } }
        return found
    }

    /** If a variant of the [component] hugs the items of its [list], in a row, and so its width. */
    fun isHuggedRow(component: PenpotComponent, list: String): Boolean {
        fun inside(board: PenpotShape): Boolean =
            board.children.any { child ->
                child.name.trim() == list &&
                    child.horizontalSizing == Hug &&
                    child.flexDirection == "row" &&
                    board.layout == "flex" &&
                    board.flexDirection == "row" || inside(child)
            }
        return component.variants.any { inside(it.root) }
    }

    /** The widths of the drawn items of the [list], as `fill`, `auto`, a token, or `fix`. */
    fun widths(list: JsonObject): List<String> =
        list
            .objects("children")
            .filter { it.flag("hidden") != true }
            .map { item ->
                val sizing: String = item.string("layoutItemHSizing").orEmpty()
                if (sizing == Fill || sizing == Hug) sizing
                else item.child("appliedTokens")?.string("width") ?: Fixed
            }

    private fun isRowList(layer: JsonObject): Boolean =
        layer.string("name").orEmpty().trim().endsWith("[]") &&
            layer.string("layoutFlexDir") == "row"

    private fun find(layer: PenpotShape, name: String): PenpotShape? =
        layer.children.firstNotNullOfOrNull { child ->
            child.takeIf { it.name.trim() == name } ?: find(child, name)
        }

    const val Fill: String = "fill"
    const val Hug: String = "auto"

    /** A width of its own without a token. */
    const val Fixed: String = "fix"
}
