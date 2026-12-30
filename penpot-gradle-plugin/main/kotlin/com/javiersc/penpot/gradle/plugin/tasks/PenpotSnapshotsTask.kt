package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenPicture
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestReport
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import com.javiersc.penpot.gradle.plugin.internal.boardIds
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliPicture
import com.javiersc.penpot.gradle.plugin.internal.cli.CliPictureLayer
import com.javiersc.penpot.gradle.plugin.internal.cli.CliPicturesOutcome
import com.javiersc.penpot.gradle.plugin.internal.cli.CliTheme
import com.javiersc.penpot.gradle.plugin.internal.cli.text
import com.javiersc.penpot.gradle.plugin.internal.double
import com.javiersc.penpot.gradle.plugin.internal.mainIds
import com.javiersc.penpot.gradle.plugin.internal.string
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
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
        val painted: MutableMap<String, Painted> = sortedMapOf()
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
        painted.forEach { (path, picture) -> picture.file.copyTo(directory.resolve(path)) }
        directory.resolve(IndexFile).writeText(list)
        // Where each layer is, so the page can say which one is different
        PenpotTestReport.writeLayers(directory, painted.mapValues { it.value.layers })
        work.deleteRecursively()
        logger.lifecycle("Pictures of Penpot: ${painted.size}")
    }

    /** The boards of the [screens], each one in the file that has it. */
    private fun paintScreens(
        work: File,
        folder: PenpotDesignFolder,
        screens: List<JsonObject>,
        painted: MutableMap<String, Painted>,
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
                    listOf("--whole-pixels", "--around", "$Room") +
                        if (look.background.isEmpty()) emptyList()
                        else listOf("--back", look.background)
                paintById(work, file, look, byId, options, painted)
            }
        }
        screens.forEach { screen ->
            painted.computeIfPresent(screen.string("path").orEmpty()) { _, picture ->
                finishScreen(picture, screen)
            }
        }
    }

    /** A picture that is painted, and where its layers are. */
    private class Painted(val file: File, val layers: List<CliPictureLayer>)

    /** What the pictures of a run of the program have in common. */
    private data class Look(
        val kind: String,
        val themes: List<CliTheme>,
        val background: String,
        val scale: Double,
        val margin: Int,
    ) {
        constructor(
            picture: JsonObject
        ) : this(
            kind = picture.kind,
            themes = Json.decodeFromJsonElement(picture.getValue("combination")),
            background = picture.string("background").orEmpty(),
            scale = picture.double("scale") ?: 1.0,
            margin = picture.double("margin")?.toInt() ?: 0,
        )

        /** The options of the program, whose list of themes is left in [out]. */
        fun options(out: File): List<String> {
            val scale: String = scale.toBigDecimal().stripTrailingZeros().toPlainString()
            if (themes.isEmpty()) return listOf("--scale", scale)
            val file: File = out.resolve("themes.json")
            file.writeText(Json.encodeToString(listOf(themes)))
            return listOf("--scale", scale, "--themes", file.absolutePath)
        }
    }

    /** The boards that are in no file, as the ones of the tokens. */
    private fun paintBoards(
        work: File,
        look: Look,
        pictures: List<JsonObject>,
        painted: MutableMap<String, Painted>,
    ) {
        val out: File = outOf(work, look)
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
        val pictures: List<CliPicture> =
            paint(
                out,
                fileId.get(),
                look.options(out) + listOf("--boards", boards.absolutePath),
            )
        collect(out, named, pictures.associateBy { it.board.name }, painted)
    }

    /** The mains of the components of the file, by their [ids]. */
    private fun paintMains(
        work: File,
        look: Look,
        pictures: List<JsonObject>,
        ids: Map<Pair<String, Map<String, String>>, String>,
        painted: MutableMap<String, Painted>,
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
                // The shadow of the board of a drawing is of its place in the file
                if (look.kind == PenpotTestCode.Assets) listOf("--only-board") else emptyList()
        paintById(work, fileId.get(), look, byId, around, painted)
    }

    /** Leaves the picture of a screen as the app draws it, see [PenpotScreenPicture]. */
    private fun finishScreen(painted: Painted, picture: JsonObject): Painted {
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
                drawn = ImageIO.read(painted.file),
                room = room,
                size = if (size.size == 2) size[0] to size[1] else null,
                background = background,
                top = top,
                bottom = bottom,
            )
        ImageIO.write(image, "png", painted.file)
        // The boxes of the layers are of the board, not of the room around it
        return Painted(
            file = painted.file,
            layers = painted.layers.map { it.copy(x = it.x - room, y = it.y - room) },
        )
    }

    private fun paintById(
        work: File,
        file: String,
        look: Look,
        byId: Map<String, JsonObject>,
        options: List<String>,
        painted: MutableMap<String, Painted>,
    ) {
        byId.entries.chunked(IdsOfRun).forEach { some ->
            val out: File = outOf(work, look)
            val group: Map<String, JsonObject> = some.associate { it.key to it.value }
            val pictures: List<CliPicture> =
                paint(out, file, group.keys.toList() + look.options(out) + options)
            collect(out, group, pictures.associateBy { it.board.id }, painted)
        }
    }

    /** A new directory of [work]. */
    private fun outOf(work: File, look: Look): File =
        work.resolve("${look.kind}-${work.list().orEmpty().size}").apply { mkdirs() }

    /** The [answered] pictures of [out], by the path that the ones of [asked] have in the tests. */
    private fun collect(
        out: File,
        asked: Map<String, JsonObject>,
        answered: Map<String, CliPicture>,
        painted: MutableMap<String, Painted>,
    ) {
        asked.forEach { (board, picture) ->
            val path: String = picture.string("path").orEmpty()
            val found: CliPicture =
                answered[board]
                    ?: throw GradleException("penpot-cli didn't paint the picture `$path`")
            painted[path] = Painted(out.resolve(found.path), found.layers)
        }
    }

    private fun paint(out: File, file: String, arguments: List<String>): List<CliPicture> {
        val outcome: CliPicturesOutcome =
            penpotCli(
                execOperations,
                CliCommand.Picture,
                listOf(file) +
                    arguments +
                    listOf("--design", designDirectory.get().asFile.absolutePath) +
                    listOf("--out", out.absolutePath, "--layers"),
                CliPicturesOutcome.serializer(),
            )
        return when (outcome) {
            is CliPicturesOutcome.Complete -> outcome.pictures
            is CliPicturesOutcome.Partial ->
                throw GradleException(
                    "Some pictures of Penpot aren't whole, so nothing can be compared with them:\n" +
                        outcome.problems.joinToString("\n") { "  - ${it.text}" }
                )
            is CliPicturesOutcome.Failed ->
                throw GradleException("Penpot isn't painted: ${outcome.error.text}")
        }
    }

    public companion object {
        public const val NAME: String = "penpotSnapshots"

        /** The list of the pictures. */
        internal const val IndexFile: String = "index.json"

        /** The kind of a picture, as `components`. */
        private val JsonObject.kind: String
            get() = string("path").orEmpty().substringBefore("/")

        /** The room around a board, in units, so that its shadow is painted in the corners. */
        private const val Room: Int = 1

        /** So the command isn't longer than what Windows allows. */
        private const val IdsOfRun: Int = 240
    }
}
