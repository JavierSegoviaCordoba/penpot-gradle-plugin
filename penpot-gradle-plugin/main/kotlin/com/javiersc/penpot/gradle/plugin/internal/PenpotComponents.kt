package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.pow
import kotlin.math.round
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * The form of the components of a Penpot file: what the generator needs from `get-file`, sorted, so
 * a diff only shows what changed in the components.
 */
internal object PenpotComponents {
    const val DefaultIconsGroup: String = "Icons"

    const val DefaultImagesGroup: String = "Images"

    internal const val Hotspot: String = "hotspot ·"

    /** The property of an icon with its name, as `home`. */
    const val IconName: String = "name"

    /** The Penpot keys that are kept as they are. */
    internal val Copied: List<String> =
        listOf(
            "appliedTokens",
            "growType",
            "layoutItemAbsolute",
            "layoutItemAlignSelf",
            "layoutItemHSizing",
            "layoutItemMargin",
            "layoutItemMaxH",
            "layoutItemMaxW",
            "layoutItemMinH",
            "layoutItemMinW",
            "layoutItemVSizing",
            "r1",
            "r2",
            "r3",
            "r4",
        )

    /** The tokens of a copy that place it: its size, its limits, margin and corners. */
    internal val CopyTokens: Set<String> =
        setOf(
            "width",
            "height",
            "layoutItemMaxH",
            "layoutItemMaxW",
            "layoutItemMinH",
            "layoutItemMinW",
            "m1",
            "m2",
            "m3",
            "m4",
            "r1",
            "r2",
            "r3",
            "r4",
        )

    internal val FlexKeys: List<String> =
        listOf(
            "layout",
            "layoutAlignItems",
            "layoutFlexDir",
            "layoutGap",
            "layoutJustifyContent",
            "layoutPadding",
            "layoutWrapType",
        )

    internal val GridKeys: List<String> =
        listOf(
            "layout",
            "layoutAlignItems",
            "layoutGap",
            "layoutGridColumns",
            "layoutGridRows",
            "layoutPadding",
        )

    internal val GridCellKeys: List<String> = listOf("column", "row", "columnSpan", "rowSpan")

    internal val TextStyleKeys: List<String> =
        listOf(
            "fontFamily",
            "fontSize",
            "fontStyle",
            "fontWeight",
            "letterSpacing",
            "lineHeight",
            "textAlign",
            "textDecoration",
            "textTransform",
        )

    /**
     * Keeps from a Penpot file, as `get-file` answers it in JSON, the UI components, their
     * annotations and the shapes of their main instances, with only the properties the generator
     * reads, and the drawings of the icons and the images, the components in the groups
     * [iconsGroup] and [imagesGroup]. Prototype hotspots (`hotspot · …`) are dropped, the layers
     * hidden in a main are kept with `hidden`, as they are optional in their component, and the
     * texts are not kept, only their styles.
     */
    fun extract(
        fileJson: String,
        iconsGroup: String = DefaultIconsGroup,
        imagesGroup: String = DefaultImagesGroup,
    ): String =
        extract(
            Json.parseToJsonElement(fileJson).asObject("the Penpot file"),
            iconsGroup,
            imagesGroup,
        )

    /** The same, of a [file] that is already read. */
    fun extract(
        file: JsonObject,
        iconsGroup: String = DefaultIconsGroup,
        imagesGroup: String = DefaultImagesGroup,
    ): String {
        val data: JsonObject =
            file["data"]?.asObject("the data of the Penpot file")
                ?: error("The Penpot file has no data")
        val pages: JsonObject = data["pagesIndex"]?.asObject("pagesIndex") ?: JsonObject(emptyMap())
        val components: Map<String, JsonObject> =
            (data["components"] as? JsonObject)
                .orEmpty()
                .mapValues { (id, component) -> component.asObject("the component $id") }
                .filterValues { (it["deleted"] as? JsonPrimitive)?.booleanOrNull != true }

        fun objectsOf(component: JsonObject): JsonObject? =
            (pages[component.string("mainInstancePage")] as? JsonObject)?.get("objects")
                as? JsonObject

        val kinds: Map<String, PenpotComponentKind> = components.mapValues { (_, component) ->
            when (group(component)) {
                iconsGroup.trim() -> PenpotComponentKind.Icon
                imagesGroup.trim() -> PenpotComponentKind.Image
                else -> PenpotComponentKind.Component
            }
        }

        val mainSizes: Map<String, Pair<JsonElement?, JsonElement?>> =
            components
                .mapNotNull { (id, component) ->
                    val main: JsonObject =
                        objectsOf(component)?.get(component.string("mainInstanceId")) as? JsonObject
                            ?: return@mapNotNull null
                    id to (main["width"] to main["height"])
                }
                .toMap()

        val allObjects: Map<String, JsonObject> =
            pages.values
                .flatMap { page ->
                    ((page as? JsonObject)?.get("objects") as? JsonObject).orEmpty().entries
                }
                .mapNotNull { (id, shape) -> (shape as? JsonObject)?.let { id to it } }
                .toMap()

        val extractor =
            PenpotShapeExtractor(
                components = components,
                kinds = kinds,
                mainSizes = mainSizes,
                allObjects = allObjects,
            )
        val variants: Map<String, List<JsonObject>> =
            components
                .filter { (id, _) -> kinds[id] == PenpotComponentKind.Component }
                .mapNotNull { (_, component) ->
                    val objects: JsonObject = objectsOf(component) ?: return@mapNotNull null
                    val root: JsonObject =
                        objects[component.string("mainInstanceId")] as? JsonObject
                            ?: return@mapNotNull null
                    val shape: JsonObject =
                        extractor.shape(objects, root, parent = null) ?: return@mapNotNull null
                    val properties: Map<String, JsonElement> =
                        properties(component).mapValues { JsonPrimitive(it.value) }
                    val annotation: String? = annotation(component)
                    fullName(component) to
                        JsonObject(
                            buildMap {
                                put("properties", JsonObject(properties))
                                put("root", shape)
                                annotation?.let { put("annotation", JsonPrimitive(it)) }
                                val marks = PenpotMarks(annotation)
                                PenpotRawValues.of(
                                        root = root,
                                        glows = marks.glow != null || marks.shadowFromImage,
                                        objects = objects,
                                        mains = allObjects,
                                        isIcon = { kinds[it] == PenpotComponentKind.Icon },
                                        isImage = { kinds[it] == PenpotComponentKind.Image },
                                        scrolls = { id ->
                                            PenpotMarks(components[id]?.let(::annotation)).scroll !=
                                                null
                                        },
                                    )
                                    ?.let { put(PenpotRawValues.Key, it) }
                                if (PenpotMarks(annotation).textField == PenpotTextField.Code) {
                                    extractor.cellTexts(objects, root)?.let { put("cellTexts", it) }
                                }
                            }
                        )
                }
                .groupBy({ it.first }, { it.second })

        val output =
            JsonObject(
                mapOf(
                    "components" to
                        JsonObject(
                            variants.mapValues { (_, list) ->
                                JsonArray(list.sortedBy { it["properties"].toString() })
                            }
                        )
                )
            )

        fun drawings(kind: PenpotComponentKind): JsonObject =
            drawings(components.filterKeys { kinds[it] == kind }.values, kind, ::objectsOf)
        // The drawings have their own precision, as the offsets of the stops of a gradient
        val drawings: Map<String, JsonElement> =
            mapOf(
                    "icons" to drawings(PenpotComponentKind.Icon),
                    "images" to drawings(PenpotComponentKind.Image),
                )
                .filterValues { it.isNotEmpty() }
                .mapValues { it.value.sorted(decimals = 3) }
        val copies: Map<String, JsonElement> =
            mapOf(
                PenpotComponentFiles.Copies to
                    PenpotScreensExtractor.mains(
                        file,
                        PenpotDrawingGroups(iconsGroup, imagesGroup),
                    )
            )
        val all: Map<String, JsonElement> =
            output.sorted().asObject("the components") + copies + drawings
        return print(JsonObject(all.toSortedMap()))
    }

    /** The text style that Penpot reads from the paragraph, and not from its spans. */
    internal const val ParagraphStyleKey: String = "textAlign"

    /** The layouts that place the layers of a board. */
    internal val Layouts: Set<String> = setOf("flex", "grid")

    internal val StrokeWidthSides: List<String> =
        listOf("strokeWidthTop", "strokeWidthRight", "strokeWidthBottom", "strokeWidthLeft")

    /** The keys of a Penpot gradient that are kept, besides its stops. */
    internal val GradientKeys: List<String> =
        listOf("type", "startX", "startY", "endX", "endY", "width")

    /**
     * The tokens of each style group that a copy can override, as the component takes them as
     * parameters: its container color, border, shape, shadows, spacing and content padding.
     */
    val OverridableTokens: Map<String, List<String>> =
        mapOf(
            "fill-group" to listOf("fill"),
            "stroke-group" to listOf("strokeColor", "strokeWidth") + StrokeWidthSides,
            "radius-group" to listOf("r1", "r2", "r3", "r4"),
            "shadow-group" to listOf("shadow"),
            "layout-gap" to listOf("rowGap", "columnGap"),
            "layout-padding" to listOf("p1", "p2", "p3", "p4"),
        )

    /** The keys of a stroke that a color token gives. */
    internal val StrokeColorKeys: Set<String> = setOf("strokeColor", "strokeOpacity")

    internal val OverridableGroups: Set<String> = OverridableTokens.keys

    /** The style group of the corners. */
    internal const val RadiusGroup: String = "radius-group"

    /** The size of a layer among its styles. */
    const val SizeGroup: String = "size"

    /** The style group of the font of a text. */
    const val TextStyleGroup: String = "text-font-group"

    /** The end of the name of a layer whose content is the caller's: a list or a slot. */
    internal val ContentMarks: List<String> = listOf("[]", "()")

    /** The types of the layers with the content color of a component. */
    internal val ContentTypes: Set<String> = setOf("text", "icon")

    /** The types of the layers of a component whose style a copy can override. */
    internal val LayerTypes: Set<String> = setOf("text", "frame", "rect", "circle")

    internal val StretchConstraints: Set<String> = setOf("leftright", "topbottom", "scale")

    internal const val SwapSlot: String = "swap-slot-"

    /** How much a layer of a copy can differ from its size in the component, as a copy does. */
    internal const val LayerSizeTolerance: Double = 0.5

    /** The states of the cells of a code without a character. */
    internal val EmptyCellStates: List<String> = listOf("active", "empty")

    /** How much the stroke of an icon can differ from a scaled one, as 1.33 from 2 × 16 / 24. */
    internal const val StrokeTolerance: Double = 0.02

    /** Without the ids of the fills, strokes and shadows, which a copy can have new ones. */
    internal fun JsonElement.withoutIds(): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(filterKeys { it != "id" }.mapValues { it.value.withoutIds() })
            is JsonArray -> JsonArray(map { it.withoutIds() })
            is JsonPrimitive -> this
        }

    /** Sorted keys, and numbers rounded to two decimals, as Penpot keeps float noise. */
    internal fun JsonElement.sorted(decimals: Int = 2): JsonElement =
        when (this) {
            is JsonObject ->
                JsonObject(
                    entries.sortedBy { it.key }.associate { it.key to it.value.sorted(decimals) }
                )
            is JsonArray -> JsonArray(map { it.sorted(decimals) })
            is JsonPrimitive -> rounded(decimals)
        }

    internal fun JsonPrimitive.rounded(decimals: Int): JsonPrimitive {
        if (isString) return this
        val long: Long? = longOrNull
        if (long != null) return this
        val double: Double = doubleOrNull ?: return this
        val scale: Double = 10.0.pow(decimals)
        val value: Double = round(double * scale) / scale
        return if (value % 1.0 == 0.0) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
    }
}
