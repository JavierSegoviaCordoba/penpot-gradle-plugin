package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.GradleException
import org.gradle.api.logging.Logger

/**
 * Brings the files of a design into [folder], only the ones that have changed since the last time:
 * [stateFile] has the `ETag` of each one, which Penpot compares without reading the file. The files
 * are written once all of them are there, so a download that fails leaves the last design.
 */
internal class PenpotDownloader(
    private val folder: PenpotDesignFolder,
    private val stateFile: File,
    private val temporary: File,
    private val server: String,
    private val logger: Logger,
) {

    /** What is known of a file that is in the folder. */
    private class Known(val name: String, val etag: String?, val images: Set<String>)

    /**
     * The files as they are in Penpot now, or as they were in the version named [version]. It gives
     * if some of them has changed since the last time.
     */
    fun download(client: PenpotClient, ids: List<String>, version: String?): Boolean {
        val before: Map<String, Known> = if (version == null) known() else emptyMap()
        temporary.deleteRecursively()
        temporary.mkdirs()
        val versions: Map<String, String> =
            version?.let { versionIds(client, ids, it) }.orEmpty()
        val after: Map<String, Known> = ids.associateWith { id ->
            val old: Known? = before[id]
            val file: PenpotDownloadedFile =
                versions[id]?.let { PenpotDownloadedFile(client.fileVersion(id, it), null) }
                    ?: client.file(id, old?.etag)
                    // Penpot only says that it is the same one to who has it
                    ?: return@associateWith checkNotNull(old)
            temporary.resolve("$id.json").writeText(file.json)
            val root: JsonObject =
                Json.parseToJsonElement(file.json).asObject("the Penpot file $id")
            val images: Set<String> =
                PenpotDesignFolder.imagesOf(root["data"] ?: JsonObject(emptyMap()))
                    .filter { image -> downloadImage(client, image) }
                    .toSet()
            val name: String = root.string("name").orEmpty()
            val which: String = version?.let { "version `$it`" } ?: "revision ${root.string("revn")}"
            logger.lifecycle("Penpot file `$name`: $which")
            Known(name, file.etag, images)
        }
        // A file can link another library without a change in its `ETag`
        val libraries: Map<String, List<String>> = ids.associateWith(client::libraries)
        store(after, libraries)
        write(version, after)
        return after.any { (id, known) -> known !== before[id] }
    }

    /**
     * Downloads an image, or says that Penpot doesn't have it. An image never changes, so the ones
     * that are there aren't asked for again.
     */
    private fun downloadImage(client: PenpotClient, id: String): Boolean {
        val file: File = temporary.resolve(PenpotDesignFolder.ImagesDirectory).resolve(id)
        if (file.exists() || folder.imageFile(id).exists()) return true
        val bytes: ByteArray =
            try {
                client.media(id)
            } catch (exception: PenpotAnswerException) {
                if (exception.status != NotFound) throw exception
                logger.warn("w: Penpot: a layer has the image $id, which isn't in Penpot any more")
                return false
            }
        file.parentFile.mkdirs()
        file.writeBytes(bytes)
        return true
    }

    /** The id of the version named [version] of each file: all of them need it, and only one. */
    private fun versionIds(
        client: PenpotClient,
        ids: List<String>,
        version: String,
    ): Map<String, String> =
        ids.associateWith { id ->
            val same: List<PenpotFileVersion> =
                client.versions(id).filter { it.label == version }
            if (same.size > 1) {
                throw GradleException(
                    "The Penpot file $id has ${same.size} versions named `$version`: rename the " +
                        "ones that aren't it in the history of the file"
                )
            }
            same.singleOrNull()?.id
                ?: throw GradleException("The Penpot file $id has no version named `$version`")
        }

    private fun store(files: Map<String, Known>, libraries: Map<String, List<String>>) {
        folder.directory.mkdirs()
        temporary
            .walk()
            .filter(File::isFile)
            .toList()
            .forEach { file ->
                val target: File = folder.directory.resolve(file.relativeTo(temporary))
                target.parentFile.mkdirs()
                Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        folder.write(
            files.map { (id, known) ->
                PenpotDesignFolder.Entry(
                    id = id,
                    name = known.name,
                    file = "$id.json",
                    libraries = libraries.getValue(id),
                )
            }
        )
        // What the design doesn't have any more
        val wanted: Set<File> =
            files.keys.map(folder::jsonFile).toSet() +
                files.values.flatMap { it.images }.map(folder::imageFile) +
                folder.list
        folder.directory
            .walk()
            .filter { it.isFile && it !in wanted && !it.startsWith(folder.fonts) }
            .toList()
            .forEach(File::delete)
    }

    /** The files that the last download left, without a fixed version. */
    private fun known(): Map<String, Known> {
        val state: JsonObject = state() ?: return emptyMap()
        if (state.string(Server) != server || state.string(Version) != null) return emptyMap()
        val files: JsonObject = state.child(FilesKey) ?: return emptyMap()
        return files.keys
            .associateWith { id ->
                val file: JsonObject = files.child(id) ?: JsonObject(emptyMap())
                Known(
                    name = file.string("name").orEmpty(),
                    etag = file.string("etag"),
                    images = file.strings("images").toSet(),
                )
            }
            .filter { (id, known) ->
                folder.jsonFile(id).exists() && known.images.all { folder.imageFile(it).exists() }
            }
    }

    /** If the folder has the [ids] of the last download, which was of this [version]. */
    fun isUsable(ids: List<String>, version: String?): Boolean {
        val state: JsonObject = state() ?: return false
        return folder.has(ids) && state.string(Server) == server && state.string(Version) == version
    }

    private fun state(): JsonObject? =
        stateFile
            .takeIf(File::exists)
            ?.let { Json.parseToJsonElement(it.readText()) as? JsonObject }

    private fun write(version: String?, files: Map<String, Known>) {
        val state: Map<String, JsonElement> =
            mapOf(
                Server to JsonPrimitive(server),
                Version to JsonPrimitive(version),
                FilesKey to
                    JsonObject(
                        files.mapValues { (_, known) ->
                            JsonObject(
                                mapOf(
                                    "name" to JsonPrimitive(known.name),
                                    "etag" to JsonPrimitive(known.etag),
                                    "images" to JsonArray(known.images.map(::JsonPrimitive)),
                                )
                            )
                        }
                    ),
            )
        stateFile.parentFile.mkdirs()
        stateFile.writeText(JsonObject(state).toString())
    }

    private companion object {
        const val Server: String = "server"
        const val Version: String = "version"
        const val FilesKey: String = "files"
        const val NotFound: Int = 404
    }
}
