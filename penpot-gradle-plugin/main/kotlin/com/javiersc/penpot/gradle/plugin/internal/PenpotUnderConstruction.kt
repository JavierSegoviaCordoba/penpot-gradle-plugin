package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The boards that say that they are under construction: the screens file has them whole, and the
 * generation only draws their navigation, the layers that are `navigation` and the system bars, and
 * a copy of the notice, the component that is `notice`, in the place of the rest. So what isn't
 * finished never reaches the generated code, whatever it is, and the check of the design still
 * reads it.
 */
internal object PenpotUnderConstruction {

    /** The list of the notice whose items are the buttons to the destinations. */
    const val DestinationsList: String = "destinations[]"

    /** The board of the notice with [DestinationsList] and what goes with it, as a caption. */
    internal const val DestinationsBoard: String = "destinations"

    /** The text of the button of the notice that goes back, if no omitted layer has one. */
    internal const val BackLabel: String = "Back"

    /** The value of the variant of the notice for a board that isn't an overlay. */
    internal const val PageValue: String = "page"

    /** The key of the screens file with the names of the notices of the library. */
    const val NoticesKey: String = "notices"

    /** The key of a screen that only what it omits goes back from. */
    const val OmitsBackKey: String = "omitsBack"

    /**
     * The screens file [whole] as the generation draws it: its boards under construction with only
     * their navigation and the notice, and only the components that the screens then have.
     */
    fun reduced(whole: JsonObject): JsonObject {
        if (whole.objects("screens").none { it.facts.isUnderConstruction }) return whole
        val root: JsonObject = PenpotScreenLinks.resolved(whole)
        val screens: List<JsonObject> = root.objects("screens")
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
        return JsonObject(out)
    }

    internal fun reduced(
        screens: List<JsonObject>,
        notices: List<JsonObject>,
    ): List<JsonObject> {
        val titles: Map<String, String> =
            screens
                .groupBy { PenpotOverlayKind.screen(it.string("screen").orEmpty()) }
                .mapValues { (_, boards: List<JsonObject>) ->
                    val name: String = boards.first().string("screen").orEmpty()
                    boards.firstNotNullOfOrNull { it.facts.title?.text }
                        ?: PenpotOverlayKind.of(name)?.first
                        ?: name
                }
        return screens.map { screen ->
            if (!screen.facts.isUnderConstruction) return@map screen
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
    ): Board =
        PenpotUnderConstructionBoard(
                root = rooted(board),
                name = name,
                screens = screens,
                notice = notice(name, width, notices)?.let(::ofOneBoard),
            )
            .board()

    /** The same [layer], with layers that no other board has: the generation tells them apart. */
    private fun ofOneBoard(layer: JsonObject): JsonObject =
        JsonObject(
            layer.mapValues { (key, value) ->
                if (key != "children" || value !is JsonArray) value
                else JsonArray(value.map { if (it is JsonObject) ofOneBoard(it) else it })
            }
        )

    /**
     * The variant of the notice for a board: the one with a value named after its kind, as
     * `dialog`, or else after its width, as `narrow`, or else `page` in a screen, or the first one
     * without them. A panel is as narrow as a phone also where the screens are wide.
     */
    internal fun notice(name: String, width: String, notices: List<JsonObject>): JsonObject? {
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

    internal fun facts(layer: JsonObject): PenpotFacts =
        if (layer.child("copy") != null) PenpotScreenReferences.facts(layer) else layer.facts

    internal fun isKept(layer: JsonObject): Boolean = facts(layer).isNavigationOfScreen

    /** [layer] is the bar of the system at the end of a screen. */
    internal fun isNavigationBar(layer: JsonObject): Boolean =
        PenpotScreenReferences.facts(layer).systemBar == PenpotSystemBar.Navigation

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
    internal fun isContainer(layer: JsonObject): Boolean =
        !isKept(layer) &&
            layer.child("copy") == null &&
            layer.objects("children").any { isKept(it) || isContainer(it) }

    internal fun isPinned(layer: JsonObject): Boolean = layer.flag("absolute") == true

    internal fun isRow(board: JsonObject): Boolean =
        board.string("layoutFlexDir")?.startsWith("column") != true

    internal fun area(layer: JsonObject): Double =
        (layer.double("width") ?: 0.0) * (layer.double("height") ?: 0.0)

    /**
     * The whole board of a screen as the vertical flex layout that the screens are: a row is the
     * only layer of a column, and a board without a layout, whose only navigation is the system
     * bars, is a column with them at its ends. Any other one stays as it is, as nothing says where
     * its navigation goes, and the generator reports it.
     */
    internal fun rooted(board: JsonObject): JsonObject {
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
            isContainer(layer) || facts(layer).isNavigation
        }
        if (hasNavigation) return board
        return column(board, children.sortedBy { it.child("offsets")?.double("top") ?: 0.0 })
    }

    /** [board] as a column of [children] without a gap nor a padding. */
    internal fun column(board: JsonObject, children: List<JsonObject>): JsonObject =
        JsonObject(
            board.filterKeys { it !in LayoutKeys } +
                mapOf(
                    "layout" to JsonPrimitive("flex"),
                    "layoutFlexDir" to JsonPrimitive("column"),
                    "children" to JsonArray(children),
                )
        )

    /**
     * A board that only places the navigation inside it, without what the generator can't draw of
     * it, as a padding or a fill without a token: only the navigation is checked.
     */
    internal fun drawable(board: JsonObject): JsonObject {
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

    internal fun isFixed(layer: JsonObject, sizing: String): Boolean =
        layer.string(sizing).let { it == null || it == "fix" }

    internal fun JsonObject.hasToken(key: String): Boolean =
        child("appliedTokens")?.string(key) != null

    /** The name of the room of the notice. */
    internal const val ContentName: String = "under construction"

    /** The name of the empty layers in the place of the omitted ones. */
    internal const val RoomName: String = "omitted"

    internal val RadiusKeys: Set<String> = setOf("r1", "r2", "r3", "r4")

    internal val LimitKeys: Set<String> =
        setOf("layoutItemMinW", "layoutItemMaxW", "layoutItemMinH", "layoutItemMaxH")

    /** The values that a board only has with a token. */
    internal val TokenKeys: Set<String> = RadiusKeys + LimitKeys

    /** What a board paints, which stays in it when its layers go in a row inside it. */
    internal val PaintKeys: Set<String> = RadiusKeys + setOf("fills", "strokes", "shadows")

    /** How a board places its layers. */
    internal val LayoutKeys: Set<String> =
        setOf(
            "layoutGap",
            "layoutPadding",
            "layoutJustifyContent",
            "layoutAlignItems",
            "layoutWrapType",
        )

    /** What the boards around the notice don't have, as they are all the room of their parents. */
    internal val AroundNoticeKeys: Set<String> =
        LimitKeys + setOf(PenpotFacts.Key, "layoutWrapType")

    /** Where a main is in its own page, which says nothing of a copy of it. */
    internal val PlaceKeys: Set<String> =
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
