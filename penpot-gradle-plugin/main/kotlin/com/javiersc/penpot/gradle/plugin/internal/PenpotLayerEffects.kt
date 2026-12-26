package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The opacity and the blur of a whole layer, which a copy can change of its main. A copy draws the
 * ones that only it has, in its place; the ones of its main are drawn by its component.
 */
internal object PenpotLayerEffects {

    /** The group of the opacity in what Penpot marks as changed in a copy. */
    const val OpacityGroup: String = "layer-effects-group"

    /** The group of the blur in what Penpot marks as changed in a copy. */
    const val BlurGroup: String = "blur-group"

    /** The effects that a main has and its copy changes, which no copy can undo. */
    const val OfMainKey: String = "mainEffects"

    /** The layers of a copy whose effects aren't the ones of its main. */
    const val OfLayersKey: String = "layerEffects"

    /** The groups of the effects that a [layer] doesn't have as its [main], or as without one. */
    fun changes(layer: JsonObject, main: JsonObject?): List<String> =
        listOfNotNull(
            OpacityGroup.takeUnless { abs(opacity(layer) - opacity(main)) < Tolerance },
            BlurGroup.takeUnless { abs(blur(layer) - blur(main)) < Tolerance },
        )

    /**
     * The JSON of the effects that a [layer] has and its [main] doesn't: its `opacity`, its `blur`
     * and [OfMainKey].
     */
    fun of(layer: JsonObject, main: JsonObject?): Map<String, JsonElement> = buildMap {
        val changes: List<String> = changes(layer, main)
        if (OpacityGroup in changes) put(OpacityKey, JsonPrimitive(opacity(layer)))
        val blur: JsonObject? = layer.child(BlurKey)
        if (BlurGroup in changes && blur != null) {
            put(
                BlurKey,
                JsonObject(
                    mapOf("type" to blur.getValue("type"), "value" to JsonPrimitive(blur(layer)))
                ),
            )
        }
        val ofMain: List<String> =
            listOfNotNull(
                    OpacityGroup.takeIf { opacity(main) != 1.0 },
                    BlurGroup.takeIf { blur(main) != 0.0 },
                )
                .filter { it in changes }
        if (ofMain.isNotEmpty()) put(OfMainKey, JsonPrimitive(names(ofMain)))
    }

    /** What a designer calls the [groups], as `the opacity and the blur`. */
    fun names(groups: List<String>): String =
        groups.joinToString(" and ") { "the ${PenpotLayerStyles.GroupNames.getValue(it)}" }

    private fun opacity(layer: JsonObject?): Double = layer?.double(OpacityKey) ?: 1.0

    /** The blur of a [layer], 0 for a hidden one. */
    private fun blur(layer: JsonObject?): Double =
        layer?.child(BlurKey)?.takeIf { it.flag("hidden") != true }?.double("value") ?: 0.0

    const val OpacityKey: String = "opacity"

    const val BlurKey: String = "blur"

    private const val Tolerance: Double = 0.001
}
