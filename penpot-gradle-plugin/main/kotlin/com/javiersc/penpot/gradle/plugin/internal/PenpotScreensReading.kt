package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** All that the screens file has: the [screens], and what they use of the [mains]. */
internal fun PenpotScreensExtractor.whole(
    screens: List<JsonObject>,
    ignored: List<JsonObject>,
    images: Map<String, JsonElement>,
    mains: Map<String, List<JsonObject>>,
): String {
    val sorted: List<JsonObject> =
        screens.sortedWith(
            compareBy(
                { it.string("screen") },
                { it.string("width") },
                { it.string("file") },
            )
        )
    val notices: Set<String> =
        mains
            .filterValues { variants ->
                variants.any {
                    PenpotUnderConstruction.isNotice(it.child("copy")?.string("annotation"))
                }
            }
            .keys
            .toSortedSet()
    // The variants of the components that the screens use, so a parameter that the variant of
    // a copy doesn't draw, as the icon of a button with a logo, has the one of another variant
    // The notice of the screens under construction is in none of them yet
    val hasUnfinished: Boolean = sorted.any {
        PenpotUnderConstruction.isMarked(it.strings("marks"))
    }
    val used: Set<String> =
        sorted.flatMap { PenpotUnderConstruction.usedComponents(it) }.toSet() +
            if (hasUnfinished) notices else emptySet()
    return print(
        JsonObject(
            buildMap {
                put("screens", JsonArray(sorted))
                put(
                    "components",
                    JsonObject(
                        mains
                            .filterKeys { it in used }
                            .mapValues { (_, variants) ->
                                JsonArray(variants.map { outline(it, isRoot = true) })
                            }
                    ),
                )
                put("images", JsonObject(images))
                if (notices.isNotEmpty()) {
                    put(
                        PenpotUnderConstruction.NoticesKey,
                        JsonArray(notices.map(::JsonPrimitive)),
                    )
                }
                if (ignored.isNotEmpty()) {
                    put(
                        IgnoredKey,
                        JsonArray(
                            ignored.sortedWith(
                                compareBy(
                                    { it.string("file") },
                                    { it.string("page") },
                                    { it.string("board") },
                                )
                            )
                        ),
                    )
                }
            }
        )
    )
}

/** A [layer] of a main with what a copy can change of the ones inside it. */
internal fun PenpotScreensExtractor.outline(layer: JsonObject, isRoot: Boolean): JsonObject =
    JsonObject(
        layer
            .filterKeys {
                if (isRoot) it !in setOf("image", PenpotTextLines.Key) else it in OutlineKeys
            }
            .mapValues { (key, value) ->
                if (key != "children") value
                else JsonArray((value as JsonArray).map { outline(it as JsonObject, false) })
            }
    )

/**
 * If a [board] of a page without the suffix of a width could be a screen that lacks it: a frame
 * that isn't a component of the file nor a copy of one, and that isn't empty.
 */
internal fun PenpotScreensExtractor.isIgnored(board: JsonObject): Boolean =
    board.string("type") == "frame" &&
        board.string("componentId") == null &&
        board.flag("isVariantContainer") != true &&
        board.flag("hidden") != true &&
        board.strings("shapes").isNotEmpty()

/**
 * The prototype interactions of the layers of a [board], by layer id: where a click on it goes, as
 * `{"action": "navigate", "screen": "Home", "width": "wide"}` or `{"action": "back"}`. The ones of
 * a hotspot are of the top layer under its center, the layer that it covers.
 */
internal fun PenpotScreensExtractor.interactions(
    objects: JsonObject,
    board: JsonObject,
): Map<String, List<JsonObject>> {
    val found: MutableMap<String, MutableList<JsonObject>> = mutableMapOf()
    fun visit(shape: JsonObject) {
        val id: String = shape.string("id") ?: return
        // The other layers have the links of their names once their mains are known
        val written: List<String> =
            if (shape.isHotspot()) PenpotLinkMarks(shape.string("name").orEmpty()).marks
            else emptyList()
        val values: List<JsonObject> =
            shape.objects("interactions").map { interaction(objects, it) } +
                written.map(PenpotScreenLinks::interaction)
        if (values.isNotEmpty()) {
            val target: String? =
                if (shape.isHotspot()) {
                    val x: Double = (shape.double("x") ?: 0.0) + (shape.double("width") ?: 0.0) / 2
                    val y: Double = (shape.double("y") ?: 0.0) + (shape.double("height") ?: 0.0) / 2
                    topLayerAt(objects, board, x, y)?.string("id")
                } else id
            if (target != null) found.getOrPut(target, ::mutableListOf) += values
        }
        shape.strings("shapes").forEach { child ->
            (objects[child] as? JsonObject)?.let(::visit)
        }
    }
    visit(board)
    return found
}

internal fun PenpotScreensExtractor.interaction(
    objects: JsonObject,
    interaction: JsonObject,
): JsonObject {
    val action: String = interaction.string("actionType").orEmpty()
    val event: String = interaction.string("eventType").orEmpty()
    val out: MutableMap<String, JsonElement> = mutableMapOf()
    out["action"] = JsonPrimitive(if (action == "prev-screen") "back" else action)
    if (event != "click") out["event"] = JsonPrimitive(event)
    // A link to a screen, or to an overlay that opens over the screen
    if (action in DestinationActions) {
        val destination: String =
            interaction
                .string("destination")
                ?.let { objects[it] as? JsonObject }
                ?.string("name")
                .orEmpty()
        val match: MatchResult? = SuffixRegex.find(destination)
        out["screen"] = JsonPrimitive(destination.replace(SuffixRegex, "").trim())
        match?.let { out["width"] = JsonPrimitive(it.groupValues[1]) }
    }
    return JsonObject(out)
}

/** The top visible layer of [shape] at x, y, out of the hotspots, or [shape] itself. */
internal fun PenpotScreensExtractor.topLayerAt(
    objects: JsonObject,
    shape: JsonObject,
    x: Double,
    y: Double,
): JsonObject? {
    fun JsonObject.contains(): Boolean {
        val left: Double = double("x") ?: return false
        val top: Double = double("y") ?: return false
        return x >= left &&
            y >= top &&
            x <= left + (double("width") ?: 0.0) &&
            y <= top + (double("height") ?: 0.0)
    }
    if (!shape.contains()) return null
    // Penpot lists the layers from the bottom one to the top one. The layers with an absolute
    // position are pinned over the others in the screens, so they are on top
    val layers: List<JsonObject> =
        shape.strings("shapes").reversed().mapNotNull { objects[it] as? JsonObject }
    val (pinned: List<JsonObject>, placed: List<JsonObject>) =
        layers.partition { it.flag("layoutItemAbsolute") == true }
    for (layer: JsonObject in pinned + placed) {
        if (layer.flag("hidden") == true || layer.isHotspot()) continue
        topLayerAt(objects, layer, x, y)?.let {
            return it
        }
    }
    return shape
}

/** The photos of the layers of [element], as `{"id": …, "name": …, "mtype": …}`. */
internal fun PenpotScreensExtractor.usedImages(element: JsonElement): List<JsonObject> =
    when (element) {
        is JsonObject ->
            listOfNotNull(element.child("image")) + element.values.flatMap(::usedImages)
        is JsonArray -> element.flatMap(::usedImages)
        else -> emptyList()
    }

/**
 * The Penpot id of each board of the screens of [file], by its screen and its width. The screen of
 * an overlay is `Share (overlay)`, as its tests have it, for its `(dialog)` and its `(sheet)`.
 */
internal fun PenpotScreensExtractor.boardIds(file: JsonObject): Map<Pair<String, String>, String> =
    data(file)
        .child("pagesIndex")
        .orEmpty()
        .values
        .mapNotNull { (it as? JsonObject)?.child("objects") }
        .flatMap { objects ->
            objects.child(RootId)?.strings("shapes").orEmpty().mapNotNull { id ->
                val name: String = objects.child(id)?.string("name").orEmpty()
                SuffixRegex.find(name)?.let { suffix ->
                    (PenpotOverlayKind.screen(name.replace(SuffixRegex, "").trim()) to
                        suffix.groupValues[1]) to id
                }
            }
        }
        .toMap()

/** The Penpot id of the main of each variant of the components of [file], by its values. */
internal fun PenpotScreensExtractor.mainIds(
    file: JsonObject
): Map<Pair<String, Map<String, String>>, String> =
    components(data(file))
        .values
        .mapNotNull { component ->
            val id: String = component.string("mainInstanceId") ?: return@mapNotNull null
            val properties: Map<String, String> =
                component.objects("variantProperties").associate {
                    it.string("name").orEmpty() to it.string("value").orEmpty()
                }
            (fullName(component) to properties) to id
        }
        .toMap()

internal fun PenpotScreensExtractor.fullName(component: JsonObject): String {
    val path: String = component.string("path").orEmpty().trim()
    val name: String = component.string("name").orEmpty().trim()
    return if (path.isEmpty()) name else "$path / $name"
}

internal fun PenpotScreensExtractor.data(file: JsonObject): JsonObject = file["data"] as JsonObject

/** The components of a file by id, without the deleted ones. */
internal fun PenpotScreensExtractor.components(data: JsonObject): Map<String, JsonObject> =
    (data["components"] as? JsonObject)
        .orEmpty()
        .mapValues { it.value as JsonObject }
        .filterValues { it.flag("deleted") != true }

/** The layers of a [board] with values without a token. */
internal fun PenpotScreensExtractor.rawValues(
    board: JsonObject,
    objects: JsonObject,
    extractor: PenpotScreenShapeExtractor,
): JsonArray? {
    fun isIn(id: String, group: String): Boolean =
        extractor.drawings.of(extractor.components[id]?.string("path").orEmpty()) == group
    return PenpotRawValues.of(
        root = board,
        objects = objects,
        mains = extractor.libraryObjects,
        isIcon = { isIn(it, PenpotComponents.DefaultIconsGroup) },
        isImage = { isIn(it, PenpotComponents.DefaultImagesGroup) },
        scrolls = {
            PenpotMarks(extractor.components[it]?.string("annotation")).scroll != null
        },
    )
}

internal fun PenpotScreensExtractor.objects(data: JsonObject): Map<String, JsonObject> =
    (data["pagesIndex"] as? JsonObject)
        .orEmpty()
        .values
        .flatMap { page ->
            ((page as JsonObject)["objects"] as? JsonObject).orEmpty().entries.map {
                it.key to (it.value as JsonObject)
            }
        }
        .toMap()

internal fun PenpotScreensExtractor.print(element: JsonElement): String =
    Printer.encodeToString(JsonElement.serializer(), element.sorted()) + "\n"
