package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The styles that the main of a component gives to the items of its list, as the dark label of the
 * tabs of a white bar. The screen draws the items, so they are changes of the screen too, though
 * Penpot only marks them in that main.
 */
internal object PenpotItemStyles {

    /** The key of the components around a layer whose main gives it the styles that it changes. */
    const val GivenByKey: String = "changedIn"

    private const val ListSuffix: String = "[]"

    /** The keys of the tokens of each style group. */
    val StyleTokens: Map<String, List<String>> =
        PenpotComponents.OverridableTokens +
            (PenpotComponents.TextStyleGroup to listOf("typography"))

    /** The screens of [root] with those styles among the changes of the layers of the items. */
    fun inScreens(root: JsonObject): JsonObject {
        if ("screens" !in root) return root
        val mains: Map<String, List<JsonObject>> =
            root.child("components").orEmpty().mapValues { (_, variants) ->
                (variants as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            }
        fun visit(layer: JsonObject, components: List<String>): JsonObject {
            val isList: Boolean =
                components.isNotEmpty() &&
                    layer.string("name").orEmpty().trim().endsWith(ListSuffix)
            return layer.withLayers { child ->
                val copy: JsonObject? = child.child("copy")
                val own: String? = copy?.string("component")
                val main: JsonObject? =
                    mains[own].orEmpty().firstOrNull {
                        it.child("copy")?.child("properties") == copy?.child("properties")
                    }
                val item: JsonObject =
                    if (!isList || main == null) child else withChanges(child, main, components)
                visit(item, components + listOfNotNull(own))
            }
        }
        val screens: List<JsonObject> =
            root.objects("screens").map { screen ->
                val board: JsonObject = screen.child("root") ?: return@map screen
                val changed: JsonObject = visit(board, components = emptyList())
                if (changed === board) screen else JsonObject(screen + ("root" to changed))
            }
        return JsonObject(root + ("screens" to JsonArray(screens)))
    }

    /** A [layer] of an item with the styles that aren't the ones of [main] among its changes. */
    private fun withChanges(
        layer: JsonObject,
        main: JsonObject,
        components: List<String>,
    ): JsonObject {
        if (layer.flag("hidden") == true) return layer
        val changed: List<String> = layer.strings(PenpotScreensExtractor.ChangedKey)
        val given: List<String> =
            if (layer.flag(PenpotScreensExtractor.OutdatedKey) == true) emptyList()
            else (StyleTokens.keys - changed.toSet()).filter { isGiven(it, layer, main) }
        val named: MutableMap<String, List<JsonObject>> =
            main.objects("children").groupBy { it.string("name").orEmpty() }.toMutableMap()
        val whole: JsonObject = layer.withLayers { child ->
            val name: String = child.string("name").orEmpty()
            val same: JsonObject = named[name]?.firstOrNull() ?: return@withLayers child
            named[name] = named.getValue(name).drop(1)
            // A copy of another component, or of another variant, has the styles of that one
            if (isSwapped(child, same)) return@withLayers child
            withChanges(child, same, components)
        }
        if (given.isEmpty()) return whole
        val changes: Map<String, JsonElement> =
            mapOf(
                PenpotScreensExtractor.ChangedKey to
                    JsonArray((changed + given).map(::JsonPrimitive)),
                GivenByKey to JsonArray(components.map(::JsonPrimitive)),
            )
        return JsonObject(whole + changes)
    }

    private fun isSwapped(layer: JsonObject, main: JsonObject): Boolean =
        layer.child("copy")?.string("component") != main.child("copy")?.string("component") ||
            layer.child("copy")?.child("properties") != main.child("copy")?.child("properties")

    /** If [layer] has other tokens than [main] in the style [group], and no value without one. */
    private fun isGiven(group: String, layer: JsonObject, main: JsonObject): Boolean {
        val tokens: JsonObject? = layer.child("appliedTokens")
        val mainTokens: JsonObject? = main.child("appliedTokens")
        val isSame: Boolean =
            StyleTokens.getValue(group).all { tokens?.string(it) == mainTokens?.string(it) }
        if (isSame) return false
        val changed = JsonArray(listOf(JsonPrimitive(group)))
        val change = JsonObject(layer + (PenpotScreensExtractor.ChangedKey to changed))
        return PenpotLayerStyles.changes(change, main).values.all { it }
    }

    private fun JsonObject.withLayers(change: (JsonObject) -> JsonObject): JsonObject {
        val layers: List<JsonObject> = objects("children")
        val changed: List<JsonObject> = layers.map(change)
        // A big design is not copied: most of its layers don't change
        return if (layers.zip(changed).all { (old, new) -> old === new }) this
        else JsonObject(this + ("children" to JsonArray(changed)))
    }

    private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
}
