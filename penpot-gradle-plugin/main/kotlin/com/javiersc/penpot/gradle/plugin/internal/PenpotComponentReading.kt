package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The drawings of the icons or the images, by component name. The variants of an icon with the same
 * name and the same drawing in other colors are one: the color is the one of each copy.
 */
internal fun PenpotComponents.drawings(
    components: Collection<JsonObject>,
    kind: PenpotComponentKind,
    objectsOf: (JsonObject) -> JsonObject?,
): JsonObject {
    class Entry(
        val annotation: String?,
        val shape: PenpotDrawingExtractor.Shape,
        val variants: MutableList<Map<String, String>>,
    )

    val entries: MutableMap<String, MutableList<Entry>> = sortedMapOf()
    components
        .sortedBy { component -> properties(component).values.joinToString() }
        .forEach { component ->
            val objects: JsonObject = objectsOf(component) ?: return@forEach
            val root: String = component.string("mainInstanceId") ?: return@forEach
            val isIcon: Boolean = kind == PenpotComponentKind.Icon
            val drawn: PenpotDrawingExtractor.Shape =
                PenpotDrawingExtractor(objects, root, isImage = !isIcon).extract() ?: return@forEach
            val shape: PenpotDrawingExtractor.Shape = if (isIcon) drawn.withoutColor() else drawn
            val properties: Map<String, String> = properties(component)
            val annotation: String? = annotation(component)
            val list: MutableList<Entry> = entries.getOrPut(fullName(component), ::mutableListOf)
            val same: Entry? = list.firstOrNull { entry ->
                isIcon &&
                    entry.annotation == annotation &&
                    entry.variants.first()[IconName] == properties[IconName] &&
                    entry.shape.isSame(shape)
            }
            if (same != null) same.variants += properties
            else list += Entry(annotation, shape, mutableListOf(properties))
        }
    return JsonObject(
        entries.mapValues { (_, list) ->
            JsonArray(
                list.map { entry ->
                    PenpotDrawingsJson.write(entry.shape.drawing(entry.variants, entry.annotation))
                }
            )
        }
    )
}

/** The properties of a variant, in the order they have in Penpot. */
internal fun PenpotComponents.properties(component: JsonObject): Map<String, String> =
    component.objects("variantProperties").associate { property ->
        property.string("name").orEmpty() to property.string("value").orEmpty()
    }

internal fun PenpotComponents.annotation(component: JsonObject): String? =
    component.string("annotation")?.trim()?.takeIf(String::isNotEmpty)

/** The icons and the images of the JSON, sorted by name. */
internal fun PenpotComponents.parseDrawings(
    json: String,
    customMarks: Set<String> = emptySet(),
): PenpotDrawings {
    val root: JsonObject = Json.parseToJsonElement(json).asObject("the components file")
    fun drawn(key: String): List<PenpotDrawnComponent> =
        (root[key] as? JsonObject)
            .orEmpty()
            .entries
            .sortedBy { it.key }
            .map { (name, drawings) ->
                PenpotDrawnComponent(
                    name = name,
                    drawings =
                        drawings.asArray("the drawings of $name").map {
                            PenpotDrawingsJson.read(
                                it.asObject("a drawing of $name"),
                                customMarks,
                            )
                        },
                )
            }
    return PenpotDrawings(icons = drawn("icons"), images = drawn("images"))
}

/** [shape] without the layers hidden in it. */
internal fun PenpotComponents.withoutHidden(shape: JsonObject): JsonObject {
    val children: List<JsonObject> =
        shape.objects("children").filter { it.boolean("hidden") != true }.map(::withoutHidden)
    return if ("children" !in shape) shape
    else JsonObject(shape + ("children" to JsonArray(children)))
}

/**
 * The components of the JSON, sorted by name, with the [customMarks] of the build in their
 * annotations. The layers hidden in the main of a component are optional in it, see
 * [PenpotShape.isHidden], except in an official Material one. [typography] gives the typography
 * token of a style: see [PenpotStrongWords].
 */
internal fun PenpotComponents.parse(
    json: String,
    customMarks: Set<String> = emptySet(),
    typography: (JsonObject) -> String? = { null },
): List<PenpotComponent> {
    val root: JsonObject = Json.parseToJsonElement(json).asObject("the components file")
    val components: JsonObject =
        root["components"]?.asObject("components") ?: JsonObject(emptyMap())
    return components.entries
        .sortedBy { it.key }
        .map { (name, variants) ->
            PenpotComponent(
                name = name,
                variants =
                    variants.asArray("the variants of $name").map { element ->
                        val variant: JsonObject = element.asObject("a variant of $name")
                        val annotation: String? = variant.string("annotation")
                        val root: JsonObject =
                            variant["root"]?.asObject("the root of $name")
                                ?: error("A variant of $name has no root")
                        // An official Material component draws what its main shows
                        val isMaterial: Boolean =
                            PenpotMarks(annotation, customMarks).material != null
                        PenpotVariant(
                            properties =
                                (variant["properties"] as? JsonObject).orEmpty().mapValues {
                                    (it.value as? JsonPrimitive)?.contentOrNull.orEmpty()
                                },
                            root =
                                PenpotShape(
                                    when {
                                        isMaterial -> withoutHidden(root)
                                        PenpotStyledValues.isField(annotation, customMarks) ->
                                            PenpotStyledValues.joined(root, typography)
                                        else -> root
                                    }
                                ),
                            annotation = annotation,
                            customMarks = customMarks,
                            cellTexts =
                                (variant["cellTexts"] as? JsonObject).orEmpty().mapValues {
                                    (_, texts) ->
                                    texts.asArray("the texts of a cell of $name").map {
                                        (it as? JsonPrimitive)?.contentOrNull.orEmpty()
                                    }
                                },
                        )
                    },
            )
        }
}

internal fun PenpotComponents.fullName(component: JsonObject): String {
    val path: String = component.string("path").orEmpty().trim()
    val name: String = component.string("name").orEmpty().trim()
    return if (path.isEmpty()) name else "$path / $name"
}

/** The group of a component, the first part of its path, as `Icons` for `Icons / icon`. */
internal fun PenpotComponents.group(component: JsonObject): String =
    component.string("path").orEmpty().substringBefore("/").trim()
