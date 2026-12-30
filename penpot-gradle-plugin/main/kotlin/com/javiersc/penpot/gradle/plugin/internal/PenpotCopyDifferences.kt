package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads whole the copies of a design that only have what they change of the mains of their
 * components, as the states that the tests draw. A copy of a button with another text is `{"name":
 * "save", "copy": "Inputs / button", "layers": {"label": {"text": "Save"}}}`.
 */
internal class PenpotCopyDifferences(
    /** The whole main of a component by its name and by the properties of its variant. */
    private val main: (component: String, properties: JsonElement?) -> JsonObject?
) {

    /** The [layer] with everything that its copies have of their components. */
    fun restore(layer: JsonObject): JsonObject = restore(layer, from = null)

    private fun restore(layer: JsonObject, from: JsonObject?): JsonObject {
        val copy: JsonElement? = layer["copy"]
        val main: JsonObject? =
            if (copy is JsonPrimitive && copy !is JsonNull) {
                main(layer.string("copy").orEmpty(), layer[Variant])
                    ?: penpotFail(
                        "There is a copy of `${layer.string("copy")}`, ${layer[Variant] ?: "without variants"}, which isn't in the design"
                    )
            } else null
        val base: JsonObject? =
            when {
                main != null -> placed(main, from)
                from == null || copy is JsonObject -> usual(layer)
                else -> from
            }
        val out: MutableMap<String, JsonElement> = base.orEmpty().toMutableMap()
        layer.forEach { (key, value) ->
            when {
                key in setOf(Layer, Layers, Variant, Children) -> Unit
                key == "copy" && main != null -> Unit
                value is JsonNull -> out -= key
                else -> out[key] = value
            }
        }
        val baseLayers: Map<String, JsonObject> = byKey(base?.objects(Children).orEmpty())
        val children: List<JsonObject> =
            if (Children in layer) {
                layer.objects(Children).map { restore(it, it.string(Layer)?.let(baseLayers::get)) }
            } else {
                val changed: JsonObject? = layer.child(Layers)
                baseLayers.map { (key, child) ->
                    changed?.child(key)?.let { restore(it, child) } ?: child
                }
            }
        if (children.isEmpty()) out -= Children else out[Children] = JsonArray(children)
        return JsonObject(out)
    }

    /** The [main] of a copy that takes the place of [from] in its component, as another icon. */
    private fun placed(main: JsonObject, from: JsonObject?): JsonObject =
        if (from == null) JsonObject(main + UsualPlace)
        else JsonObject(main.filterKeys { it !in PlaceKeys } + from.filterKeys { it in PlaceKeys })

    /**
     * What a [layer] has in most designs, as no padding, which so is only written if it has another
     * value. Its type and its layout, which say it, are always written.
     */
    private fun usual(layer: JsonObject): JsonObject? =
        when {
            layer.string("type") != "frame" -> JsonObject(UsualPlace)
            layer.string("layout") == "flex" -> JsonObject(UsualPlace + UsualFrame + UsualFlex)
            else -> JsonObject(UsualPlace + UsualFrame)
        }

    /** The [layers] by name, the ones with the same name as `cell`, `cell#2`... */
    private fun byKey(layers: List<JsonObject>): Map<String, JsonObject> {
        val out: MutableMap<String, JsonObject> = linkedMapOf()
        for (layer: JsonObject in layers) {
            val name: String = layer.string("name").orEmpty()
            val key: String =
                (sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$name#$it" }).first {
                    it !in out
                }
            out[key] = layer
        }
        return out
    }

    private companion object {
        const val Children: String = "children"

        /** The layers that a copy changes, by their name in its component. */
        const val Layers: String = "layers"

        /** The layer of the component that a layer of [Children] changes. */
        const val Layer: String = "layer"

        /** The properties of the variant of a copy. */
        const val Variant: String = "variant"

        private val Start = JsonPrimitive("start")

        private val None = JsonPrimitive(0)

        val UsualPlace: Map<String, JsonElement> =
            mapOf(
                "constraintsH" to JsonPrimitive("left"),
                "constraintsV" to JsonPrimitive("top"),
            )

        val UsualFrame: Map<String, JsonElement> =
            listOf("r1", "r2", "r3", "r4").associateWith { None } +
                ("showContent" to JsonPrimitive(true))

        val UsualFlex: Map<String, JsonElement> =
            mapOf(
                "layoutAlignItems" to Start,
                "layoutGap" to JsonObject(listOf("columnGap", "rowGap").associateWith { None }),
                "layoutJustifyContent" to Start,
                "layoutPadding" to
                    JsonObject(listOf("p1", "p2", "p3", "p4").associateWith { None }),
                "layoutWrapType" to JsonPrimitive("nowrap"),
            )

        /** What a layer of a component keeps when another component takes its place. */
        val PlaceKeys: Set<String> =
            setOf(
                "name",
                PenpotFacts.Key,
                "absolute",
                "offsets",
                "constraintsH",
                "constraintsV",
                "layoutItemHSizing",
                "layoutItemVSizing",
                "layoutItemMargin",
                "layoutItemAlignSelf",
            )
    }
}
