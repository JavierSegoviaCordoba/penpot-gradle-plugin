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
    internal val PlaceGroups: Set<String> =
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

    internal const val SwapSlot: String = "swap-slot-"

    /** What `touched` says of a layer renamed in a copy, whose name is its own. */
    internal const val NameGroup: String = "name-group"

    /** The most copies inside copies whose layers are followed to the layer that they copy. */
    internal const val MaxNesting: Int = 16

    const val RootId: String = "00000000-0000-0000-0000-000000000000"

    /** The width of a board at the end of its name, and the marks after it. */
    val SuffixRegex: Regex = Regex("""\s*\[(narrow|wide)]\s*(@.*)?$""")

    /** The layers inside a copy whose size isn't of the screen. */
    internal val SizedByComponent: Set<String> = setOf("text", "path", "bool", "group", "svg-raw")

    /** The actions of the prototype that go to a board: a screen, or an overlay over it. */
    internal val DestinationActions: Set<String> =
        setOf("navigate", "open-overlay", "toggle-overlay")

    internal val ScreenKeys: List<String> =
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
                PenpotScreenShapeExtractor(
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

    internal fun mains(
        components: Map<String, JsonObject>,
        libraryObjects: Map<String, JsonObject>,
        drawings: PenpotDrawingGroups,
    ): Map<String, List<JsonObject>> {
        val extractor =
            PenpotScreenShapeExtractor(components, libraryObjects, drawings, resolvesNames = false)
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

    internal val OutlineKeys: Set<String> =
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

    internal fun JsonObject.isHotspot(): Boolean =
        string("name").orEmpty().startsWith("hotspot", ignoreCase = true)

    @OptIn(ExperimentalSerializationApi::class)
    internal val Printer: Json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    internal fun JsonElement.sorted(): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(entries.sortedBy { it.key }.associate { it.key to it.value.sorted() })
            is JsonArray -> JsonArray(map { it.sorted() })
            is JsonPrimitive -> rounded()
            else -> this
        }

    internal fun JsonPrimitive.rounded(): JsonPrimitive {
        if (isString) return this
        val number: Double = doubleOrNull ?: return this
        val value: Double = round(number * 100) / 100
        return if (value == round(value)) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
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
}

internal fun JsonObject.flag(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.child(key: String): JsonObject? = get(key) as? JsonObject

internal fun JsonElement.isNothing(): Boolean =
    this is kotlinx.serialization.json.JsonNull ||
        (this is JsonObject && isEmpty()) ||
        (this is JsonArray && isEmpty())
