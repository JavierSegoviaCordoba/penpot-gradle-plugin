package com.javiersc.penpot.gradle.plugin.internal

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a test says of a picture. */
internal data class PenpotTestResult(
    val isEqual: Boolean,
    /** The part of the pixels that are different, from 0 to 1. */
    val difference: Double = 0.0,
    /** If no pixel is different, so the picture of Penpot is the one of the app too. */
    val isIdentical: Boolean = false,
    /** Why it isn't drawn, null if it is. */
    val error: String? = null,
)

/** The page with the pictures of Penpot and of the app, and how much they differ. */
internal class PenpotTestReport(
    /** The directory with the pictures of Penpot. */
    private val pictures: File,
    /** The directory with the pictures of the app. */
    private val app: File,
    /** The directory of the page. */
    private val output: File,
) {

    /** The layers of each picture, which `penpotSnapshots` left beside the pictures. */
    private val layers: Map<String, List<PenpotPictureLayer>> by lazy { layers(pictures) }

    /** Writes the page of the [tested] pictures, with their [results] by path. */
    fun write(tested: List<JsonObject>, results: Map<String, PenpotTestResult>): File {
        output.deleteRecursively()
        output.mkdirs()
        val items: List<JsonObject> =
            tested.parallelStream().map { item(it, results[it.string("path")]) }.toList()
        return output.resolve("index.html").apply {
            writeText(PenpotReportPage.of(Template, DataKey, JsonArray(items)))
        }
    }

    private fun item(picture: JsonObject, result: PenpotTestResult?): JsonObject {
        val path: String = picture.string("path").orEmpty()
        val name: String = (picture.string("component") ?: picture.string("screen")).orEmpty()
        val image: String = "img/" + path.removeSuffix(".png")
        val separator: String = if (" / " in name) " / " else " - "
        val penpot: BufferedImage? = read(pictures.resolve(path))
        val isIdentical: Boolean = result?.isIdentical == true
        val drawn: BufferedImage? = if (isIdentical) penpot else read(app.resolve(path))
        penpot?.let { pictures.resolve(path).copyTo(output.resolve("$image-penpot.png")) }
        if (!isIdentical) {
            drawn?.let { app.resolve(path).copyTo(output.resolve("$image-app.png")) }
        }
        val differences: Differences? =
            if (penpot == null || drawn == null || isIdentical) null
            else Differences.of(penpot, drawn)
        differences?.let { ImageIO.write(it.image, "png", output.resolve("$image-red.png")) }
        val causes: List<String> =
            when {
                result?.error != null ->
                    listOf("It isn't drawn: ${result.error.lineSequence().first()}")
                penpot == null || drawn == null || result == null || result.isEqual -> emptyList()
                else -> PenpotDifferenceCause(penpot, drawn, layers[path].orEmpty()).sentences()
            }
        val size: BufferedImage? = penpot ?: drawn
        fun file(kind: String, isThere: Boolean): JsonElement =
            if (isThere) JsonPrimitive("$image-$kind.png") else JsonNull
        return JsonObject(
            mapOf(
                "path" to JsonPrimitive(path),
                "kind" to JsonPrimitive(path.substringBefore("/")),
                "group" to JsonPrimitive(name.substringBefore(separator)),
                "name" to JsonPrimitive(name),
                "short" to JsonPrimitive(name.substringAfter(separator)),
                "state" to JsonPrimitive(picture.string("label").orEmpty().ifEmpty { "default" }),
                "modes" to (picture["modes"] ?: JsonObject(emptyMap())),
                "scale" to JsonPrimitive(picture.double("scale") ?: 1.0),
                "type" to
                    JsonPrimitive(
                        when {
                            result == null || result.error != null -> "other"
                            result.isEqual -> "unchanged"
                            else -> "changed"
                        }
                    ),
                "percent" to
                    JsonPrimitive(result?.takeIf { it.error == null }?.difference?.times(100)),
                "pixels" to JsonPrimitive(differences?.pixels ?: 0),
                "total" to
                    JsonPrimitive(differences?.total ?: size?.let { it.width * it.height } ?: 0),
                "causes" to JsonArray(causes.map(::JsonPrimitive)),
                "sizes" to JsonPrimitive(differences?.hasOtherSize == true),
                "width" to JsonPrimitive(size?.width ?: 0),
                "height" to JsonPrimitive(size?.height ?: 0),
                "penpot" to file("penpot", penpot != null),
                "app" to file(if (isIdentical) "penpot" else "app", drawn != null),
                "red" to file("red", differences != null),
            )
        )
    }

    private fun read(file: File): BufferedImage? {
        if (!file.exists()) return null
        output
            .resolve("img/${file.relativeTo(if (file.startsWith(app)) app else pictures)}")
            .parentFile
            .mkdirs()
        return ImageIO.read(file)
    }

    /** The different pixels of two pictures in red, over the first one in gray. */
    private class Differences(
        val image: BufferedImage,
        val pixels: Int,
        val total: Int,
        val hasOtherSize: Boolean,
    ) {
        companion object {

            fun of(penpot: BufferedImage, app: BufferedImage): Differences {
                val width: Int = max(penpot.width, app.width)
                val height: Int = max(penpot.height, app.height)
                val first: IntArray = pixels(penpot, width, height)
                val second: IntArray = pixels(app, width, height)
                val out = IntArray(first.size)
                var different = 0
                for (index in first.indices) {
                    val one: Int = first[index]
                    val other: Int = second[index]
                    fun channel(color: Int, shift: Int): Int = color ushr shift and 0xFF
                    val isDifferent: Boolean =
                        one != other &&
                            Shifts.any { abs(channel(one, it) - channel(other, it)) > Visible }
                    if (isDifferent) {
                        different++
                        out[index] = Red
                    } else {
                        val gray: Double =
                            channel(one, 16) * 0.299 +
                                channel(one, 8) * 0.587 +
                                channel(one, 0) * 0.114
                        val light: Int = (gray * 0.35 + 255 * 0.65).toInt()
                        out[index] = light shl 16 or (light shl 8) or light
                    }
                }
                val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
                image.setRGB(0, 0, width, height, out, 0, width)
                return Differences(
                    image = image,
                    pixels = different,
                    total = out.size,
                    hasOtherSize = penpot.width != app.width || penpot.height != app.height,
                )
            }

            /** The pixels of [image] in a white one of [width] × [height]. */
            private fun pixels(image: BufferedImage, width: Int, height: Int): IntArray {
                val out = IntArray(width * height) { 0xFFFFFF }
                image.getRGB(0, 0, image.width, image.height, out, 0, width)
                for (index in out.indices) out[index] = out[index] and 0xFFFFFF
                return out
            }

            private val Shifts: List<Int> = listOf(16, 8, 0)

            /** What two values of a channel differ when a person can see it. */
            private const val Visible: Int = 25

            private const val Red: Int = 0xE11414
        }
    }

    companion object {

        private const val Template: String = "test-report.html"

        private const val DataKey: String = "PENPOT_TEST_DATA"

        /** The file with the layers of the pictures of a directory. */
        const val LayersFile: String = "layers.json"

        /**
         * The layers by the path of their picture: the ones that are as in another one say its
         * path.
         */
        fun layers(directory: File): Map<String, List<PenpotPictureLayer>> {
            val file: File = directory.resolve(LayersFile)
            if (!file.exists()) return emptyMap()
            val all: JsonObject = Json.parseToJsonElement(file.readText()) as JsonObject
            fun layersOf(path: String): List<PenpotPictureLayer> =
                when (val layers: JsonElement? = all[path]) {
                    is JsonArray -> layers.map { PenpotPictureLayer.of(it as JsonObject) }
                    is JsonPrimitive -> layersOf(layers.content)
                    else -> emptyList()
                }
            return all.keys.associateWith(::layersOf)
        }

        /** Writes the [layers] of each picture, once the ones that are equal in several. */
        fun writeLayers(directory: File, layers: Map<String, JsonArray>) {
            val written: MutableMap<JsonArray, String> = mutableMapOf()
            val lines: List<String> =
                layers.toSortedMap().map { (path, list) ->
                    val same: String? = written[list]
                    if (same == null) written[list] = path
                    "${JsonPrimitive(path)}: ${same?.let(::JsonPrimitive) ?: list}"
                }
            directory.resolve(LayersFile).writeText(lines.joinToString(",\n", "{\n", "\n}\n"))
        }

        /** What `penpot-tests.mjs` says in its [answer], by the path of the picture. */
        fun results(answer: String): Map<String, PenpotTestResult> =
            (Json.parseToJsonElement(answer) as JsonArray)
                .filterIsInstance<JsonObject>()
                .associate { picture ->
                    picture.string("path").orEmpty() to
                        PenpotTestResult(
                            isEqual = picture.flag("isEqual") == true,
                            difference = picture.double("difference") ?: 0.0,
                            isIdentical = picture.flag("isIdentical") == true,
                            error = picture.string("error"),
                        )
                }
    }
}
