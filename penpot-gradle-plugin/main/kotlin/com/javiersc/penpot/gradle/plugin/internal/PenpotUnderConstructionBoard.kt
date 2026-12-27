package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.AroundNoticeKeys
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.BackLabel
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.Board
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.ContentName
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.DestinationsBoard
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.DestinationsList
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.PlaceKeys
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.RoomName
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.area
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.drawable
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.hasToken
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.isContainer
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.isFixed
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.isKept
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.isPinned
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.isRow
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.kept
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction.marks
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What is left of the board [root] of a screen under construction: see
 * [PenpotUnderConstruction.board].
 */
internal class PenpotUnderConstructionBoard(
    private val root: JsonObject,
    private val name: String,
    private val screens: Map<String, String>,
    private val notice: JsonObject?,
) {

    /** An overlay that hugs its layers, and isn't a panel, has no room to center the notice. */
    private val fillsHeight: Boolean =
        PenpotOverlayKind.of(name)?.second.let {
            it == null || it == PenpotOverlayKind.Panel
        } || root.string("layoutItemVSizing") != "auto"

    /** The board that omits the most, out of the pinned ones, where the notice goes. */
    private val place: JsonObject = run {
        fun containers(board: JsonObject): List<JsonObject> =
            listOf(board) +
                board
                    .objects("children")
                    .filter { isContainer(it) && !isPinned(it) }
                    .flatMap(::containers)
        containers(root).maxBy { board -> omitted(board).sumOf(::area) }
    }

    /** The layer of [place] that the notice replaces, or null if nothing is omitted there. */
    private val replaced: JsonObject? = omitted(place).maxByOrNull(::area)

    /** A menu that is all navigation has nothing to say with the notice. */
    private val isWholeMenu: Boolean =
        PenpotOverlayKind.of(name)?.second == PenpotOverlayKind.Menu && replaced == null

    private fun omitted(board: JsonObject): List<JsonObject> =
        board.objects("children").filter { !isKept(it) && !isContainer(it) && !isPinned(it) }

    fun board(): Board {
        val kept: List<JsonObject> = links(root, isOmitted = false)
        val omitted: List<JsonObject> = links(root, isOmitted = true)
        val reached: Set<String> =
            kept.mapNotNull(::destination).toSet() + PenpotOverlayKind.screen(name)
        val destinations: List<JsonObject> =
            omitted
                .filter { link -> destination(link)?.let { it in screens - reached } == true }
                .distinctBy(::destination)
        // Without it, a dialog whose navigation has no button to close it can't be closed
        val back: JsonObject? = omitted.firstOrNull(::goesBack).takeIf { kept.none(::goesBack) }
        val buttons: List<JsonObject> = destinations + listOfNotNull(back)
        return Board(
            root = JsonObject(drawable(root) + ("children" to children(root, buttons))),
            omitsBack = back != null && notice?.let(::hasButton) != true,
        )
    }

    /** If a [layer] of the notice has a button, in its list of [DestinationsList]. */
    private fun hasButton(layer: JsonObject): Boolean {
        val children: List<JsonObject> = layer.objects("children")
        return if (layer.string("name").orEmpty().trim() == DestinationsList) {
            children.any { it.child("copy") != null }
        } else children.any(::hasButton)
    }

    /** The clicks of the prototype of the omitted layers of [layer], or of the other ones. */
    private fun links(layer: JsonObject, isOmitted: Boolean): List<JsonObject> {
        if (layer !== root && !isContainer(layer)) {
            return if (isKept(layer) == isOmitted) emptyList() else allLinks(layer)
        }
        // A container only places its layers, so its own click is omitted
        val own: List<JsonObject> = if (isOmitted) clicks(layer) else emptyList()
        return own + layer.objects("children").flatMap { links(it, isOmitted) }
    }

    private fun allLinks(layer: JsonObject): List<JsonObject> =
        if (layer.flag("hidden") == true) emptyList()
        else clicks(layer) + layer.objects("children").flatMap(::allLinks)

    private fun clicks(layer: JsonObject): List<JsonObject> =
        layer.objects("interactions").filter { it.string("event") == null }

    /** The screen or the overlay that a [link] opens, or null if it goes back. */
    private fun destination(link: JsonObject): String? =
        link.string("screen")?.let(PenpotOverlayKind::screen)

    private fun goesBack(link: JsonObject): Boolean =
        link.string("action") in setOf("back", "close-overlay")

    /** What the button that goes back says: the text of an omitted layer that does, if any. */
    private val backLabel: String by lazy {
        fun texts(layer: JsonObject): List<String> =
            if (layer.flag("hidden") == true) emptyList()
            else
                listOfNotNull(layer.string("text")?.trim()?.takeIf(String::isNotEmpty)) +
                    layer.objects("children").flatMap(::texts)
        fun labels(layer: JsonObject): List<String> =
            when {
                layer.flag("hidden") == true || isKept(layer) -> emptyList()
                clicks(layer).any(::goesBack) -> texts(layer).take(1)
                else -> layer.objects("children").flatMap(::labels)
            }
        root.objects("children").firstNotNullOfOrNull { labels(it).firstOrNull() } ?: BackLabel
    }

    private fun children(board: JsonObject, destinations: List<JsonObject>): JsonArray {
        val out: MutableList<JsonObject> = mutableListOf()
        for (layer: JsonObject in board.objects("children")) {
            when {
                isKept(layer) -> out += layer
                isContainer(layer) -> out += container(layer, board, destinations)
                layer === replaced -> out += content(board, destinations)
                // The notice takes all the room that its board has
                board === place || isPinned(layer) || !leavesRoom(layer, board) -> Unit
                else -> {
                    // What is omitted together leaves one room
                    val last: JsonObject? = out.lastOrNull()?.takeIf { it.isRoom() }
                    if (last != null) out.removeAt(out.lastIndex)
                    out += room(board, fills = last?.fills(board) == true || layer.fills(board))
                }
            }
        }
        if (board === place && replaced == null && !isWholeMenu) {
            val isAfter: (JsonObject) -> Boolean = { layer ->
                isPinned(layer) || PenpotScreenReferences.NavigationBarMark in marks(layer)
            }
            out.add(out.indexOfLast { !isAfter(it) } + 1, content(board, destinations))
        }
        // The layers of a stack go from the top one to the bottom one, which the notice is
        if (board === place && board.string("layout") != "flex") {
            out.sortBy { it.string("name") == ContentName }
        }
        return JsonArray(out)
    }

    /** A board that only places the navigation inside it, and the notice, if it is there. */
    private fun container(
        layer: JsonObject,
        parent: JsonObject,
        destinations: List<JsonObject>,
    ): JsonObject {
        val out: MutableMap<String, JsonElement> = drawable(layer).toMutableMap()
        out["children"] = children(layer, destinations)
        if (holdsPlace(layer)) {
            // Around the notice it is all the room that its parent has
            AroundNoticeKeys.forEach(out::remove)
            out["layoutItemHSizing"] = JsonPrimitive("fill")
            out["layoutItemVSizing"] = JsonPrimitive(if (fillsHeight) "fill" else "auto")
            return JsonObject(out)
        }
        fun isFixedWithoutToken(sizing: String, dimension: String): Boolean =
            isFixed(layer, sizing) && !layer.hasToken(dimension)
        if (isFixedWithoutToken("layoutItemHSizing", "width")) {
            out["layoutItemHSizing"] = JsonPrimitive(if (isRow(parent)) "auto" else "fill")
        }
        if (isFixedWithoutToken("layoutItemVSizing", "height")) {
            out["layoutItemVSizing"] = JsonPrimitive("auto")
        }
        return JsonObject(out)
    }

    private fun holdsPlace(layer: JsonObject): Boolean =
        layer === place || layer.objects("children").any(::holdsPlace)

    /** The room of the notice, which is in its center. */
    private fun content(board: JsonObject, destinations: List<JsonObject>): JsonObject {
        val copy: JsonObject? = notice?.let { copy(it, destinations) }
        val content: Map<String, JsonElement> =
            mapOf(
                "name" to JsonPrimitive(ContentName),
                "type" to JsonPrimitive("frame"),
                "layout" to JsonPrimitive("flex"),
                "layoutFlexDir" to JsonPrimitive("column"),
                "layoutJustifyContent" to JsonPrimitive("center"),
                "layoutAlignItems" to JsonPrimitive("center"),
                "layoutItemHSizing" to JsonPrimitive("fill"),
                "layoutItemVSizing" to JsonPrimitive(if (fillsHeight) "fill" else "auto"),
                "children" to JsonArray(listOfNotNull(copy)),
            )
        if (board.string("layout") == "flex") return JsonObject(content)
        val sides: List<String> = listOf("top", "left", "bottom", "right")
        return JsonObject(
            content +
                board.filterKeys { it == "width" || it == "height" } +
                mapOf(
                    "constraintsH" to JsonPrimitive("leftright"),
                    "constraintsV" to JsonPrimitive("topbottom"),
                    "offsets" to JsonObject(sides.associateWith { JsonPrimitive(0) }),
                )
        )
    }

    /** The copy of the [main] of the notice, with a button for each one of [destinations]. */
    private fun copy(main: JsonObject, destinations: List<JsonObject>): JsonObject {
        val out: MutableMap<String, JsonElement> =
            filled(main, destinations).filterKeys { it !in PlaceKeys }.toMutableMap()
        // A width without a token is the one of its place, and its height is always its own
        if (isFixed(main, "layoutItemHSizing") && !main.hasToken("width")) {
            out["layoutItemHSizing"] = JsonPrimitive("fill")
        }
        out["layoutItemVSizing"] = JsonPrimitive("auto")
        return JsonObject(out)
    }

    /** A [layer] of the notice, which doesn't draw its buttons without [destinations]. */
    private fun filled(layer: JsonObject, destinations: List<JsonObject>): JsonObject {
        val name: String = layer.string("name").orEmpty().trim()
        val children: List<JsonObject> = layer.objects("children")
        val items: List<JsonObject> =
            if (name != DestinationsList) children.map { filled(it, destinations) }
            else {
                // Its first copy is the button of every destination
                val button: JsonObject? = children.firstOrNull { it.child("copy") != null }
                if (button == null) emptyList() else destinations.map { button(button, it) }
            }
        val isHidden: Boolean =
            destinations.isEmpty() && (name == DestinationsList || name == DestinationsBoard)
        val hidden: Map<String, JsonElement> =
            if (isHidden) mapOf("hidden" to JsonPrimitive(true)) else emptyMap()
        if (children.isEmpty()) return JsonObject(layer + hidden)
        return JsonObject(layer + hidden + ("children" to JsonArray(items)))
    }

    /** The copy [button] with the title of the destination of [link], or [backLabel]. */
    private fun button(button: JsonObject, link: JsonObject): JsonObject {
        val label: String =
            if (goesBack(link)) backLabel else destination(link)?.let(screens::get).orEmpty()
        var isNamed = false
        fun named(layer: JsonObject): JsonObject {
            if (isNamed || layer.flag("hidden") == true) return layer
            if (layer.string("type") == "text") {
                isNamed = true
                return JsonObject(layer + ("text" to JsonPrimitive(label)))
            }
            val children: List<JsonObject> = layer.objects("children")
            if (children.isEmpty()) return layer
            return JsonObject(layer + ("children" to JsonArray(children.map(::named))))
        }
        return JsonObject(named(button) + ("interactions" to JsonArray(listOf(link))))
    }

    private fun JsonObject.fills(board: JsonObject): Boolean =
        string(if (isRow(board)) "layoutItemHSizing" else "layoutItemVSizing") == "fill"

    /**
     * If the navigation of [board] would move without the omitted [layer]: it fills the board, or
     * the board spreads its layers.
     */
    private fun leavesRoom(layer: JsonObject, board: JsonObject): Boolean =
        board.string("layout") == "flex" &&
            (layer.fills(board) ||
                board.string("layoutJustifyContent")?.startsWith("space-") == true)

    private fun JsonObject.isRoom(): Boolean = string("name") == RoomName

    /** An empty layer in the place of the omitted ones of [board], which [fills] it as them. */
    private fun room(board: JsonObject, fills: Boolean): JsonObject {
        val filled: String = if (isRow(board)) "layoutItemHSizing" else "layoutItemVSizing"
        fun sizing(key: String): JsonPrimitive =
            JsonPrimitive(if (fills && key == filled) "fill" else "auto")
        return JsonObject(
            mapOf(
                "name" to JsonPrimitive(RoomName),
                "type" to JsonPrimitive("frame"),
                "layout" to JsonPrimitive("flex"),
                "layoutFlexDir" to JsonPrimitive("row"),
                "layoutItemHSizing" to sizing("layoutItemHSizing"),
                "layoutItemVSizing" to sizing("layoutItemVSizing"),
            )
        )
    }
}
