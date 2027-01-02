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
    private val work: PenpotWork = PenpotWork.InOrder,
) {

    /** What is known of a file that is in the folder. */
    private data class Known(
        val name: String,
        val etag: String?,
        val images: Set<String>,
        val fonts: PenpotUsedFonts,
        /** Only of one that has been downloaded now. */
        val revision: String? = null,
    )

    /**
     * The files as they are in Penpot now, or as they were in the version named [version]. It gives
     * if some of them has changed since the last time.
     */
    fun download(client: PenpotClient, ids: List<String>, version: String?): Boolean {
        val before: Map<String, Known> =
            if (version == null && state()?.string(Version) == null) known() else emptyMap()
        temporary.deleteRecursively()
        temporary.mkdirs()
        val versions: Map<String, String> = version?.let { versionIds(client, ids, it) }.orEmpty()
        val files: List<Known> =
            work.each(ids, AtOnce) { id -> bring(client, id, versions[id], before[id]) }
        val images: Set<String> = images(client, files)
        val after: Map<String, Known> =
            ids.zip(files) { id, file ->
                    val isSame: Boolean = file === before[id]
                    if (!isSame) {
                        val which: String =
                            version?.let { "version `$it`" } ?: "revision ${file.revision}"
                        logger.lifecycle("Penpot file `${file.name}`: $which")
                    }
                    id to if (isSame) file else file.copy(images = file.images intersect images)
                }
                .toMap()
        val hasChanged: Boolean = files.zip(ids).any { (file, id) -> file !== before[id] }
        // A file can link another library without a change in its `ETag`
        val libraries: Map<String, List<String>> =
            ids.zip(work.each(ids, AtOnce, client::libraries)).toMap()
        store(after, libraries)
        write(version, after)
        return hasChanged
    }

    /**
     * Brings the file [id] to [temporary], as it was in [versionId] or as it is now, or gives [old]
     * if it is still that one.
     */
    private fun bring(
        client: PenpotClient,
        id: String,
        versionId: String?,
        old: Known?,
    ): Known {
        val file: PenpotDownloadedFile =
            versionId?.let { PenpotDownloadedFile(client.fileVersion(id, it), null) }
                ?: client.file(id, old?.etag)
                // Penpot only says that it is the same one to who has it
                ?: return checkNotNull(old)
        val json: File = temporary.resolve("$id.json")
        json.writeText(file.json)
        val root: JsonObject = PenpotDesignReader().read(json).asObject("the Penpot file $id")
        return Known(
            name = root.string("name").orEmpty(),
            etag = file.etag,
            images = PenpotDesignFolder.imagesOf(root["data"] ?: JsonObject(emptyMap())),
            fonts = PenpotUsedFonts.ofFile(root),
            revision = root.string("revn"),
        )
    }

    /** Brings the images of [files] that aren't here yet, and gives the ones that there are. */
    private fun images(client: PenpotClient, files: List<Known>): Set<String> {
        val ids: List<String> = files.flatMap { it.images }.distinct()
        val areHere: List<Boolean> = work.each(ids, AtOnce) { downloadImage(client, it) }
        return ids.zip(areHere).filter { (_, isHere) -> isHere }.map { it.first }.toSet()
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
    ): Map<String, String> = ids.associateWith { id ->
        val same: List<PenpotFileVersion> = client.versions(id).filter { it.label == version }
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
        temporary.walk().filter(File::isFile).toList().forEach { file ->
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

    /** The files that the last download left. */
    private fun known(): Map<String, Known> {
        val state: JsonObject = state() ?: return emptyMap()
        if (state.string(Server) != server) return emptyMap()
        val files: JsonObject = state.child(FilesKey) ?: return emptyMap()
        return files.keys
            .associateWith { id ->
                val file: JsonObject = files.child(id) ?: JsonObject(emptyMap())
                Known(
                    name = file.string("name").orEmpty(),
                    etag = file.string("etag"),
                    images = file.strings("images").toSet(),
                    fonts =
                        file.child(FontsKey)?.let(PenpotUsedFonts::of)
                            // The state is of a version of the plugin that didn't keep them
                            ?: PenpotUsedFonts.ofFile(
                                Json.parseToJsonElement(folder.jsonFile(id).readText())
                            ),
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

    /**
     * If the design needs fonts that weren't there when [fontsAreHere] was said. Bringing them
     * reads the whole design again, and they are nearly always the same ones. What somebody uploads
     * to Penpot can change without another font in the texts, so with an uploaded one they are
     * brought whenever a file [hasChanged]. Another [cliVersion] can know other fonts.
     */
    fun needsFonts(hasChanged: Boolean, cliVersion: String?): Boolean {
        val here: JsonObject = state()?.child(FontsKey) ?: return true
        val used: PenpotUsedFonts = usedFonts()
        return !folder.fonts.exists() ||
            here.string(CliKey) != cliVersion ||
            !here.strings(FilesKey).containsAll(known().keys) ||
            !PenpotUsedFonts.of(here).has(used) ||
            hasChanged && used.hasUploaded
    }

    /** Keeps that [cliVersion] has brought all the fonts that the design needs now. */
    fun fontsAreHere(cliVersion: String?) {
        val state: JsonObject = state() ?: return
        // `penpot-cli` leaves the ones that were there
        val before: PenpotUsedFonts =
            state
                .child(FontsKey)
                ?.takeIf { it.string(CliKey) == cliVersion && folder.fonts.exists() }
                ?.let(PenpotUsedFonts::of) ?: PenpotUsedFonts.None
        val here: Map<String, JsonElement> =
            (before + usedFonts()).json() +
                (CliKey to JsonPrimitive(cliVersion)) +
                (FilesKey to JsonArray(known().keys.map(::JsonPrimitive)))
        stateFile.writeText(JsonObject(state + (FontsKey to JsonObject(here))).toString())
    }

    private fun usedFonts(): PenpotUsedFonts =
        known().values.fold(PenpotUsedFonts.None) { all, file -> all + file.fonts }

    private fun state(): JsonObject? =
        stateFile.takeIf(File::exists)?.let {
            Json.parseToJsonElement(it.readText()) as? JsonObject
        }

    private fun write(version: String?, files: Map<String, Known>) {
        val fonts: JsonObject? = state()?.takeIf { it.string(Server) == server }?.child(FontsKey)
        val state: Map<String, JsonElement> =
            fonts?.let { mapOf(FontsKey to it) }.orEmpty() +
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
                                        FontsKey to known.fonts.json(),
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

        /** The fonts that a file uses, and out of the files, the ones that the folder has. */
        const val FontsKey: String = "fonts"

        /** The version of `penpot-cli` that brought the fonts. */
        const val CliKey: String = "cli"
        const val NotFound: Int = 404

        /** How much is asked to Penpot at the same time, which can be the server of a team. */
        const val AtOnce: Int = 4
    }
}
