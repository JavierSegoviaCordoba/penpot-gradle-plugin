package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenPicture
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestReport
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import com.javiersc.penpot.gradle.plugin.internal.boardIds
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.double
import com.javiersc.penpot.gradle.plugin.internal.mainIds
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

/**
 * Paints the pictures that `penpotTest` compares with, by Penpot's own code with `penpot-cli`, from
 * the design that is downloaded.
 */
@CacheableTask
public abstract class PenpotSnapshotsTask
@Inject
constructor(private val execOperations: ExecOperations) : DefaultTask(), PenpotCliTask {

    init {
        group = PenpotGroup
        description = "Paints the pictures of Penpot that the tests compare with"
    }

    /** The design, as `penpotDownload` leaves it. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val designDirectory: DirectoryProperty

    /** The id of the Penpot file with the tokens and the components. */
    @get:Input public abstract val fileId: Property<String>

    /** The pictures that the tests need, which `penpotGenerateTests` lists. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val pictureList: RegularFileProperty

    /** The pictures, their list in `index.json`, and where their layers are in `layers.json`. */
    @get:OutputDirectory public abstract val directory: DirectoryProperty

    @TaskAction
    public fun run() {
        val list: String = pictureList.get().asFile.readText()
        val all: List<JsonObject> =
            (Json.parseToJsonElement(list) as JsonArray).filterIsInstance<JsonObject>()
        val work: File = temporaryDir
        work.deleteRecursively()
        work.mkdirs()
        val painted: MutableMap<String, File> = sortedMapOf()
        val (screens: List<JsonObject>, others: List<JsonObject>) =
            all.partition { it.string("screen") != null }
        val (tokens: List<JsonObject>, copies: List<JsonObject>) =
            others.partition { it.child("board") != null }
        tokens.groupBy(::Look).forEach { (look, some) -> paintBoards(work, look, some, painted) }
        val folder = PenpotDesignFolder(designDirectory.get().asFile)
        if (copies.isNotEmpty()) {
            val library = Json.parseToJsonElement(folder.json(fileId.get())) as JsonObject
            val ids: Map<Pair<String, Map<String, String>>, String> =
                PenpotScreensExtractor.mainIds(library)
            copies.groupBy(::Look).forEach { (look, some) ->
                paintMains(work, look, some, ids, painted)
            }
        }
        if (screens.isNotEmpty()) paintScreens(work, folder, screens, painted)

        val directory: File = directory.get().asFile
        directory.deleteRecursively()
        directory.mkdirs()
        val layers: MutableMap<String, JsonArray> = mutableMapOf()
        painted.forEach { (path, picture) ->
            // Where each layer is, so the page can say which one is different
            val boxes: File = picture.resolveSibling("${picture.nameWithoutExtension}.json")
            if (boxes.exists()) {
                layers[path] = Json.parseToJsonElement(boxes.readText()) as JsonArray
            }
            picture.copyTo(directory.resolve(path))
        }
        directory.resolve(IndexFile).writeText(list)
        PenpotTestReport.writeLayers(directory, layers)
        work.deleteRecursively()
        logger.lifecycle("Pictures of Penpot: ${painted.size}")
    }

    /** The boards of the [screens], each one in the file that has it. */
    private fun paintScreens(
        work: File,
        folder: PenpotDesignFolder,
        screens: List<JsonObject>,
        painted: MutableMap<String, File>,
    ) {
        fun board(screen: JsonObject): Pair<String, String> =
            screen.string("screen").orEmpty() to screen.string("width").orEmpty()
        // Penpot Blueprint can say the name and the width of a board, which its own name doesn't
        val design: BlueprintDesign =
            BlueprintDesign.read(folder.entries().map { it.id }.associateWith(folder::file))
        val files: Map<String, Map<Pair<String, String>, String>> =
            design.files
                .filterKeys { it != fileId.get() }
                .mapValues { (_, file) -> PenpotScreensExtractor.boardIds(file) }
        val byFile: Map<String, List<JsonObject>> = screens.groupBy { screen ->
            files.entries.firstOrNull { board(screen) in it.value }?.key
                ?: throw GradleException(
                    "The board `${screen.string("screen")} [${screen.string("width")}]` isn't in " +
                        "the design"
                )
        }
        byFile.forEach { (file, some) ->
            some.groupBy(::Look).forEach { (look, pictures) ->
                val byId: Map<String, JsonObject> = pictures.associateBy {
                    files.getValue(file).getValue(board(it))
                }
                // With a little room around, the shadow of a board is in the corners that it rounds
                val options: List<String> =
                    listOf("--whole-pixels", "--layers", "--around", "$Room") +
                        if (look.background.isEmpty()) emptyList()
                        else listOf("--back", look.background)
                paintById(work, file, look, byId, options, painted)
            }
        }
        screens.forEach { finishScreen(painted.getValue(it.string("path").orEmpty()), it) }
    }

    /** What the pictures of a run of the program have in common. */
    private data class Look(
        val kind: String,
        val themes: List<String>,
        val background: String,
        val scale: Double,
        val margin: Int,
    ) {
        constructor(
            picture: JsonObject
        ) : this(
            kind = picture.kind,
            themes = picture.strings("themes"),
            background = picture.string("background").orEmpty(),
            scale = picture.double("scale") ?: 1.0,
            margin = picture.double("margin")?.toInt() ?: 0,
        )

        /** The options of the program. */
        val options: List<String> =
            listOf("--scale", scale.toBigDecimal().stripTrailingZeros().toPlainString()) +
                if (themes.isEmpty()) emptyList() else listOf("--theme", themes.joinToString(","))
    }

    /** The boards that are in no file, as the ones of the tokens. */
    private fun paintBoards(
        work: File,
        look: Look,
        pictures: List<JsonObject>,
        painted: MutableMap<String, File>,
    ) {
        val out: File = work.resolve("${look.kind}-${work.list().orEmpty().size}")
        out.mkdirs()
        val boards: File = out.resolve("boards.json")
        val named: Map<String, JsonObject> =
            pictures.withIndex().associate { (index, picture) -> "board-$index" to picture }
        boards.writeText(
            JsonArray(
                    named.map { (name, picture) ->
                        JsonObject(
                            picture.child("board").orEmpty() + ("name" to JsonPrimitive(name))
                        )
                    }
                )
                .toString()
        )
        paint(out, fileId.get(), look.options + listOf("--boards", boards.absolutePath))
        collect(out, named, painted) { it.substringBefore(".") }
    }

    /** The mains of the components of the file, by their [ids]. */
    private fun paintMains(
        work: File,
        look: Look,
        pictures: List<JsonObject>,
        ids: Map<Pair<String, Map<String, String>>, String>,
        painted: MutableMap<String, File>,
    ) {
        // The name of a component has no marks in the pictures
        val clean: Map<Pair<String, Map<String, String>>, String> =
            ids.mapKeys { (key, _) -> key.first.substringBefore(" @").trim() to key.second } + ids
        val byId: Map<String, JsonObject> = pictures.associateBy { picture ->
            val name: String = picture.string("component").orEmpty()
            val values: JsonObject = picture.child("properties") ?: JsonObject(emptyMap())
            clean[name to values.keys.associateWith { values.string(it).orEmpty() }]
                ?: throw GradleException("`$name` (${picture.string("label")}) isn't in the design")
        }
        val around: List<String> =
            // The app places its layers in whole pixels, as every screen
            listOf("--around", "${look.margin}", "--back", look.background, "--whole-pixels") +
                listOf("--layers") +
                // The shadow of the board of a drawing is of its place in the file
                if (look.kind == PenpotTestCode.Assets) listOf("--only-board") else emptyList()
        paintById(work, fileId.get(), look, byId, around, painted)
    }

    /** Leaves the picture of a screen as the app draws it, see [PenpotScreenPicture]. */
    private fun finishScreen(file: File, picture: JsonObject) {
        val scale: Double = picture.double("scale") ?: 1.0
        val (top: Int, bottom: Int) =
            listOf("statusBar", "navigationBar").map {
                ((picture.double(it) ?: 0.0) * scale).roundToInt()
            }
        val room: Int = (Room * scale).roundToInt()
        val size: List<Int> =
            (picture["pixels"] as? JsonArray)
                ?.map { (it as JsonPrimitive).content.toInt() }
                .orEmpty()
        val background: Color? =
            picture.string("background")?.removePrefix("#")?.toIntOrNull(16)?.let(::Color)
        val image: BufferedImage =
            PenpotScreenPicture.finish(
                drawn = ImageIO.read(file),
                room = room,
                size = if (size.size == 2) size[0] to size[1] else null,
                background = background,
                top = top,
                bottom = bottom,
            )
        ImageIO.write(image, "png", file)
        // The boxes of the layers are of the board, not of the room around it
        val boxes: File = file.resolveSibling("${file.nameWithoutExtension}.json")
        if (boxes.exists()) {
            val moved: List<JsonElement> =
                (Json.parseToJsonElement(boxes.readText()) as JsonArray).map { layer ->
                    JsonObject(
                        (layer as JsonObject).mapValues { (key, value) ->
                            val at: Int? = (value as? JsonPrimitive)?.intOrNull
                            if ((key == "x" || key == "y") && at != null) JsonPrimitive(at - room)
                            else value
                        }
                    )
                }
            boxes.writeText(JsonArray(moved).toString())
        }
    }

    private fun paintById(
        work: File,
        file: String,
        look: Look,
        byId: Map<String, JsonObject>,
        options: List<String>,
        painted: MutableMap<String, File>,
    ) {
        // The program names a picture with the end of its id, so the ones with the same end go in
        // different runs
        val groups: MutableList<MutableMap<String, JsonObject>> = mutableListOf()
        byId.forEach { (id, picture) ->
            val end: String = id.takeLast(IdEnd)
            val group: MutableMap<String, JsonObject> =
                groups.firstOrNull {
                    it.size < IdsOfRun && it.keys.none { key -> key.endsWith(end) }
                } ?: mutableMapOf<String, JsonObject>().also(groups::add)
            group[id] = picture
        }
        groups.forEach { group ->
            val out: File = work.resolve("${look.kind}-${work.list().orEmpty().size}")
            out.mkdirs()
            paint(out, file, group.keys.toList() + look.options + options)
            collect(out, group.mapKeys { it.key.takeLast(IdEnd) }, painted) { name ->
                name.split(".").first { part -> group.keys.any { it.endsWith(part) } }
            }
        }
    }

    /** The pictures of [out] by the path that they have in the tests. */
    private fun collect(
        out: File,
        pictures: Map<String, JsonObject>,
        painted: MutableMap<String, File>,
        key: (String) -> String,
    ) {
        val files: Map<String, File> =
            out.listFiles { file -> file.extension == "png" }
                .orEmpty()
                .associateBy {
                    key(it.name)
                }
        pictures.forEach { (name, picture) ->
            val path: String = picture.string("path").orEmpty()
            painted[path] =
                files[name] ?: throw GradleException("penpot-cli didn't paint the picture `$path`")
        }
    }

    private fun paint(out: File, file: String, arguments: List<String>) {
        penpotCli(
            execOperations,
            listOf("picture", file) +
                arguments +
                listOf("--design", designDirectory.get().asFile.absolutePath) +
                listOf("--out", out.absolutePath),
        )
    }

    public companion object {
        public const val NAME: String = "penpotSnapshots"

        /** The list of the pictures. */
        internal const val IndexFile: String = "index.json"

        /** The kind of a picture, as `components`. */
        private val JsonObject.kind: String
            get() = string("path").orEmpty().substringBefore("/")

        /** What the name of a picture has of its id. */
        private const val IdEnd: Int = 6

        /** The room around a board, in units, so that its shadow is painted in the corners. */
        private const val Room: Int = 1

        /** So the command isn't longer than what Windows allows. */
        private const val IdsOfRun: Int = 240
    }
}
