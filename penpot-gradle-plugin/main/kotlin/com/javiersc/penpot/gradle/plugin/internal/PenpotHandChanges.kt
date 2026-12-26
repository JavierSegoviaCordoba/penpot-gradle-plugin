package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

/**
 * What the copies change by hand of their components, besides their texts, their pictures and their
 * place in a board, which are what a copy is for: the styles of its layers, and where they are. The
 * component is where a design is changed, so each one says what the component or a variant of it
 * should have.
 *
 * The composable of a component places its layers as its main, so the code doesn't have the changes
 * that aren't [Change.isDrawn]. Only the ones that are seen count: a board that hugs its layers
 * looks the same however it aligns them.
 */
internal class PenpotHandChanges(
    private val mains: Map<String, List<JsonObject>>,
    /** If a component takes from its copies the widths of the items of a list, as a table does. */
    private val takesItemWidths: (component: String, list: String) -> Boolean = { _, _ -> false },
    /** If a component takes the scroll of its rows, so its copies can show their end. */
    private val scrolls: (component: String) -> Boolean = { false },
) {

    /** What the copies of a [component] change in one of its layers. */
    data class Change(
        val component: String,
        /** The names of the layers from the component down to it, empty for the component. */
        val layer: List<String>,
        /** What they change, as `margin` or `color`. */
        val property: String,
        /** The value of the main, as `at the top` or `color.surface`. */
        val main: String,
        /** The value of the copies. */
        val copies: String,
        /** The code has it, as the component takes it as a parameter. */
        val isDrawn: Boolean,
    ) {
        /** What [count] copies change, as `2 copies of `Inputs / tag` change the color of …`. */
        fun sentence(count: Int): String {
            val of: String =
                if (layer.isEmpty()) "`$component`" else "`${layer.joinToString(" › ")}`"
            val copies: String =
                if (count == 1) "a copy of `$component` changes"
                else "$count copies of `$component` change"
            return "$copies by hand the $property of $of (main: $main, " +
                "${if (count == 1) "copy" else "copies"}: ${this.copies})"
        }
    }

    /** What several copies change in one [property] of a [component]. */
    class Group(
        val component: String,
        val property: String,
        val copies: Int,
        /**
         * Each layer, with the value of the main and the one of the copies, the most usual first.
         */
        val changes: List<String>,
    ) {
        /** What to do in Penpot, as `2 copies of `Inputs / tag` change the color by hand: …`. */
        val sentence: String
            get() {
                val copies: String =
                    if (copies == 1) "1 copy of `$component` changes"
                    else "$copies copies of `$component` change"
                return "$copies the $property by hand: put it in the component, or make a variant"
            }
    }

    /** One [property] of a layer, with the value of the main and the one of a copy. */
    private class Value(
        val property: String,
        val main: String,
        val copy: String,
        val isDrawn: Boolean = false,
    )

    /** The changes of each copy in a [board], or in a main, that has one. */
    fun changes(board: JsonObject): List<List<Change>> {
        val found: MutableList<List<Change>> = mutableListOf()
        fun visit(layer: JsonObject) {
            for (child: JsonObject in layer.objects("children")) {
                if (child.flag("hidden") == true) continue
                val component: String? = child.child("copy")?.string("component")
                val main: JsonObject? = component?.let { mainOf(child) }
                if (component != null && main != null) {
                    val changes: List<Change> =
                        compare(component, child, main, path = emptyList(), board = null)
                    if (changes.isNotEmpty()) found += listOf(changes)
                }
                visit(child)
            }
        }
        visit(board)
        return found
    }

    private fun mainOf(copy: JsonObject): JsonObject? {
        val of: JsonObject = copy.child("copy") ?: return null
        if (of.string("group") in DrawingGroups) return null
        return mains[of.string("component")].orEmpty().firstOrNull {
            it.child("copy")?.child("properties") == of.child("properties")
        }
    }

    /** What a [layer] of a copy, inside [board], changes of the [main] one, inside its own. */
    private fun compare(
        component: String,
        layer: JsonObject,
        main: JsonObject,
        path: List<String>,
        board: Pair<JsonObject, JsonObject>?,
    ): List<Change> {
        if (layer.flag("hidden") == true) return emptyList()
        val placed: List<Value> =
            if (board == null) emptyList()
            else
                listOfNotNull(
                    aligned(layer, main, board),
                    margins(layer, main),
                    fills(layer, main, board).takeUnless {
                        path.size > 1 && takesItemWidths(component, path[path.size - 2])
                    },
                )
        // A copy inside another one is compared with its own component, whose layers it has
        val isOther: Boolean = board != null && layer.child("copy") != null
        val own: List<Value> =
            if (isOther) emptyList()
            else listOfNotNull(direction(layer, main), justified(component, layer, main))
        val changes: List<Change> =
            (placed + own + styles(layer, main, isCopy = board == null)).map {
                Change(component, path, it.property, it.main, it.copy, it.isDrawn)
            }
        if (isOther) return changes
        val named: MutableMap<String, List<JsonObject>> =
            main.objects("children").groupBy { it.string("name").orEmpty() }.toMutableMap()
        return changes +
            layer.objects("children").flatMap { child ->
                val name: String = child.string("name").orEmpty()
                val same: JsonObject = named[name]?.firstOrNull() ?: return@flatMap emptyList()
                named[name] = named.getValue(name).drop(1)
                compare(component, child, same, path + name, layer to main)
            }
    }

    /** The styles that Penpot says that a [layer] changes, whose size is its place in [isCopy]. */
    private fun styles(layer: JsonObject, main: JsonObject, isCopy: Boolean): List<Value> {
        // The main around it gives them, and not the copy
        if (PenpotItemStyles.GivenByKey in layer) return emptyList()
        val tokens: JsonObject? = layer.child("appliedTokens")
        val mainTokens: JsonObject? = main.child("appliedTokens")
        fun value(tokens: JsonObject?, keys: List<String>): String =
            keys.mapNotNull { tokens?.string(it) }.distinct().joinToString().ifEmpty { "none" }
        return layer.strings(PenpotScreensExtractor.ChangedKey).flatMap { group ->
            val names: Map<String, List<String>> =
                if (group == PenpotComponents.SizeGroup) {
                    if (isCopy) emptyMap()
                    else mapOf("width" to listOf("width"), "height" to listOf("height"))
                } else {
                    val name: String = PenpotLayerStyles.GroupNames[group] ?: group
                    mapOf(name to PenpotItemStyles.StyleTokens[group].orEmpty())
                }
            names
                .map { (name, keys) ->
                    Value(name, value(mainTokens, keys), value(tokens, keys), isDrawn = true)
                }
                .filter { it.main != it.copy }
        }
    }

    private fun direction(layer: JsonObject, main: JsonObject): Value? {
        if (flow(layer).size < 2) return null
        val own: String = layer.string("layoutFlexDir") ?: return null
        val design: String = main.string("layoutFlexDir") ?: return null
        return if (own == design) null else Value("direction of its layers", design, own)
    }

    private fun justified(component: String, layer: JsonObject, main: JsonObject): Value? {
        if (layer.string("layout") != "flex") return null
        // A row that scrolls starts where the copy shows it
        val isScrolled: Boolean =
            PenpotScrolledRow.isAtEnd(layer) || PenpotScrolledRow.isAtEnd(main)
        if (isScrolled && scrolls(component)) return null
        val own: String = layer.string("layoutJustifyContent") ?: "start"
        val design: String = main.string("layoutJustifyContent") ?: "start"
        if (own == design) return null
        val vertical: Boolean = isColumn(layer)
        val sizing: String = if (vertical) "layoutItemVSizing" else "layoutItemHSizing"
        val flow: List<JsonObject> = flow(layer)
        if (layer.string(sizing) == "auto" || flow.any { it.string(sizing) == "fill" }) return null
        if (flow.isEmpty() || flow.size == 1 && setOf(own, design) == StartOfOne) return null
        return Value("alignment of its layers", place(design, vertical), place(own, vertical))
    }

    private fun aligned(
        layer: JsonObject,
        main: JsonObject,
        board: Pair<JsonObject, JsonObject>,
    ): Value? {
        val (around: JsonObject, design: JsonObject) = board
        if (around.string("layout") != "flex" || layer.flag("absolute") == true) return null
        fun of(layer: JsonObject, board: JsonObject): String =
            layer.string("layoutItemAlignSelf") ?: board.string("layoutAlignItems") ?: "start"
        val own: String = of(layer, around)
        val inMain: String = of(main, design)
        if (own == inMain) return null
        // Across a row the layers go up and down
        val vertical: Boolean = !isColumn(around)
        if (layer.string(if (vertical) "layoutItemVSizing" else "layoutItemHSizing") == "fill") {
            return null
        }
        if (!hasRoom(layer, around, vertical)) return null
        return Value("alignment", place(inMain, vertical), place(own, vertical))
    }

    /** Where a [value] puts a layer, up and down if [vertical], or at the sides. */
    private fun place(value: String, vertical: Boolean): String =
        PlaceNames[value to vertical] ?: value

    /** If [layer] is smaller than the [board] that aligns it: a text without a size can be. */
    private fun hasRoom(layer: JsonObject, board: JsonObject, vertical: Boolean): Boolean {
        val dimension: String = if (vertical) "height" else "width"
        val size: Double = layer.double(dimension) ?: return true
        val whole: Double = board.double(dimension) ?: return true
        val padding: Double =
            (if (vertical) listOf("p1", "p3") else listOf("p2", "p4")).sumOf {
                board.child("layoutPadding")?.double(it) ?: 0.0
            }
        return whole - padding - size > SizeTolerance
    }

    private fun margins(layer: JsonObject, main: JsonObject): Value? {
        fun of(layer: JsonObject, key: String): Double =
            layer.child("layoutItemMargin")?.double(key) ?: 0.0
        val changed: Map<String, String> = MarginSides.filterKeys { key ->
            abs(of(layer, key) - of(main, key)) > SizeTolerance
        }
        if (changed.isEmpty()) return null
        fun value(layer: JsonObject): String =
            changed.entries.joinToString { (key, side) -> "$side ${of(layer, key).penpotFormat()}" }
        return Value("margin", value(main), value(layer))
    }

    private fun fills(
        layer: JsonObject,
        main: JsonObject,
        board: Pair<JsonObject, JsonObject>,
    ): Value? {
        val changed: List<Pair<String, Boolean>> =
            listOf("width" to "layoutItemHSizing", "height" to "layoutItemVSizing").mapNotNull {
                (dimension, key) ->
                val fills: Boolean = layer.string(key) == "fill"
                if (fills == (main.string(key) == "fill")) return@mapNotNull null
                // As large as its board both ways
                val isFull: Boolean =
                    if (fills) !hasRoom(main, board.second, dimension == "height")
                    else !hasRoom(layer, board.first, dimension == "height")
                if (isFull) null else dimension to fills
            }
        if (changed.isEmpty()) return null
        fun value(ofCopy: Boolean): String = changed.joinToString { (dimension, fills) ->
            if (fills == ofCopy) "fills the $dimension" else "has a $dimension of its own"
        }
        return Value("size", value(ofCopy = false), value(ofCopy = true))
    }

    private fun flow(board: JsonObject): List<JsonObject> =
        board.objects("children").filter {
            it.flag("hidden") != true && it.flag("absolute") != true
        }

    private fun isColumn(board: JsonObject): Boolean =
        board.string("layoutFlexDir").orEmpty().startsWith("column")

    companion object {
        /**
         * The changes of all the [copies] that the code has, by component and property, the most
         * usual first: the others are faults by themselves.
         */
        fun groups(copies: List<List<Change>>): List<Group> =
            copies
                .flatMap { copy ->
                    copy.filter { it.isDrawn }.groupBy { it.component to it.property }.entries
                }
                .groupBy({ it.key }, { it.value })
                .map { (key, changed) ->
                    Group(
                        component = key.first,
                        property = key.second,
                        copies = changed.size,
                        changes =
                            changed
                                .flatten()
                                .groupingBy { it }
                                .eachCount()
                                .entries
                                .sortedByDescending { it.value }
                                .map { (change, count) ->
                                    val layer: String =
                                        change.layer.joinToString(" › ").ifEmpty { "the component" }
                                    "$count × `$layer`: main ${change.main}, copies ${change.copies}"
                                },
                    )
                }
                .sortedByDescending { it.copies }

        private const val SizeTolerance: Double = 0.5

        private val DrawingGroups: Set<String> =
            setOf(PenpotComponents.DefaultIconsGroup, PenpotComponents.DefaultImagesGroup)

        /** One layer is at the start of its board with the space between the layers too. */
        private val StartOfOne: Set<String> = setOf("start", "space-between")

        /** Where a value puts the layers, up and down or at the sides. */
        private val PlaceNames: Map<Pair<String, Boolean>, String> =
            mapOf(
                ("start" to true) to "at the top",
                ("center" to true) to "in the middle",
                ("end" to true) to "at the bottom",
                ("start" to false) to "at the start",
                ("center" to false) to "in the center",
                ("end" to false) to "at the end",
                ("stretch" to true) to "stretched",
                ("stretch" to false) to "stretched",
                ("space-between" to true) to "with the space between them",
                ("space-between" to false) to "with the space between them",
            )

        private val MarginSides: Map<String, String> =
            mapOf("m1" to "top", "m2" to "end", "m3" to "bottom", "m4" to "start")
    }
}
