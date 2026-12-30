package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream

/**
 * Reads the files of a design one by one, and keeps only what the generation reads of them: a big
 * design has hundreds of megabytes, most of them of the geometry that Penpot computes. The same
 * value, as `"auto"`, is only once in memory for all the files.
 */
internal class PenpotDesignReader {

    private val names: MutableMap<String, String> = HashMap()

    private val primitives: MutableMap<JsonPrimitive, JsonPrimitive> = HashMap()

    @OptIn(ExperimentalSerializationApi::class)
    fun read(file: File): JsonElement =
        kept(file.inputStream().buffered().use<InputStream, JsonElement>(Json::decodeFromStream))

    private fun kept(element: JsonElement): JsonElement =
        when (element) {
            is JsonPrimitive -> primitives.getOrPut(element) { element }
            is JsonArray -> JsonArray(element.map(::kept))
            is JsonObject ->
                JsonObject(
                    buildMap(element.size) {
                        element.forEach { (key, value) ->
                            if (key !in Computed) put(names.getOrPut(key) { key }, kept(value))
                        }
                    }
                )
        }

    private companion object {

        /** What Penpot computes of a layer, or only its editor reads: the generation doesn't. */
        val Computed: Set<String> =
            setOf(
                "componentFile",
                "exports",
                "flipX",
                "flipY",
                "frameId",
                "hideFillOnExport",
                "hideInViewer",
                "layoutGapType",
                "layoutPaddingType",
                "pageId",
                "points",
                "positionData",
                "proportion",
                "transformInverse",
            )
    }
}
