package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotProgramLines
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestReport
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestResult
import com.javiersc.penpot.gradle.plugin.internal.string
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations

/**
 * Compares what Compose draws with the pictures of Penpot, all of them or the ones of `--tests`,
 * writes the page that shows them, and fails if some isn't as in Penpot. It draws with Compose for
 * web in Node, without a browser, so its pixels are the same in every system.
 */
@CacheableTask
public abstract class PenpotTestTask
@Inject
constructor(private val execOperations: ExecOperations) : DefaultTask() {

    init {
        group = PenpotGroup
        description = "Compares what Compose draws with the pictures of Penpot"
    }

    /** The compiled program that `penpotGenerateTests` generates, with Skia and the resources. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val programDirectory: DirectoryProperty

    /** The file of [programDirectory] that runs, as `sample-penpotTest.mjs`. */
    @get:Input public abstract val programFile: Property<String>

    /** The directories with the resources of the code that the program draws, as its fonts. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val resources: ConfigurableFileCollection

    /** The pictures of Penpot, as `penpotSnapshots` leaves them. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val snapshotsDirectory: DirectoryProperty

    /** The path of Node, which the Kotlin plugin downloads. */
    @get:Internal public abstract val node: Property<String>

    @get:Input public abstract val nodeVersion: Property<String>

    /** The part of the pixels that can be different, as 0.0002. */
    @get:Input public abstract val threshold: Property<Double>

    /** The tests to run, as `*InputsTag*`; all of them if it is empty. */
    @get:Input public abstract val tests: ListProperty<String>

    @Option(option = "tests", description = "Runs only the tests of this name, as *InputsTag*")
    public fun setTestPatterns(patterns: List<String>) {
        tests.set(patterns)
    }

    /** The page, with the pictures of Penpot and of the app, and `results.json`. */
    @get:OutputDirectory public abstract val reportDirectory: DirectoryProperty

    @TaskAction
    public fun run() {
        val snapshots: File = snapshotsDirectory.get().asFile
        val chosen: List<JsonObject> = chosen(snapshots.resolve(PenpotSnapshotsTask.IndexFile))
        val work: File = temporaryDir
        work.deleteRecursively()
        work.mkdirs()
        val app: File = work.resolve("app")
        val results: Map<String, PenpotTestResult> = draw(chosen, snapshots, app, work)

        val report: File = reportDirectory.get().asFile
        val page: File =
            PenpotTestReport(pictures = snapshots, app = app, output = report)
                .write(tested = chosen, results = results)
        val all = JsonObject(results.toSortedMap().mapValues { (_, result) -> json(result) })
        report.resolve("results.json").writeText(all.toString())
        app.deleteRecursively()

        val equal: Int = results.values.count(PenpotTestResult::isEqual)
        val broken: Map<String, PenpotTestResult> = results.filterValues { it.error != null }
        val address: String = page.toURI().toString().replace("file:/", "file:///")
        logger.lifecycle("Penpot tests: $equal of ${chosen.size} are as in Penpot. $address")
        if (equal == chosen.size) return
        val notDrawn: String =
            broken.entries.firstOrNull()?.let { (path, result) ->
                "\n${broken.size} of them aren't drawn, as $path: ${result.error}"
            } ?: ""
        throw GradleException(
            "${chosen.size - equal} of ${chosen.size} pictures aren't as in Penpot: " +
                "$address$notDrawn"
        )
    }

    /** The pictures of [index] whose test is one of [tests]. */
    private fun chosen(index: File): List<JsonObject> {
        val patterns: List<Regex> =
            tests.get().map { pattern ->
                Regex(pattern.split("*").joinToString(".*") { Regex.escape(it) })
            }
        val chosen: List<JsonObject> =
            (Json.parseToJsonElement(index.readText()) as JsonArray)
                .filterIsInstance<JsonObject>()
                .filter { picture ->
                    val test: String = picture.string("test").orEmpty()
                    val names: List<String> = listOf(test, test.substringAfterLast("."))
                    patterns.isEmpty() || patterns.any { names.any(it::matches) }
                }
        if (chosen.isEmpty() && patterns.isNotEmpty()) {
            throw GradleException("There is no Penpot test like ${tests.get()}")
        }
        return chosen
    }

    /** Draws and compares the [chosen] pictures, in several processes, and gives their results. */
    private fun draw(
        chosen: List<JsonObject>,
        snapshots: File,
        app: File,
        work: File,
    ): Map<String, PenpotTestResult> {
        if (chosen.isEmpty()) return emptyMap()
        val loader: File = work.resolve(Loader)
        for (name in listOf(Loader) + LoaderParts) {
            val code =
                checkNotNull(PenpotTestReport::class.java.getResource(name)) {
                    "`$name` isn't in the plugin"
                }
            work.resolve(name).writeBytes(code.readBytes())
        }
        val processes: Int =
            minOf(
                Runtime.getRuntime().availableProcessors().coerceIn(1, MaxProcesses),
                (chosen.size / PicturesOfProcess).coerceAtLeast(1),
            )
        val groups: List<List<JsonObject>> =
            chosen.withIndex().groupBy({ it.index % processes }, { it.value }).values.toList()
        // What each process draws now, to know which one doesn't end
        val drawing: Array<String?> = arrayOfNulls(groups.size)
        val started = AtomicInteger()
        val executor: ExecutorService = Executors.newFixedThreadPool(groups.size)
        return try {
            groups
                .mapIndexed { index, group ->
                    val directory: File = work.resolve("$index").apply(File::mkdirs)
                    executor.submit<Map<String, PenpotTestResult>> {
                        drawGroup(group, snapshots, app, directory, loader) { path ->
                            drawing[index] = path
                            val count: Int = started.incrementAndGet()
                            if (count % PicturesOfNews == 0) {
                                logger.lifecycle("Penpot tests: $count of ${chosen.size}")
                            }
                        }
                    }
                }
                .map { it.get() }
                .reduce { all, some -> all + some }
        } catch (exception: InterruptedException) {
            logger.error("Penpot tests: it was drawing ${drawing.filterNotNull().joinToString()}")
            throw exception
        } finally {
            executor.shutdownNow()
        }
    }

    private fun drawGroup(
        group: List<JsonObject>,
        snapshots: File,
        app: File,
        work: File,
        loader: File,
        draws: (path: String) -> Unit,
    ): Map<String, PenpotTestResult> {
        val answer: File = work.resolve("results.json")
        val request: File = work.resolve("request.json")
        val program: File = programDirectory.get().asFile.resolve(programFile.get())
        val content =
            JsonObject(
                mapOf(
                    "program" to JsonPrimitive(program.absolutePath),
                    "resources" to JsonArray(resources.map { JsonPrimitive(it.absolutePath) }),
                    "pictures" to JsonPrimitive(snapshots.absolutePath),
                    "app" to JsonPrimitive(app.absolutePath),
                    "results" to JsonPrimitive(answer.absolutePath),
                    "threshold" to JsonPrimitive(threshold.get()),
                    "cases" to JsonArray(group.map(::case)),
                )
            )
        request.writeText(content.toString())
        val output = PenpotProgramLines { line ->
            if (line.startsWith(Draws)) draws(line.removePrefix(Draws)) else logger.info(line)
        }
        val result = execOperations.exec { spec ->
            spec.commandLine(node.get(), "--expose-gc", loader.absolutePath, request.absolutePath)
            // The dates and the numbers are the same in every computer
            spec.environment("TZ", "UTC")
            spec.environment("LC_ALL", "en_US.UTF-8")
            spec.standardOutput = output
            spec.errorOutput = output
            spec.isIgnoreExitValue = true
        }
        if (result.exitValue != 0 || !answer.exists()) {
            throw GradleException(
                "Node ended with ${result.exitValue} while it drew the design:\n" +
                    output.text.takeLast(LogEnd)
            )
        }
        val results: Map<String, PenpotTestResult> = PenpotTestReport.results(answer.readText())
        return group.associate { picture ->
            val path: String = picture.string("path").orEmpty()
            path to (results[path] ?: PenpotTestResult(isEqual = false, error = "it has no result"))
        }
    }

    /** What the program needs of a [picture]. */
    private fun case(picture: JsonObject): JsonObject =
        JsonObject(
            mapOf(
                "path" to picture.getValue("path"),
                "kind" to JsonPrimitive(picture.string("path").orEmpty().substringBefore("/")),
                "sample" to picture.getValue("sample"),
                "width" to JsonPrimitive(picture.string("width") ?: "wide"),
                "theme" to (picture["theme"] ?: JsonNull),
            )
        )

    private fun json(result: PenpotTestResult): JsonObject =
        JsonObject(
            mapOf(
                "isEqual" to JsonPrimitive(result.isEqual),
                "difference" to JsonPrimitive(result.difference),
                "error" to JsonPrimitive(result.error),
            )
        )

    public companion object {
        public const val NAME: String = "penpotTest"

        /** What runs the program without a browser. */
        private const val Loader: String = "penpot-tests.mjs"

        /** What [Loader] imports. */
        private val LoaderParts: List<String> = listOf("penpot-compare.mjs", "penpot-png.mjs")

        /** How [Loader] says the picture that it starts to draw. */
        private const val Draws: String = "draws "

        /** How often it says how many are drawn. */
        private const val PicturesOfNews: Int = 200

        /** With more, the disk and the memory take what they save. */
        private const val MaxProcesses: Int = 6

        /** With fewer pictures, to start another process takes longer than to draw them. */
        private const val PicturesOfProcess: Int = 40

        private const val LogEnd: Int = 3_000
    }
}
