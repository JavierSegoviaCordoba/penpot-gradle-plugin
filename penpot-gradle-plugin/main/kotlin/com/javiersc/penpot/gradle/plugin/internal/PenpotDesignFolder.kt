package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The design as `penpotDownload` leaves it in [directory], which every other task reads: a JSON for
 * each Penpot file, as Penpot gives it, the list of them in `files.json`, their images, each one
 * with its Penpot id as its name, and the fonts that `penpot-cli` paints their pictures with.
 */
internal class PenpotDesignFolder(val directory: File) {

    /** A Penpot file of the design, whose JSON is [file], from the directory. */
    data class Entry(
        val id: String,
        val name: String,
        val file: String,
        /** The ids of the libraries that it has linked. */
        val libraries: List<String> = emptyList(),
    )

    val list: File = directory.resolve(FilesFile)

    val images: File = directory.resolve(ImagesDirectory)

    val fonts: File = directory.resolve(FontsDirectory)

    /** The files of the design, empty if it isn't downloaded. */
    fun entries(): List<Entry> {
        if (!list.exists()) return emptyList()
        return Json.parseToJsonElement(list.readText())
            .asArray(FilesFile)
            .filterIsInstance<JsonObject>()
            .map { file ->
                Entry(
                    id = file.string("id").orEmpty(),
                    name = file.string("name").orEmpty(),
                    file = file.string("file").orEmpty(),
                    libraries = file.strings("libraries"),
                )
            }
    }

    /** If the files of all the [ids] are here, and only them. */
    fun has(ids: Collection<String>): Boolean {
        val entries: List<Entry> = entries()
        return entries.isNotEmpty() &&
            entries.map(Entry::id).toSet() == ids.toSet() &&
            entries.all { directory.resolve(it.file).exists() }
    }

    fun jsonFile(id: String): File = directory.resolve("$id.json")

    /** The files of the [ids], with what the generation reads of them: see [PenpotDesignReader]. */
    fun files(
        ids: Collection<String>,
        work: PenpotWork = PenpotWork.InOrder,
    ): Map<String, JsonObject> {
        val reader = PenpotDesignReader()
        val all: List<String> = ids.distinct()
        val files: List<JsonObject> =
            work.each(all) { id ->
                val file: File = jsonFile(id)
                if (!file.exists()) penpotFail("The Penpot file $id isn't in $directory")
                reader.read(file).asObject("the Penpot file $id")
            }
        return all.zip(files).toMap()
    }

    fun imageFile(id: String): File = images.resolve(id)

    /** The bytes of the image [id]. */
    fun image(id: String): ByteArray {
        val file: File = imageFile(id)
        if (!file.exists()) penpotFail("The image $id of the design isn't in $images")
        return file.readBytes()
    }

    /** Writes the list of the [entries], only if it is another one. */
    fun write(entries: List<Entry>) {
        val lines: List<JsonElement> = entries.map { entry ->
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive(entry.id),
                    "name" to JsonPrimitive(entry.name),
                    "file" to JsonPrimitive(entry.file),
                    "libraries" to JsonArray(entry.libraries.map(::JsonPrimitive)),
                )
            )
        }
        val text: String = JsonArray(lines).toString()
        directory.mkdirs()
        if (!list.exists() || list.readText() != text) list.writeText(text)
    }

    companion object {

        const val FilesFile: String = "files.json"

        const val ImagesDirectory: String = "images"

        /** `penpot-cli` names what is in it. */
        const val FontsDirectory: String = "fonts"

        /** The ids of the images that the layers of a [file] have, wherever they are. */
        fun imagesOf(file: JsonElement): Set<String> {
            val ids: MutableSet<String> = sortedSetOf()
            fun visit(element: JsonElement) {
                when (element) {
                    is JsonObject -> {
                        if ("mtype" in element) element.string("id")?.let(ids::add)
                        element.values.forEach(::visit)
                    }
                    is JsonArray -> element.forEach(::visit)
                    is JsonPrimitive -> Unit
                }
            }
            visit(file)
            return ids
        }
    }
}
