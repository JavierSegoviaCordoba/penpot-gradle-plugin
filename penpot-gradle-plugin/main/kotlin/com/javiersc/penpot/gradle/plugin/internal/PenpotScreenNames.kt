package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The names of the copies, the texts and the lists of the [boards] of a screen, whose values are
 * parameters of it. The ones with one name and the same values are one parameter. If their values
 * differ, as the `row 1` of two lists, each one has the names of the boards around it that tell
 * them apart, as `trips row 1`, and the ones that no board tells apart are numbered, as `card` and
 * `card 2`.
 *
 * [copyName] is the name of a copy, and [boards] are all the ones of the screen, as a layer has the
 * same name in every width.
 */
internal class PenpotScreenNames(
    boards: List<JsonObject>,
    private val copyName: (JsonObject) -> String,
) {

    /**
     * A copy, a text or a list of a board, with the names of the boards [around] it, from the outer
     * one.
     */
    private class Placed(
        val node: JsonObject,
        val kind: Kind,
        val name: String,
        val around: List<String>,
        /** The board that it is in, by its place, as two of them can have one name. */
        val board: List<Int>,
    ) {
        val key: Pair<Kind, String> = kind to name
    }

    private enum class Kind {
        Copy,
        Text,
        List,
    }

    /** The boards that a name needs: the last [depth] ones, without the [shared] ones. */
    private class Rule(val shared: Set<String>, val depth: Int) {
        fun boards(placed: Placed): List<String> =
            placed.around.filterNot { it in shared }.takeLast(depth)

        fun name(placed: Placed): String = (boards(placed) + placed.name).joinToString(" ")
    }

    private val rules: Map<Pair<Kind, String>, Rule> = run {
        val placed: List<List<Placed>> = boards.map(::placed)
        placed
            .flatten()
            .groupBy { it.key }
            .mapNotNull { (key, all) ->
                val byBoard: List<List<Placed>> = placed.map { board ->
                    board.filter { it.key == key }
                }
                rule(all, byBoard)?.let { key to it }
            }
            .toMap()
    }

    /** The names of the copies and the texts of a [board] of the screen, by its layer. */
    fun of(board: JsonObject): Map<JsonObject, String> = named(board).first

    /**
     * The names of the lists of a [board] by its layer, as the ones of a list in a copy: the boards
     * that tell it apart, as `trips`, and its own, as `rows`.
     */
    fun lists(board: JsonObject): Map<JsonObject, List<String>> {
        val names: MutableMap<JsonObject, List<String>> = java.util.IdentityHashMap()
        val used: MutableMap<List<String>, Int> = mutableMapOf()
        for (placed: Placed in placed(board).filter { it.kind == Kind.List }) {
            val boards: List<String> = rules[placed.key]?.boards(placed).orEmpty()
            val count: Int = (used[boards + placed.name] ?: 0) + 1
            used[boards + placed.name] = count
            val own: String = if (count == 1) placed.name else "${placed.name} $count"
            names[placed.node] = boards + own
        }
        return names
    }

    /** The names that several layers of a [board] have, so they are numbered, with how many. */
    fun numbered(board: JsonObject): Map<String, Int> =
        named(board)
            .second
            .filterValues { it > 1 }
            .entries
            .groupBy({ it.key.second }, { it.value })
            .mapValues { (_, counts) -> counts.max() }

    private fun named(
        board: JsonObject
    ): Pair<Map<JsonObject, String>, Map<Pair<Kind, String>, Int>> {
        val names: MutableMap<JsonObject, String> = java.util.IdentityHashMap()
        val used: MutableMap<Pair<Kind, String>, Int> = mutableMapOf()
        for (placed: Placed in placed(board)) {
            val rule: Rule? = rules[placed.key]
            if (rule == null) {
                names[placed.node] = placed.name
                continue
            }
            val name: String = rule.name(placed)
            val count: Int = (used[placed.kind to name] ?: 0) + 1
            used[placed.kind to name] = count
            names[placed.node] = if (count == 1) name else "$name $count"
        }
        return names to used
    }

    /** What tells apart the layers with one name, [all], or null if they are one parameter. */
    private fun rule(all: List<Placed>, boards: List<List<Placed>>): Rule? {
        val differs: Boolean = boards.any { placed ->
            val isRepeated: Boolean =
                when (placed.firstOrNull()?.kind) {
                    Kind.Copy -> placed.distinctBy { it.board }.size < placed.size
                    Kind.List -> placed.size > 1
                    else -> false
                }
            isRepeated || placed.map { values(it.node) }.distinct().size > 1
        }
        if (!differs) return null
        val shared: Set<String> =
            all.map { it.around.toSet() }.reduce { one, other -> one intersect other }
        val most: Int = all.maxOf { placed -> placed.around.count { it !in shared } }
        fun repeated(depth: Int): Int {
            val rule = Rule(shared, depth)
            return boards.sumOf { placed -> placed.size - placed.distinctBy(rule::name).size }
        }
        val depth: Int = (0..most).minBy(::repeated)
        return Rule(shared, depth)
    }

    private fun placed(board: JsonObject): List<Placed> {
        val found: MutableList<Placed> = mutableListOf()
        fun visit(node: JsonObject, around: List<String>, place: List<Int>) {
            node.objects("children").forEachIndexed { index, child ->
                if (child.flag("hidden") == true) return@forEachIndexed
                val name: String = child.string("name").orEmpty().trim()
                when {
                    child.child("copy") != null ->
                        found += Placed(child, Kind.Copy, copyName(child), around, place)
                    child.string("text") != null ->
                        found += Placed(child, Kind.Text, name, around, place)
                    // Its layers are the sample of its items, so none of them is a parameter
                    isList(child) ->
                        found += Placed(child, Kind.List, listName(child), around, place)
                    else -> visit(child, around + name.removeSuffix("[]").trim(), place + index)
                }
            }
        }
        visit(board, emptyList(), emptyList())
        return found
    }

    /** What a [node] gives to the screen: its texts, its photos, its copies and its clicks. */
    private fun values(node: JsonElement): JsonElement =
        when (node) {
            is JsonArray -> JsonArray(node.map(::values))
            is JsonObject ->
                JsonObject(
                    node
                        .filterKeys { it in ValueKeys }
                        .filterNot { (key, value) ->
                            key == "hidden" && value == JsonPrimitive(false)
                        }
                        .mapValues { (key, value) ->
                            if (key == "children") values(value) else value
                        }
                )
            else -> node
        }

    companion object {
        /**
         * If a [board] of a screen is a list whose items are of the caller: its name ends in `[]`,
         * and it isn't marked with `@string`, which says that its rows are always the same ones.
         */
        fun isList(board: JsonObject): Boolean =
            board.child("copy") == null &&
                board.string("layout") == "flex" &&
                board.string("name").orEmpty().trim().endsWith(ListSuffix) &&
                PenpotMarks.ofBoard(board.strings("marks")).strings.isEmpty()

        /** The name of a [list], as `rows` for `rows[]`. */
        fun listName(list: JsonObject): String =
            list.string("name").orEmpty().trim().removeSuffix(ListSuffix).trim()

        private const val ListSuffix: String = "[]"

        private val ValueKeys: Set<String> =
            setOf("name", "text", "hidden", "copy", "image", "interactions", "children")
    }
}
