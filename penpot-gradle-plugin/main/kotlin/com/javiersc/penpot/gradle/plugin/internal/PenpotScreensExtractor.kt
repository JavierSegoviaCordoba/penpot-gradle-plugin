package com.javiersc.penpot.gradle.plugin.internal

import kotlin.io.encoding.Base64
import kotlin.math.round
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Keeps from the Penpot files of the screens, as `get-file` answers them in JSON, the boards named
 * with the suffix `[narrow]` or `[wide]` and only what the screen generator reads. The copies of
 * the components of the library (the design system) say which component and variant they are, the
 * names that their layers have in the component (Penpot keeps them by `shapeRef`), their texts and
 * which layers they hide. Prototype hotspots (`hotspot…`) and hidden layers of the screens are
 * dropped. The boards marked with `@under-construction` are whole, as the design has them: what
 * they draw is of the generation, see [PenpotUnderConstruction].
 */
internal object PenpotScreensExtractor {

    /** The key of the screens file with the boards without the suffix of a width. */
    const val IgnoredKey: String = "ignored"

    /** The key of a board with the width of the ones of its file, if it isn't its own. */
    const val FileWidthKey: String = "fileWidth"

    /** The key of a layer of a copy with the styles that it changes, by their Penpot group. */
    const val ChangedKey: String = "changed"

    /** The style groups that a copy has in its place, out of its component. */
    private val PlaceGroups: Set<String> =
        setOf(
            PenpotComponents.SizeGroup,
            PenpotLayerEffects.OpacityGroup,
            PenpotLayerEffects.BlurGroup,
        )

    /**
     * The key of a text of a copy that changes its style and keeps the typography token and the
     * alignment of its component: what it changes, as its size, isn't in the token.
     */
    const val SameTypographyKey: String = "sameTypography"

    /** The key of a layer of a copy that changes its size with the one of its component. */
    const val MainSizeKey: String = "mainSize"

    /**
     * The key of a layer of a copy with a style that isn't the one of its component although the
     * copy doesn't change it: the component changed, and the file didn't take it.
     */
    const val OutdatedKey: String = "outdated"

    private const val SwapSlot: String = "swap-slot-"

    /** What `touched` says of a layer renamed in a copy, whose name is its own. */
    private const val NameGroup: String = "name-group"

    /** The most copies inside copies whose layers are followed to the layer that they copy. */
    private const val MaxNesting: Int = 16

    const val RootId: String = "00000000-0000-0000-0000-000000000000"

    /** The width of a board at the end of its name, and the marks after it. */
    val SuffixRegex: Regex = Regex("""\s*\[(narrow|wide)]\s*(@.*)?$""")

    /** The layers inside a copy whose size isn't of the screen. */
    private val SizedByComponent: Set<String> = setOf("text", "path", "bool", "group", "svg-raw")

    /** The actions of the prototype that go to a board: a screen, or an overlay over it. */
    private val DestinationActions: Set<String> =
        setOf("navigate", "open-overlay", "toggle-overlay")

    private val ScreenKeys: List<String> =
        listOf(
            "layout",
            "layoutFlexDir",
            "layoutGap",
            "layoutPadding",
            "layoutJustifyContent",
            "layoutAlignItems",
            "layoutWrapType",
            "layoutItemHSizing",
            "layoutItemVSizing",
            "layoutItemMargin",
            "layoutItemAlignSelf",
            "layoutItemMinW",
            "layoutItemMaxW",
            "layoutItemMinH",
            "layoutItemMaxH",
            "growType",
            "appliedTokens",
            "constraintsH",
            "constraintsV",
            "r1",
            "r2",
            "r3",
            "r4",
        )

    /** A Penpot file with screens. */
    class Source(
        /** The file, as `get-file` answers it. */
        val file: JsonObject,
        /** The app that it is of, if it has one, as `shop`. */
        val app: String? = null,
        /** The only width of its boards, or null if it can have both. */
        val width: String? = null,
    ) {
        constructor(
            json: String,
            app: String? = null,
            width: String? = null,
        ) : this(Json.parseToJsonElement(json).asObject("the Penpot file"), app, width)
    }

    /**
     * The screens of [screenFiles], whose components are the ones of [libraryFile]. The photos of
     * their copies, as the logo of a company, are kept with the bytes that [image] gives for their
     * Penpot media id, as the samples of the screens.
     */
    fun extract(
        screenFiles: List<Source>,
        libraryFile: String,
        drawings: PenpotDrawingGroups = PenpotDrawingGroups(),
        image: (id: String) -> ByteArray,
    ): String =
        extract(
            screenFiles,
            Json.parseToJsonElement(libraryFile).asObject("the Penpot file"),
            drawings,
            image,
        )

    /** The same, of a [libraryFile] that is already read. */
    fun extract(
        screenFiles: List<Source>,
        libraryFile: JsonObject,
        drawings: PenpotDrawingGroups = PenpotDrawingGroups(),
        image: (id: String) -> ByteArray,
    ): String {
        val library: JsonObject = data(libraryFile)
        val components: Map<String, JsonObject> = components(library)
        val libraryObjects: Map<String, JsonObject> = objects(library)

        val screens: MutableList<JsonObject> = mutableListOf()
        val ignored: MutableList<JsonObject> = mutableListOf()
        for (file: Source in screenFiles) {
            val root: JsonObject = file.file
            val data: JsonObject = root["data"] as JsonObject
            val fileName: String = root.string("name").orEmpty()
            val localComponents: Map<String, JsonObject> =
                (data["components"] as? JsonObject).orEmpty().mapValues { it.value as JsonObject }
            val extractor =
                Extractor(
                    components = components + localComponents,
                    libraryObjects = libraryObjects + objects(data),
                    drawings = drawings,
                )
            for (page: JsonElement in (data["pagesIndex"] as JsonObject).values) {
                val objects: JsonObject = (page as JsonObject)["objects"] as JsonObject
                val pageRoot: JsonObject = objects[RootId] as? JsonObject ?: continue
                for (id: String in pageRoot.strings("shapes")) {
                    val board: JsonObject = objects[id] as? JsonObject ?: continue
                    val name: String = board.string("name").orEmpty()
                    val match: MatchResult? = SuffixRegex.find(name)
                    if (match == null) {
                        if (isIgnored(board)) {
                            ignored +=
                                JsonObject(
                                    buildMap {
                                        file.app?.let {
                                            put(PenpotScreenFiles.AppKey, JsonPrimitive(it))
                                        }
                                        put("file", JsonPrimitive(fileName))
                                        put("page", JsonPrimitive(page.string("name").orEmpty()))
                                        put("board", JsonPrimitive(name.trim()))
                                    }
                                )
                        }
                        continue
                    }
                    extractor.interactions = interactions(objects, board)
                    // The board of a screen that isn't finished says it after its width, as
                    // `Home [wide] @under-construction`, which isn't its name
                    val marks: List<String> = PenpotCopyMarks(match.groupValues[2]).marks
                    val drawn: JsonObject = extractor.screen(objects, board, isRoot = true)!!
                    val screenRoot: JsonObject =
                        if (marks.isEmpty()) drawn
                        else {
                            val ownName: String = name.removeSuffix(match.groupValues[2]).trim()
                            JsonObject(drawn + ("name" to JsonPrimitive(ownName)))
                        }
                    screens +=
                        JsonObject(
                            buildMap {
                                file.app?.let { put(PenpotScreenFiles.AppKey, JsonPrimitive(it)) }
                                put("file", JsonPrimitive(fileName))
                                // A board in the file of the ones of the other width
                                if (file.width != null && file.width != match.groupValues[1]) {
                                    put(FileWidthKey, JsonPrimitive(file.width))
                                }
                                put("screen", JsonPrimitive(name.replace(SuffixRegex, "").trim()))
                                put("width", JsonPrimitive(match.groupValues[1]))
                                if (marks.isNotEmpty()) {
                                    put("marks", JsonArray(marks.map(::JsonPrimitive)))
                                }
                                put("root", screenRoot)
                                rawValues(board, objects, extractor)?.let {
                                    put(PenpotRawValues.Key, it)
                                }
                            }
                        )
                }
            }
        }
        val images: Map<String, JsonElement> =
            screens
                .flatMap { usedImages(it) }
                .distinctBy { it.string("id") }
                .associate { photo ->
                    val id: String = photo.string("id").orEmpty()
                    id to photo(photo, image(id))
                }
        return whole(
            screens = screens,
            ignored = ignored,
            images = images,
            mains = mains(components, libraryObjects, drawings),
        )
    }

    /** A [photo] of a board with its [bytes], as the screens have it. */
    fun photo(photo: JsonObject, bytes: ByteArray): JsonObject =
        JsonObject(
            mapOf(
                "name" to JsonPrimitive(photo.string("name").orEmpty()),
                "mtype" to JsonPrimitive(photo.string("mtype").orEmpty()),
                "data" to JsonPrimitive(Base64.encode(bytes)),
            )
        )

    /**
     * The mains of the components of a Penpot [file], by name, as a copy of each one in a screen
     * that changes nothing.
     */
    fun mains(
        file: JsonObject,
        drawings: PenpotDrawingGroups = PenpotDrawingGroups(),
    ): JsonObject {
        val library: JsonObject = data(file)
        val mains: Map<String, List<JsonObject>> =
            mains(components(library), objects(library), drawings)
        return JsonObject(mains.mapValues { JsonArray(it.value) }).sorted() as JsonObject
    }

    private fun mains(
        components: Map<String, JsonObject>,
        libraryObjects: Map<String, JsonObject>,
        drawings: PenpotDrawingGroups,
    ): Map<String, List<JsonObject>> {
        val extractor = Extractor(components, libraryObjects, drawings, resolvesNames = false)
        val all = JsonObject(libraryObjects)
        return components.values.groupBy(::fullName).mapValues { (_, variants) ->
            variants
                .mapNotNull { component ->
                    component.string("mainInstanceId")?.let(libraryObjects::get)?.let {
                        extractor.copy(all, it, isRoot = true)
                    }
                }
                .sortedBy(PenpotUnderConstruction::properties)
        }
    }

    /** All that the screens file has: the [screens], and what they use of the [mains]. */
    fun whole(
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
    private fun outline(layer: JsonObject, isRoot: Boolean): JsonObject =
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

    private val OutlineKeys: Set<String> =
        setOf(
            "name",
            // What a copy changes is told apart from what it only repeats, as the color of its
            // month
            "appliedTokens",
            PenpotLayerStyles.StrokeKindKey,
            "marks",
            PenpotStringRules.MainMarksKey,
            "type",
            "hidden",
            "copy",
            "text",
            "textAlign",
            "children",
            // Where it is in its board, and where it puts its own layers
            "absolute",
            "width",
            "height",
            "layout",
            "layoutFlexDir",
            "layoutPadding",
            "layoutJustifyContent",
            "layoutAlignItems",
            "layoutItemHSizing",
            "layoutItemVSizing",
            "layoutItemMargin",
            "layoutItemAlignSelf",
        )

    /**
     * If a [board] of a page without the suffix of a width could be a screen that lacks it: a frame
     * that isn't a component of the file nor a copy of one, and that isn't empty.
     */
    private fun isIgnored(board: JsonObject): Boolean =
        board.string("type") == "frame" &&
            board.string("componentId") == null &&
            board.flag("isVariantContainer") != true &&
            board.flag("hidden") != true &&
            board.strings("shapes").isNotEmpty()

    /**
     * The prototype interactions of the layers of a [board], by layer id: where a click on it goes,
     * as `{"action": "navigate", "screen": "Home", "width": "wide"}` or `{"action": "back"}`. The
     * ones of a hotspot are of the top layer under its center, the layer that it covers.
     */
    private fun interactions(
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
                        val x: Double =
                            (shape.double("x") ?: 0.0) + (shape.double("width") ?: 0.0) / 2
                        val y: Double =
                            (shape.double("y") ?: 0.0) + (shape.double("height") ?: 0.0) / 2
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

    private fun interaction(objects: JsonObject, interaction: JsonObject): JsonObject {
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
    private fun topLayerAt(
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

    private fun JsonObject.isHotspot(): Boolean =
        string("name").orEmpty().startsWith("hotspot", ignoreCase = true)

    /** The photos of the layers of [element], as `{"id": …, "name": …, "mtype": …}`. */
    fun usedImages(element: JsonElement): List<JsonObject> =
        when (element) {
            is JsonObject ->
                listOfNotNull(element.child("image")) + element.values.flatMap(::usedImages)
            is JsonArray -> element.flatMap(::usedImages)
            else -> emptyList()
        }

    /**
     * The Penpot id of each board of the screens of [file], by its screen and its width. The screen
     * of an overlay is `Share (overlay)`, as its tests have it, for its `(dialog)` and its
     * `(sheet)`.
     */
    fun boardIds(file: JsonObject): Map<Pair<String, String>, String> =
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
    fun mainIds(file: JsonObject): Map<Pair<String, Map<String, String>>, String> =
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

    private fun fullName(component: JsonObject): String {
        val path: String = component.string("path").orEmpty().trim()
        val name: String = component.string("name").orEmpty().trim()
        return if (path.isEmpty()) name else "$path / $name"
    }

    private fun data(file: JsonObject): JsonObject = file["data"] as JsonObject

    /** The components of a file by id, without the deleted ones. */
    private fun components(data: JsonObject): Map<String, JsonObject> =
        (data["components"] as? JsonObject)
            .orEmpty()
            .mapValues { it.value as JsonObject }
            .filterValues { it.flag("deleted") != true }

    /** The layers of a [board] with values without a token. */
    private fun rawValues(
        board: JsonObject,
        objects: JsonObject,
        extractor: Extractor,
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

    /** The text of a Penpot text, with its paragraphs in lines. */
    fun text(content: JsonObject): String {
        fun leaves(node: JsonObject): String =
            node.string("text") ?: node.objects("children").joinToString("", transform = ::leaves)
        fun paragraphs(node: JsonObject): List<JsonObject> =
            if (node.string("type") == "paragraph") listOf(node)
            else node.objects("children").flatMap(::paragraphs)
        return paragraphs(content).joinToString("\n", transform = ::leaves)
    }

    private fun objects(data: JsonObject): Map<String, JsonObject> =
        (data["pagesIndex"] as? JsonObject)
            .orEmpty()
            .values
            .flatMap { page ->
                ((page as JsonObject)["objects"] as? JsonObject).orEmpty().entries.map {
                    it.key to (it.value as JsonObject)
                }
            }
            .toMap()

    private class Extractor(
        val components: Map<String, JsonObject>,
        /** The shapes of the library and of the file, by id, to find the main of a layer. */
        val libraryObjects: Map<String, JsonObject>,
        val drawings: PenpotDrawingGroups,
        /** The layers of a copy take the names of their mains; the ones of a main keep theirs. */
        val resolvesNames: Boolean = true,
    ) {

        /** The interactions of the layers of the board that it extracts, by layer id. */
        var interactions: Map<String, List<JsonObject>> = emptyMap()

        /** The links of the prototype of a layer, and the ones of the [marks] in its name. */
        private fun interactions(
            shape: JsonObject,
            marks: List<String>,
            out: MutableMap<String, JsonElement>,
        ) {
            val links: List<JsonObject> =
                shape.string("id")?.let(interactions::get).orEmpty() +
                    if (resolvesNames) marks.map(PenpotScreenLinks::interaction) else emptyList()
            // Nobody clicks a layer that isn't drawn
            val key: String =
                if (shape.flag("hidden") == true) PenpotScreenNotes.HiddenLinksKey
                else "interactions"
            if (links.isNotEmpty()) out[key] = JsonArray(links)
        }

        /** A layer of a screen, out of the copies. */
        fun screen(objects: JsonObject, shape: JsonObject, isRoot: Boolean = false): JsonObject? {
            if (!isRoot && shape.flag("hidden") == true) return null
            val fullName: String = shape.string("name").orEmpty()
            if (fullName.startsWith("hotspot", ignoreCase = true)) return null
            if (shape.string("componentId") != null) return copy(objects, shape, isRoot = true)
            val out: MutableMap<String, JsonElement> = mutableMapOf()
            // A click goes to a screen, and not to the marks of the board of a screen
            val links: PenpotLinkMarks? = if (isRoot) null else PenpotLinkMarks(fullName)
            val name: String = links?.name ?: fullName
            // A board says what only it does with marks in its name, as `filters @scroll:
            // horizontal`, which aren't its name, and a text the most lines that it takes, as
            // `title @lines: 2`. The board of the screen keeps its suffix
            val board: PenpotCopyMarks? =
                if (!isRoot && shape.string("type") == "frame") PenpotCopyMarks(name) else null
            val written: PenpotTextMarks? =
                if (shape.string("type") == "text") PenpotTextMarks(name) else null
            out["name"] = JsonPrimitive(board?.name ?: written?.name ?: name)
            val marks: List<String> = board?.marks ?: written?.marks.orEmpty()
            if (marks.isNotEmpty()) out["marks"] = JsonArray(marks.map(::JsonPrimitive))
            out["type"] = JsonPrimitive(shape.string("type").orEmpty())
            layout(shape, out)
            shadows(objects, shape, out)
            out += PenpotLayerEffects.of(shape, main = null)
            interactions(shape, links?.marks.orEmpty(), out)
            (shape["content"] as? JsonObject)?.let { content ->
                out["text"] = JsonPrimitive(text(content))
                PenpotStrongWords.of(content)
                    .ifEmpty { null }
                    ?.let { words ->
                        out[PenpotStrongWords.Key] = JsonArray(words.map(::JsonPrimitive))
                    }
                lines(shape, out)
                textAlign(content)?.let { out["textAlign"] = JsonPrimitive(it) }
            }
            val children: List<JsonObject> =
                shape.strings("shapes").reversed().mapNotNull { id ->
                    (objects[id] as? JsonObject)?.let { child ->
                        screen(objects, child)?.let { offsets(it, child, shape) }
                    }
                }
            if (children.isNotEmpty()) out["children"] = JsonArray(children)
            val hidden: List<String> =
                shape
                    .strings("shapes")
                    .mapNotNull { (objects[it] as? JsonObject) }
                    .filter { it.flag("hidden") == true }
                    .map { it.string("name").orEmpty().trim() }
            if (hidden.isNotEmpty()) {
                out[PenpotScreenNotes.HiddenLayersKey] =
                    JsonArray(hidden.reversed().map(::JsonPrimitive))
            }
            return JsonObject(out)
        }

        /**
         * A layer with an absolute position, or in a board without a flex layout, with its
         * distances to the sides of its [parent], as `{"top": 0, "left": 0, "bottom": 763, "right":
         * 0}`, which say where it is pinned.
         */
        private fun offsets(layer: JsonObject, shape: JsonObject, parent: JsonObject): JsonObject {
            val free: Boolean = parent.string("type") == "frame" && parent.string("layout") == null
            if (layer.flag("absolute") != true && !free) return layer
            val x: Double = shape.double("x") ?: return layer
            val y: Double = shape.double("y") ?: return layer
            val parentX: Double = parent.double("x") ?: return layer
            val parentY: Double = parent.double("y") ?: return layer
            val width: Double = shape.double("width") ?: 0.0
            val height: Double = shape.double("height") ?: 0.0
            val offsets =
                JsonObject(
                    mapOf(
                        "top" to JsonPrimitive(y - parentY),
                        "left" to JsonPrimitive(x - parentX),
                        "bottom" to
                            JsonPrimitive(
                                (parentY + (parent.double("height") ?: 0.0)) - (y + height)
                            ),
                        "right" to
                            JsonPrimitive(
                                (parentX + (parent.double("width") ?: 0.0)) - (x + width)
                            ),
                    )
                )
            return JsonObject(layer + ("offsets" to offsets))
        }

        /**
         * A copy of a component: which one it is, and its layers by the name that they have in the
         * component, with their texts and if they are hidden. A layer whose main isn't in the
         * library, as in a copy that didn't take the last changes of the library, keeps its own
         * name and says it with `unresolved`.
         *
         * The names of the layers of a main are its own ones, but not the ones inside a copy that
         * it has, [isInCopy], which are of the component of that copy: an icon swapped there is
         * still its `icon`, and not the `Icons / icon` that Penpot names it.
         */
        fun copy(
            objects: JsonObject,
            shape: JsonObject,
            isRoot: Boolean,
            isInCopy: Boolean = false,
        ): JsonObject? {
            val ownLinks = PenpotLinkMarks(shape.string("name").orEmpty())
            val ownName: String = ownLinks.name
            if (ownName.startsWith("hotspot", ignoreCase = true)) return null
            val out: MutableMap<String, JsonElement> = mutableMapOf()
            val main: JsonObject? = shape.string("shapeRef")?.let(libraryObjects::get)
            // A copy swapped for another component, as an icon for another one, keeps its place,
            // its slot, in the main: its `shapeRef` is the main of the new component
            val ownSlot: JsonObject? = swapSlot(shape)
            val slot: JsonObject? = ownSlot ?: main?.let(::inheritedSlot)
            val mainLinks: PenpotLinkMarks? =
                if (isRoot || !resolvesNames && !isInCopy) null
                else (slot ?: main)?.string("name")?.let(::PenpotLinkMarks)
            val written: String = mainLinks?.name ?: ownName
            // A copy says what only it is with marks in its name, which aren't its name: a copy of
            // a screen in its own name, a copy inside a component in the one of its main
            val copyMarks: PenpotCopyMarks? =
                if (shape.string("componentId") != null) PenpotCopyMarks(written) else null
            // A layer inside a main that isn't a copy has its marks in its name too, as `minus
            // @clickable` or `title @lines: 2`, which its component does: the screen reads its
            // name without them
            val layerName: String? =
                when {
                    copyMarks != null -> null
                    shape.string("type") == "text" -> PenpotTextMarks(written).name
                    else -> PenpotCopyMarks(written).name
                }
            val name: String = copyMarks?.name ?: layerName ?: written
            out["name"] = JsonPrimitive(name)
            copyMarks?.marks?.takeIf(List<String>::isNotEmpty)?.let { marks ->
                out["marks"] = JsonArray(marks.map(::JsonPrimitive))
            }
            if (shape.string("type") == "text") stringMarks(shape, written, out)
            if (!isRoot && written != ownName) out["layerName"] = JsonPrimitive(ownName)
            if (resolvesNames && !isRoot && main == null) out["unresolved"] = JsonPrimitive(true)
            // A copy swapped for another component, or for another variant of it, has the style of
            // the new one and the size of its slot. One swapped in the main that it copies has the
            // size that it has there
            val styled: JsonObject? = main ?: slot
            if (resolvesNames && styled != null) {
                // A copy of a screen has the size of its place, and draws its own effects in it
                val changed: List<String> =
                    PenpotComponents.changedStyles(shape, styled, ownSlot ?: styled).filterNot {
                        isRoot && it in PlaceGroups ||
                            it != PenpotComponents.SizeGroup &&
                                slot != null &&
                                isOfSlot(it, shape, slot)
                    }
                val touched: List<String> = shape.strings("touched")
                // Penpot marks a layer swapped for another component as swapped, and not its size,
                // which is the one of the new component
                val isSwapped: Boolean = touched.any { it.startsWith(SwapSlot) }
                val (own: List<String>, outdated: List<String>) =
                    changed.partition { group ->
                        isSwapped && group == PenpotComponents.SizeGroup ||
                            touched.any { it in touchedGroups(group) }
                    }
                if (own.isNotEmpty()) out[ChangedKey] = JsonArray(own.map(::JsonPrimitive))
                if (PenpotComponents.TextStyleGroup in own) {
                    fun JsonObject.typography(): String? =
                        child("appliedTokens")?.string("typography")
                    fun JsonObject.align(): String =
                        (this["content"] as? JsonObject)?.let(::textAlign) ?: "left"
                    // The style that a copy gives to a text has its alignment too
                    val isRealigned: Boolean = shape.align() != styled.align()
                    if (isRealigned || shape.align() != "left") {
                        out["textAlign"] = JsonPrimitive(shape.align())
                    }
                    if (!isRealigned && shape.typography() == styled.typography()) {
                        out[SameTypographyKey] = JsonPrimitive(true)
                    }
                }
                if (PenpotComponents.SizeGroup in own) {
                    out[MainSizeKey] = PenpotComponents.mainSize(shape, ownSlot ?: styled)
                }
                if (outdated.isNotEmpty()) out[OutdatedKey] = JsonPrimitive(true)
            }
            out["type"] = JsonPrimitive(shape.string("type").orEmpty())
            if (shape.flag("hidden") == true) out["hidden"] = JsonPrimitive(true)
            // The layers inside a copy too, as the items of a list that the screen draws
            layout(shape, out)
            if (isRoot) shadows(objects, shape, out)
            else if (PenpotPictureGlow.isMarked(shape.string("name"))) {
                if (JsonObject(out).strings(ChangedKey).any { it == PenpotLayerStyle.Glow.group }) {
                    out[PenpotPictureGlow.ShadowsKey] = PenpotPictureGlow.dropShadows(shape)
                }
                // The app takes it from the picture, and only the comparisons with Penpot need it
                PenpotPictureGlow.dropShadows(shape).firstOrNull()?.let { shadow ->
                    (shadow as? JsonObject)?.get("color")?.let {
                        out[PenpotPictureGlow.DesignColorKey] = it
                    }
                }
            }
            // The effects of a layer inside a copy are drawn by its component
            if (isRoot && resolvesNames && main != null) out += PenpotLayerEffects.of(shape, main)
            // The size of a text or a drawing inside a copy follows from its component, and it
            // changes with each text, so it is only kept if the copy changes it
            if (!isRoot && MainSizeKey !in out && shape.string("type") in SizedByComponent) {
                out -= setOf("width", "height")
            }
            // A layer has the links of its main, until the copy gives it another name
            val links: List<String> =
                ownLinks.marks
                    .ifEmpty {
                        mainLinks?.marks.orEmpty().takeIf { NameGroup !in shape.strings("touched") }
                    }
                    .orEmpty()
            interactions(shape, links, out)
            shape.string("componentId")?.let { id -> component(id)?.let { out["copy"] = it } }
            (shape["content"] as? JsonObject)?.let { content ->
                out["text"] = JsonPrimitive(text(content))
                PenpotStrongWords.of(content)
                    .ifEmpty { null }
                    ?.let { words ->
                        out[PenpotStrongWords.Key] = JsonArray(words.map(::JsonPrimitive))
                    }
                // With a style of its own, as the one of an item of a list, it keeps its alignment
                if ("textAlign" !in out) {
                    textAlign(content)?.let { out["textAlign"] = JsonPrimitive(it) }
                }
            }
            // Its component draws the lines that its copies need: see [PenpotWrappedText]
            lines(shape, out)
            // The photo of a copy in a screen, as the logo of a company, is a sample of its data
            image(shape)?.let { out["image"] = it }
            val layers: List<JsonObject> =
                shape.strings("shapes").reversed().mapNotNull { id ->
                    (objects[id] as? JsonObject)?.let {
                        copy(
                            objects,
                            it,
                            isRoot = false,
                            isInCopy = isInCopy || !isRoot && shape.string("componentId") != null,
                        )
                    }
                }
            val children: List<JsonObject> =
                if (shape.flag("hidden") == true) layers.map(::withoutLinks) else layers
            if (children.isNotEmpty()) out["children"] = JsonArray(children)
            return JsonObject(out)
        }

        /** A [layer] of a hidden one, whose clicks nobody makes. */
        private fun withoutLinks(layer: JsonObject): JsonObject {
            val children: List<JsonObject> = layer.objects("children").map(::withoutLinks)
            return JsonObject(
                layer.mapKeys { (key, _) ->
                    if (key == "interactions") PenpotScreenNotes.HiddenLinksKey else key
                } + if (children.isEmpty()) emptyMap() else mapOf("children" to JsonArray(children))
            )
        }

        /**
         * What a text of a copy says that it is, data or a string, with marks in its name, as
         * `title @data`: the ones of the name that the copy gives it, in `marks`, and the ones of
         * its name in its main, [written], in `mainMarks`.
         */
        private fun stringMarks(
            shape: JsonObject,
            written: String,
            out: MutableMap<String, JsonElement>,
        ) {
            val isRenamed: Boolean = resolvesNames && NameGroup in shape.strings("touched")
            val own: List<String> =
                if (isRenamed)
                    PenpotTextMarks(PenpotLinkMarks(shape.string("name").orEmpty()).name)
                        .stringMarks
                else emptyList()
            val main: List<String> = PenpotTextMarks(written).stringMarks
            if (own.isNotEmpty()) out["marks"] = JsonArray(own.map(::JsonPrimitive))
            if (main.isNotEmpty()) {
                out[PenpotStringRules.MainMarksKey] = JsonArray(main.map(::JsonPrimitive))
            }
        }

        /** What Penpot marks as touched in a layer of a copy whose style [group] is changed. */
        private fun touchedGroups(group: String): Set<String> =
            when (group) {
                PenpotComponents.SizeGroup -> setOf("geometry-group", "layout-item")
                PenpotComponents.TextStyleGroup ->
                    setOf(group, "text-content-attribute", "content-group")
                else -> setOf(group)
            }

        /**
         * If the style [group] of the swapped copy [shape] is one that the main around it gives to
         * its [slot], as the corners of a photo, whichever the copy in it is.
         */
        private fun isOfSlot(group: String, shape: JsonObject, slot: JsonObject): Boolean =
            slot.strings("touched").any { it in touchedGroups(group) } &&
                group !in PenpotComponents.changedStyles(shape, slot)

        /** The layer of the main that a copy swapped for another component, as an icon, takes. */
        private fun swapSlot(shape: JsonObject): JsonObject? =
            shape
                .strings("touched")
                .firstOrNull { it.startsWith(SwapSlot) }
                ?.removePrefix(SwapSlot)
                ?.let(libraryObjects::get)

        /**
         * The slot of a layer swapped in a copy that is inside another component, as the icon of a
         * `nav-row` swapped in the main of an `account-nav`: a copy of that `account-nav` refers to
         * the swapped layer, whose name is the one of the new component, as `Icons / icon`, so its
         * name in `nav-row`, as `icon`, is the one of the slot. Along the layers that [main]
         * copies, until one that is renamed, whose name is its own.
         */
        private fun inheritedSlot(main: JsonObject): JsonObject? {
            var layer: JsonObject = main
            repeat(MaxNesting) {
                swapSlot(layer)?.let {
                    return it
                }
                if (NameGroup in layer.strings("touched")) return null
                layer = layer.string("shapeRef")?.let(libraryObjects::get) ?: return null
            }
            return null
        }

        /** The component, its variant, its marks and the size of its main. */
        private fun component(id: String): JsonObject? {
            val component: JsonObject = components[id] ?: return null
            val fullName: String = fullName(component)
            val group: String = drawings.of(component.string("path").orEmpty())
            val properties: Map<String, JsonElement> =
                component.objects("variantProperties").associate {
                    it.string("name").orEmpty() to JsonPrimitive(it.string("value").orEmpty())
                }
            val main: JsonObject? = component.string("mainInstanceId")?.let(libraryObjects::get)
            return JsonObject(
                buildMap {
                    put("component", JsonPrimitive(fullName))
                    put("group", JsonPrimitive(group))
                    if (properties.isNotEmpty()) put("properties", JsonObject(properties))
                    component.string("annotation")?.trim()?.takeIf(String::isNotEmpty)?.let {
                        put("annotation", JsonPrimitive(it))
                    }
                    main?.get("width")?.let { put("mainWidth", it) }
                    main?.get("height")?.let { put("mainHeight", it) }
                }
            )
        }

        /** The size, the layout and the paints of a layer, which the screen draws. */
        private fun layout(shape: JsonObject, out: MutableMap<String, JsonElement>) {
            listOf("width", "height").forEach { key ->
                shape[key]?.takeUnless { it.isNothing() }?.let { out[key] = it }
            }
            ScreenKeys.forEach { key ->
                shape[key]?.takeUnless { it.isNothing() }?.let { out[key] = it }
            }
            if (shape.flag("layoutItemAbsolute") == true) out["absolute"] = JsonPrimitive(true)
            if (shape.flag("fixedScroll") == true) out["fixedScroll"] = JsonPrimitive(true)
            // Kept only when it is on, as most boards clip their layers
            if (shape.flag("showContent") == true) out["showContent"] = JsonPrimitive(true)
            val fills: List<JsonObject> = shape.objects("fills")
            if (fills.isNotEmpty()) out["fills"] = JsonPrimitive(fills.size)
            if (shape.child("appliedTokens")?.string("fill") == null) {
                fills.singleOrNull()?.string("fillColor")?.let {
                    out[PenpotLayerStyles.FillColorKey] = JsonPrimitive(it)
                }
            }
            val strokes: List<JsonObject> = shape.objects("strokes")
            if (strokes.isNotEmpty()) out["strokes"] = JsonPrimitive(strokes.size)
            strokes.singleOrNull()?.let(PenpotSideBorder::of)?.let {
                out[PenpotLayerStyles.StrokeSidesKey] = it
            }
            strokes.singleOrNull()?.let(::strokeKind)?.let {
                out[PenpotLayerStyles.StrokeKindKey] = JsonPrimitive(it)
            }
            val shadows: List<JsonObject> =
                shape.objects("shadow").filter { it.flag("hidden") != true }
            if (shadows.isNotEmpty()) out["shadows"] = JsonPrimitive(shadows.size)
        }

        /**
         * The shadows of a [shape] that the screen draws: the ones of a picture marked with
         * `@glow`, whose color is the one of the picture, or the ones that aren't cut by its board.
         */
        private fun shadows(
            objects: JsonObject,
            shape: JsonObject,
            out: MutableMap<String, JsonElement>,
        ) {
            val hasToken: Boolean = shape.child("appliedTokens")?.string("shadow") != null
            if (PenpotPictureGlow.isMarked(shape.string("name"))) {
                out[PenpotPictureGlow.ShadowsKey] = PenpotPictureGlow.dropShadows(shape)
            } else if (!hasToken && !PenpotPictureGlow.isShadowSeen(shape, objects)) {
                out.remove("shadows")
            }
        }

        /** How a [stroke] is drawn, as `outer dashed`, null for a solid one inside its layer. */
        private fun strokeKind(stroke: JsonObject): String? =
            listOfNotNull(
                    stroke.string("strokeAlignment").takeUnless { it == "inner" },
                    stroke.string("strokeStyle").takeUnless { it == "solid" },
                )
                .joinToString(" ")
                .takeIf(String::isNotEmpty)

        /** The photo of the fills of a shape: its media id, name and type. */
        private fun image(shape: JsonObject): JsonObject? {
            val image: JsonObject =
                shape.objects("fills").firstNotNullOfOrNull { it.child("fillImage") } ?: return null
            val id: String = image.string("id") ?: return null
            return JsonObject(
                mapOf(
                    "id" to JsonPrimitive(id),
                    "name" to JsonPrimitive(image.string("name").orEmpty()),
                    "mtype" to JsonPrimitive(image.string("mtype").orEmpty()),
                )
            )
        }

        /** The lines of a text, kept only when it has several ones. */
        private fun lines(shape: JsonObject, out: MutableMap<String, JsonElement>) {
            PenpotTextLines.of(shape)?.let { out[PenpotTextLines.Key] = JsonPrimitive(it) }
        }

        /**
         * The alignment of the paragraphs of a Penpot text, as `center`, when it isn't the one of
         * the start, `left`; the one of its first paragraph, as a text has one style.
         */
        private fun textAlign(content: JsonObject): String? {
            fun firstParagraph(node: JsonObject): JsonObject? =
                if (node.string("type") == "paragraph") node
                else node.objects("children").firstNotNullOfOrNull(::firstParagraph)
            return firstParagraph(content)?.string("textAlign")?.takeUnless { it == "left" }
        }
    }

    private fun JsonElement.isNothing(): Boolean =
        this is kotlinx.serialization.json.JsonNull ||
            (this is JsonObject && isEmpty()) ||
            (this is JsonArray && isEmpty())

    @OptIn(ExperimentalSerializationApi::class)
    private val Printer: Json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    private fun print(element: JsonElement): String =
        Printer.encodeToString(JsonElement.serializer(), element.sorted()) + "\n"

    private fun JsonElement.sorted(): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(entries.sortedBy { it.key }.associate { it.key to it.value.sorted() })
            is JsonArray -> JsonArray(map { it.sorted() })
            is JsonPrimitive -> rounded()
            else -> this
        }

    private fun JsonPrimitive.rounded(): JsonPrimitive {
        if (isString) return this
        val number: Double = doubleOrNull ?: return this
        val value: Double = round(number * 100) / 100
        return if (value == round(value)) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
    }
}

internal fun JsonObject.flag(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.child(key: String): JsonObject? = get(key) as? JsonObject
