package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The boards marked with `@under-construction`, as `Home [wide] @under-construction`: the screens
 * file has them whole, and the generation only draws their navigation, the layers marked with
 * `@navigation` and the system bars, and a copy of the notice, the component whose main is marked
 * with `@under-construction`, in the place of the rest. So what isn't finished never reaches the
 * generated code, whatever it is, and the check of the design still reads it.
 */
internal object PenpotUnderConstruction {

    /** The list of the notice whose items are the buttons to the destinations. */
    const val DestinationsList: String = "destinations[]"

    /** The board of the notice with [DestinationsList] and what goes with it, as a caption. */
    private const val DestinationsBoard: String = "destinations"

    /** The text of the button of the notice that goes back, if no omitted layer has one. */
    private const val BackLabel: String = "Back"

    /** The value of the variant of the notice for a board that isn't an overlay. */
    private const val PageValue: String = "page"

    /** The key of the screens file with the names of the notices of the library. */
    const val NoticesKey: String = "notices"

    /** The key of a screen that only what it omits goes back from. */
    const val OmitsBackKey: String = "omitsBack"

    /** If the [marks] in the name of the board of a screen say that it is under construction. */
    fun isMarked(marks: List<String>): Boolean = PenpotMarks.ofScreen(marks).underConstruction

    /** If the annotation of a main says that it is the notice. */
    fun isNotice(annotation: String?): Boolean =
        PenpotMarks.UnderConstruction in PenpotMarks.keysOf(annotation.orEmpty().lines())

    /**
     * The screens file [screensJson] as the generation draws it: its boards under construction with
     * only their navigation and the notice, and only the components that the screens then have.
     */
    fun reduced(screensJson: String): String {
        val root: JsonObject =
            PenpotScreenLinks.resolved(Json.parseToJsonElement(screensJson) as JsonObject)
        val screens: List<JsonObject> = root.objects("screens")
        if (screens.none { isMarked(it.strings("marks")) }) return screensJson
        val components: JsonObject = root.child("components") ?: JsonObject(emptyMap())
        val notices: List<JsonObject> =
            root.strings(NoticesKey).singleOrNull()?.let(components::objects).orEmpty()
        val drawn: List<JsonObject> = reduced(screens, notices)
        val used: Set<String> = drawn.flatMap(::usedComponents).toSet()
        val out: Map<String, JsonElement> =
            root +
                mapOf(
                    "screens" to JsonArray(drawn),
                    "components" to JsonObject(components.filterKeys { it in used }),
                )
        return JsonObject(out).toString()
    }

    private fun reduced(
        screens: List<JsonObject>,
        notices: List<JsonObject>,
    ): List<JsonObject> {
        val titles: Map<String, String> =
            screens
                .groupBy { PenpotOverlayKind.screen(it.string("screen").orEmpty()) }
                .mapValues { (_, boards: List<JsonObject>) ->
                    val name: String = boards.first().string("screen").orEmpty()
                    boards.firstNotNullOfOrNull { PenpotMarks.ofScreen(it.strings("marks")).title }
                        ?: PenpotOverlayKind.of(name)?.first
                        ?: name
                }
        return screens.map { screen ->
            if (!isMarked(screen.strings("marks"))) return@map screen
            val board: Board =
                board(
                    board = screen.child("root")!!,
                    name = screen.string("screen").orEmpty(),
                    width = screen.string("width").orEmpty(),
                    screens = titles,
                    notices = notices,
                )
            JsonObject(
                buildMap {
                    putAll(screen)
                    put("root", board.root)
                    if (board.omitsBack) put(OmitsBackKey, JsonPrimitive(true))
                }
            )
        }
    }

    /** The names of the components of the copies inside [element]. */
    fun usedComponents(element: JsonElement): List<String> =
        when (element) {
            is JsonObject ->
                listOfNotNull(element.child("copy")?.string("component")) +
                    element.values.flatMap(::usedComponents)
            is JsonArray -> element.flatMap(::usedComponents)
            else -> emptyList()
        }

    /** The variant of a [main], to sort the ones of a component. */
    fun properties(main: JsonObject): String = main.child("copy")?.get("properties").toString()

    /** A board of a screen under construction. */
    class Board(
        val root: JsonObject,
        /** What it omits goes back, and its navigation doesn't. */
        val omitsBack: Boolean,
    )

    /**
     * The [board] of [width] of the screen [name] with only its navigation and the notice, a copy
     * of one of its mains, [notices], or an empty place for it without them. The links of the
     * omitted layers to one of the [screens], as [PenpotOverlayKind.screen] names them, which the
     * navigation doesn't have, are buttons of the notice with the title that each screen has there,
     * and so is the way back, if only the omitted layers have it.
     */
    fun board(
        board: JsonObject,
        name: String,
        width: String,
        screens: Map<String, String>,
        notices: List<JsonObject>,
    ): Board = Reducer(rooted(board), name, screens, notice(name, width, notices)).board()

    /**
     * The variant of the notice for a board: the one with a value named after its kind, as
     * `dialog`, or else after its width, as `narrow`, or else `page` in a screen, or the first one
     * without them. A panel is as narrow as a phone also where the screens are wide.
     */
    private fun notice(name: String, width: String, notices: List<JsonObject>): JsonObject? {
        fun has(notice: JsonObject, value: String): Boolean {
            val properties: JsonObject = notice.child("copy")?.child("properties") ?: return false
            return properties.keys.any { properties.string(it).equals(value, ignoreCase = true) }
        }
        val kind: PenpotOverlayKind? = PenpotOverlayKind.of(name)?.second
        val room: String = if (kind == PenpotOverlayKind.Panel) "narrow" else width
        return listOfNotNull(kind?.suffix, room, PageValue.takeIf { kind == null })
            .firstNotNullOfOrNull { value -> notices.firstOrNull { has(it, value) } }
            ?: notices.firstOrNull()
    }

    /** The marks of the layers that a screen under construction draws. */
    private val KeptMarks: Set<String> =
        setOf(
            PenpotMarks.Navigation,
            PenpotScreenReferences.StatusBarMark,
            PenpotScreenReferences.NavigationBarMark,
        )

    private fun marks(layer: JsonObject): Set<String> =
        if (layer.child("copy") != null) PenpotScreenReferences.marks(layer)
        else PenpotMarks.keysOf(layer.strings("marks"))

    private fun isKept(layer: JsonObject): Boolean = marks(layer).any { it in KeptMarks }

    /**
     * The layers of a [board] that its screen draws while it is under construction: the ones that
     * are navigation, and everything inside them. The clicks of the others aren't generated.
     */
    fun kept(board: JsonObject): Set<JsonObject> {
        val out: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        fun all(layer: JsonObject) {
            out += layer
            layer.objects("children").forEach(::all)
        }
        fun visit(layer: JsonObject) {
            if (isKept(layer)) all(layer) else layer.objects("children").forEach(::visit)
        }
        visit(board)
        return out
    }

    /** [layer] is a board that is only drawn to place the navigation inside it. */
    private fun isContainer(layer: JsonObject): Boolean =
        !isKept(layer) &&
            layer.child("copy") == null &&
            layer.objects("children").any { isKept(it) || isContainer(it) }

    private fun isPinned(layer: JsonObject): Boolean = layer.flag("absolute") == true

    private fun isRow(board: JsonObject): Boolean =
        board.string("layoutFlexDir")?.startsWith("column") != true

    private fun area(layer: JsonObject): Double =
        (layer.double("width") ?: 0.0) * (layer.double("height") ?: 0.0)

    /**
     * The whole board of a screen as the vertical flex layout that the screens are: a row is the
     * only layer of a column, and a board without a layout, whose only navigation is the system
     * bars, is a column with them at its ends. Any other one stays as it is, as nothing says where
     * its navigation goes, and the generator reports it.
     */
    private fun rooted(board: JsonObject): JsonObject {
        val children: List<JsonObject> = board.objects("children")
        if (board.string("layout") == "flex") {
            if (!isRow(board)) return board
            val (pinned: List<JsonObject>, placed: List<JsonObject>) =
                children.partition(::isPinned)
            val row: Map<String, JsonElement> =
                board.filterKeys { it !in PaintKeys } +
                    mapOf(
                        "name" to JsonPrimitive("content"),
                        "layoutItemHSizing" to JsonPrimitive("fill"),
                        "layoutItemVSizing" to JsonPrimitive("fill"),
                        "children" to JsonArray(placed),
                    )
            return column(board, pinned + JsonObject(row))
        }
        val hasNavigation: Boolean = children.any { layer ->
            isContainer(layer) || PenpotMarks.Navigation in marks(layer)
        }
        if (hasNavigation) return board
        return column(board, children.sortedBy { it.child("offsets")?.double("top") ?: 0.0 })
    }

    /** [board] as a column of [children] without a gap nor a padding. */
    private fun column(board: JsonObject, children: List<JsonObject>): JsonObject =
        JsonObject(
            board.filterKeys { it !in LayoutKeys } +
                mapOf(
                    "layout" to JsonPrimitive("flex"),
                    "layoutFlexDir" to JsonPrimitive("column"),
                    "children" to JsonArray(children),
                )
        )

    private class Reducer(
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

        // region links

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

        // endregion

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

        // region notice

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

        // endregion

        // region room

        private fun JsonObject.fills(board: JsonObject): Boolean =
            string(if (isRow(board)) "layoutItemHSizing" else "layoutItemVSizing") == "fill"

        /**
         * If the navigation of [board] would move without the omitted [layer]: it fills the board,
         * or the board spreads its layers.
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

        // endregion
    }

    /**
     * A board that only places the navigation inside it, without what the generator can't draw of
     * it, as a padding or a fill without a token: only the navigation is checked.
     */
    private fun drawable(board: JsonObject): JsonObject {
        val out: MutableMap<String, JsonElement> = board.toMutableMap()
        listOf("interactions", "strokes").forEach(out::remove)
        if (board.hasToken("fill") && "fills" in board) out["fills"] = JsonPrimitive(1)
        else out.remove("fills")
        if (!board.hasToken("shadow")) out.remove("shadows")
        TokenKeys.filterNot { board.hasToken(it) }.forEach(out::remove)
        listOf("layoutPadding", "layoutGap", "layoutItemMargin").forEach { key ->
            board.child(key)?.let { spacing ->
                out[key] = JsonObject(spacing.filterKeys { board.hasToken(it) })
            }
        }
        listOf("layoutJustifyContent", "layoutAlignItems", "layoutItemAlignSelf")
            .filter { board.string(it) == "stretch" }
            .forEach(out::remove)
        return JsonObject(out)
    }

    private fun isFixed(layer: JsonObject, sizing: String): Boolean =
        layer.string(sizing).let { it == null || it == "fix" }

    private fun JsonObject.hasToken(key: String): Boolean =
        child("appliedTokens")?.string(key) != null

    /** The name of the room of the notice. */
    private const val ContentName: String = "under construction"

    /** The name of the empty layers in the place of the omitted ones. */
    private const val RoomName: String = "omitted"

    private val RadiusKeys: Set<String> = setOf("r1", "r2", "r3", "r4")

    private val LimitKeys: Set<String> =
        setOf("layoutItemMinW", "layoutItemMaxW", "layoutItemMinH", "layoutItemMaxH")

    /** The values that a board only has with a token. */
    private val TokenKeys: Set<String> = RadiusKeys + LimitKeys

    /** What a board paints, which stays in it when its layers go in a row inside it. */
    private val PaintKeys: Set<String> = RadiusKeys + setOf("fills", "strokes", "shadows")

    /** How a board places its layers. */
    private val LayoutKeys: Set<String> =
        setOf(
            "layoutGap",
            "layoutPadding",
            "layoutJustifyContent",
            "layoutAlignItems",
            "layoutWrapType",
        )

    /** What the boards around the notice don't have, as they are all the room of their parents. */
    private val AroundNoticeKeys: Set<String> = LimitKeys + setOf("marks", "layoutWrapType")

    /** Where a main is in its own page, which says nothing of a copy of it. */
    private val PlaceKeys: Set<String> =
        setOf(
            "absolute",
            "fixedScroll",
            "offsets",
            "constraintsH",
            "constraintsV",
            "layoutItemMargin",
            "layoutItemAlignSelf",
        )
}
