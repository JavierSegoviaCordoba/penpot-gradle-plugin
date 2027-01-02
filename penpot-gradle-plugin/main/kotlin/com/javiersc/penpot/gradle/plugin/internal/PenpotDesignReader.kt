package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream

/**
 * Reads the files of a design, also several at the same time, and keeps only what the generation
 * reads of them: a big design has hundreds of megabytes, most of them of the geometry that Penpot
 * computes. The same value, as `"auto"`, is only once in memory for all the files. The layers of a
 * file are read one by one too, so the whole of a file is never in memory.
 */
internal class PenpotDesignReader {

    private val names: MutableMap<String, String> = ConcurrentHashMap()

    private val primitives: MutableMap<JsonPrimitive, JsonPrimitive> = ConcurrentHashMap()

    private val element: DeserializationStrategy<JsonElement> = KeptElement()

    private val layers: DeserializationStrategy<JsonElement> = KeptObject { element }

    private val page: DeserializationStrategy<JsonElement> = KeptObject {
        if (it == "objects") layers else element
    }

    private val pages: DeserializationStrategy<JsonElement> = KeptObject { page }

    private val data: DeserializationStrategy<JsonElement> = KeptObject {
        if (it == "pagesIndex") pages else element
    }

    private val whole: DeserializationStrategy<JsonElement> = KeptObject {
        if (it == "data") data else element
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun read(file: File): JsonElement =
        file.inputStream().buffered().use { Json.decodeFromStream(whole, it) }

    /** Reads a value, and then takes away what isn't kept of it. */
    private inner class KeptElement : DeserializationStrategy<JsonElement> {

        override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

        override fun deserialize(decoder: Decoder): JsonElement =
            kept(decoder.decodeSerializableValue(JsonElement.serializer()))
    }

    /** Reads an object value by value, each one as [value] says for its key. */
    private inner class KeptObject(
        private val value: (key: String) -> DeserializationStrategy<JsonElement>
    ) : DeserializationStrategy<JsonElement> {

        override val descriptor: SerialDescriptor =
            MapSerializer(String.serializer(), JsonElement.serializer()).descriptor

        override fun deserialize(decoder: Decoder): JsonElement =
            decoder.decodeStructure(descriptor) {
                val values: Map<String, JsonElement> = buildMap {
                    while (true) {
                        val index: Int = decodeElementIndex(descriptor)
                        if (index == CompositeDecoder.DECODE_DONE) break
                        val key: String = decodeStringElement(descriptor, index)
                        val read: JsonElement =
                            decodeSerializableElement(
                                descriptor = descriptor,
                                index = decodeElementIndex(descriptor),
                                deserializer = value(key),
                            )
                        if (key !in Computed) put(names.getOrPut(key) { key }, read)
                    }
                }
                JsonObject(values)
            }
    }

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
