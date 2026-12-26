package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.FakePenpot
import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import com.javiersc.penpot.gradle.plugin.tasks.PenpotAnalyzeTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotApplyTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCheckTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCliTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTagTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotUndoTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.file.shouldExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * The tasks that look for the faults of the design, fix them in Penpot and tag it, with
 * `penpot-cli` and Penpot replaced by programs of the test.
 */
internal class PenpotFixesTasksTest : GradleProjectTest() {

    // region penpotCheck

    @Test
    fun `the check passes without faults and with only warnings 1`() {
        fixesProject {
            analysis(emptyList())
            task<PenpotCheckTask>(PenpotCheckTask.NAME).run()
            analysis(listOf(fault("home-card-tokens", warning = true)))
            task<PenpotCheckTask>(PenpotCheckTask.NAME).run()
        }
    }

    @Test
    fun `the check fails with each fault and what to do with it 1`() {
        fixesProject {
            analysis(
                listOf(
                    fault("button-color", fix = "Apply the token `color.ink`"),
                    fault("card-color", fix = "Apply the token `color.danger`", ask = true),
                    fault("icon-size", why = "Two sizes have this value"),
                    fault("link-to-other-file", file = "", layer = "Home"),
                )
            )
            val message: String =
                shouldThrow<GradleException> { task<PenpotCheckTask>(PenpotCheckTask.NAME).run() }
                    .message
                    .orEmpty()
            message.shouldContain("The Penpot design has 4 faults: file:///")
            message.shouldContain(
                "  - button-color: Library > Button / Primary > label: The color has no token " +
                    "→ Apply the token `color.ink`, with `./gradlew penpotApply`"
            )
            message.shouldContain(
                "→ you decide: Apply the token `color.danger`, with " +
                    "`./gradlew penpotApply --only=card-color`"
            )
            message.shouldContain(
                "→ by hand in Penpot, as its fix can't be written: Two sizes have this value"
            )
            message.shouldContain("  - link-to-other-file: Home: The color has no token → by hand")
        }
    }

    @Test
    fun `the check lists the first 50 faults and counts the rest 1`() {
        fixesProject {
            analysis((1..53).map { fault("fault-$it") })
            val message: String =
                shouldThrow<GradleException> { task<PenpotCheckTask>(PenpotCheckTask.NAME).run() }
                    .message
                    .orEmpty()
            message.shouldContain("The Penpot design has 53 faults")
            message.shouldContain("  - fault-50:")
            message.shouldNotContain("  - fault-51:")
            message.shouldContain("  - and 3 more, which are in the page")
        }
    }

    // endregion

    // region penpotApply

    @Test
    fun `apply writes the faults with one answer, and leaves the ones that ask and the ones by hand 1`() {
        fixesProject { cli ->
            analysis(
                listOf(
                    fault("button-color", fix = "Apply the token `color.ink`"),
                    fault("card-color", fix = "Apply the token `color.danger`", ask = true),
                    fault("icon-size", why = "Two sizes have this value", fix = "Apply a size"),
                    fault("link", fix = null),
                    fault("tag-radius", fix = "Apply the token `radius.md`"),
                )
            )
            cli.fixSays("Fixed 2. To undo it: `penpot-cli undo job-7`")
            task<PenpotApplyTask>(PenpotApplyTask.NAME).run()
            cli.calls()
                .shouldContainExactly(
                    "fix --design ${designDirectory().absolutePath} --only button-color,tag-radius"
                )
            history().entries().single().run {
                number.shouldBe(1)
                job.shouldBe("job-7")
                isUndone.shouldBe(false)
                fixes.shouldContainExactly("button-color", "tag-radius")
            }
        }
    }

    @Test
    fun `apply with only writes the ones that are named, also one that asks 1`() {
        fixesProject { cli ->
            analysis(
                listOf(
                    fault("button-color", fix = "Apply the token `color.ink`"),
                    fault("card-color", fix = "Apply the token `color.danger`", ask = true),
                )
            )
            task<PenpotApplyTask>(PenpotApplyTask.NAME).apply { only.set("card-color") }.run()
            cli.calls()
                .shouldContainExactly(
                    "fix --design ${designDirectory().absolutePath} --only card-color"
                )
            history().entries().single().fixes.shouldContainExactly("card-color")
        }
    }

    @Test
    fun `apply with only refuses a fault that doesn't exist or has to be fixed by hand 1`() {
        fixesProject { cli ->
            analysis(
                listOf(fault("icon-size", why = "Two sizes have this value", fix = "Apply a size"))
            )
            fun apply(only: String): String =
                shouldThrow<GradleException> {
                        task<PenpotApplyTask>(PenpotApplyTask.NAME)
                            .apply { this.only.set(only) }
                            .run()
                    }
                    .message
                    .orEmpty()
            apply("nothing").shouldBe("The design has no fault named `nothing`")
            apply("icon-size")
                .shouldBe(
                    "`icon-size` has to be fixed by hand in Penpot: Two sizes have this value"
                )
            cli.calls().shouldBeEmpty()
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply refuses a fixed version of the design 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", fix = "Apply the token `color.ink`")))
            val apply = task<PenpotApplyTask>(PenpotApplyTask.NAME)
            apply.version.set("1.4.0")
            shouldThrow<GradleException> { apply.run() }
                .message
                .orEmpty()
                .shouldContain("The design is the version `1.4.0`, which can't be changed")
            cli.calls().shouldBeEmpty()
        }
    }

    @Test
    fun `apply writes nothing and keeps no history if penpot-cli fails 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", fix = "Apply the token `color.ink`")))
            cli.exits("fix", 2)
            shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                .message
                .orEmpty()
                .run {
                    shouldContain("The design isn't fixed. penpot-cli failed with 2")
                    shouldContain("The command fix failed on purpose")
                }
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply says that penpot-cli is needed 1`() {
        fixesProject(withCli = false) {
            analysis(listOf(fault("button-color", fix = "Apply the token `color.ink`")))
            shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("needs penpot-cli")
        }
    }

    @Test
    fun `apply with nothing to fix does not call penpot-cli 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("card-color", fix = "Apply a token", ask = true)))
            task<PenpotApplyTask>(PenpotApplyTask.NAME).run()
            cli.calls().shouldBeEmpty()
        }
    }

    // endregion

    // region penpotUndo

    @Test
    fun `undo goes back one apply at a time, and fails without any 1`() {
        fixesProject { cli ->
            history().add("job-1", "2025-01-01T00:00:00Z", listOf("a"))
            history().add("job-2", "2025-01-02T00:00:00Z", listOf("b", "c"))
            fun undo(): Unit = task<PenpotUndoTask>(PenpotUndoTask.NAME).run()
            undo()
            undo()
            cli.calls().shouldContainExactly("undo job-2", "undo job-1")
            history().entries().map { it.isUndone }.shouldContainExactly(true, true)
            shouldThrow<GradleException> { undo() }.message.shouldBe("There are no fixes to undo")
        }
    }

    @Test
    fun `undo with an id takes back that apply, also if a later one is applied 1`() {
        fixesProject { cli ->
            history().add("job-1", "2025-01-01T00:00:00Z", listOf("a"))
            history().add("job-2", "2025-01-02T00:00:00Z", listOf("b"))
            task<PenpotUndoTask>(PenpotUndoTask.NAME).apply { id.set("1") }.run()
            cli.calls().shouldContainExactly("undo job-1")
            history()
                .entries()
                .map { it.number to it.isUndone }
                .shouldContainExactly(1 to true, 2 to false)
            // The last one that is still applied is the number 2
            task<PenpotUndoTask>(PenpotUndoTask.NAME).apply { id.unset() }.run()
            cli.calls().shouldContainExactly("undo job-1", "undo job-2")
        }
    }

    @Test
    fun `undo with an id refuses a number that doesn't exist or is already undone 1`() {
        fixesProject { cli ->
            history().add("job-1", "2025-01-01T00:00:00Z", listOf("a"))
            history().undone(1)
            fun undo(id: String): String =
                shouldThrow<GradleException> {
                        task<PenpotUndoTask>(PenpotUndoTask.NAME).apply { this.id.set(id) }.run()
                    }
                    .message
                    .orEmpty()
            undo("1").shouldBe("The number 1 is already undone")
            undo("9").shouldBe("penpotApply has no number 9: look at `--list`")
            cli.calls().shouldBeEmpty()
        }
    }

    @Test
    fun `undo that penpot-cli refuses stays applied 1`() {
        fixesProject { cli ->
            history().add("job-1", "2025-01-01T00:00:00Z", listOf("a"))
            cli.exits("undo", 3)
            shouldThrow<GradleException> { task<PenpotUndoTask>(PenpotUndoTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("The fixes of the number 1 are still in Penpot")
            history().entries().single().isUndone.shouldBe(false)
        }
    }

    @Test
    fun `undo with list only shows what was applied 1`() {
        fixesProject { cli ->
            history().add("job-1", "2025-01-01T00:00:00Z", listOf("a"))
            task<PenpotUndoTask>(PenpotUndoTask.NAME).apply { list.set(true) }.run()
            cli.calls().shouldBeEmpty()
            history().entries().single().isUndone.shouldBe(false)
        }
    }

    // endregion

    // region penpotAnalyze

    @Test
    fun `analyze leaves the faults of penpot-cli, with their pictures, although it ends with 5 1`() {
        fixesProject { cli ->
            writeDesign()
            cli.faults(
                """
                [{ "id": "button-color", "file": "Library", "layer": "Button > label",
                   "problem": "The color #1C2B33 has no token", "fix": "Apply the token `color.ink`",
                   "ask": true, "why": null,
                   "before": { "Mode/Light": "pictures/before-light.png" },
                   "after": { "Mode/Light": "pictures/after-light.png" } }]
                """
            )
            cli.exits("fixes", 5)
            task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run()
            val analysis: File = analysisDirectory()
            PenpotFault.read(analysis.resolve("faults.json").readText()).single().run {
                id.shouldBe("button-color")
                asks.shouldBe(true)
                fix.shouldBe("Apply the token `color.ink`")
                before.shouldBe(mapOf("Mode/Light" to "images/pictures/before-light.png"))
            }
            analysis.resolve("images/pictures/before-light.png").shouldExist()
            analysis.resolve("index.html").shouldExist()
            cli.calls().single().shouldContain("fixes --design ${designDirectory().absolutePath}")
            // The check reads the same file: a fault that asks is told as a decision
            shouldThrow<GradleException> { task<PenpotCheckTask>(PenpotCheckTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("you decide: Apply the token `color.ink`")
        }
    }

    @Test
    fun `analyze fails if penpot-cli fails for another reason 1`() {
        fixesProject { cli ->
            writeDesign()
            cli.exits("fixes", 1)
            shouldThrow<GradleException> { task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("penpot-cli failed with 1")
        }
    }

    @Test
    fun `analyze without penpot-cli only has the rules of the generator and doesn't fail 1`() {
        fixesProject(withCli = false) {
            writeDesign()
            task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run()
            analysisDirectory().resolve("faults.json").readText().shouldBe("[]")
            analysisDirectory().resolve("index.html").shouldExist()
        }
    }

    // endregion

    // region penpotTag

    @Test
    fun `tag saves the version in every file 1`() {
        penpotServer { penpot ->
            fixesProject(files = listOf("file-b")) {
                configureTag(penpot, version = "1.4.0")
                task<PenpotTagTask>(PenpotTagTask.NAME).run()
                penpot.versions
                    .getValue(SampleFileId)
                    .map { it.label }
                    .shouldContainExactly("1.4.0")
                penpot.versions.getValue("file-b").map { it.label }.shouldContainExactly("1.4.0")
            }
        }
    }

    @Test
    fun `tag refuses a version that already exists in a file, and saves none 1`() {
        penpotServer { penpot ->
            penpot.versions["file-b"] = mutableListOf(FakePenpot.Version("v-old", "1.4.0", "{}"))
            fixesProject(files = listOf("file-b")) {
                configureTag(penpot, version = "1.4.0")
                shouldThrow<GradleException> { task<PenpotTagTask>(PenpotTagTask.NAME).run() }
                    .message
                    .orEmpty()
                    .shouldContain("The version `1.4.0` is already in Penpot, in file-b")
                penpot.versions[SampleFileId].orEmpty().shouldBeEmpty()
                penpot.versions.getValue("file-b").map { it.id }.shouldContainExactly("v-old")
            }
        }
    }

    @Test
    fun `tag that fails halfway through the files keeps the version in none 1`() {
        penpotServer { penpot ->
            penpot.failingVersions += "file-c"
            fixesProject(files = listOf("file-b", "file-c")) {
                configureTag(penpot, version = "1.4.0")
                shouldThrow<GradleException> { task<PenpotTagTask>(PenpotTagTask.NAME).run() }
                    .message
                    .orEmpty()
                    .shouldContain("The version `1.4.0` isn't saved, and no file has it")
                penpot.versions.values.flatten().shouldBeEmpty()
            }
        }
    }

    @Test
    fun `tag needs the version of the project 1`() {
        penpotServer { penpot ->
            fixesProject {
                configureTag(penpot, version = "unspecified")
                shouldThrow<GradleException> { task<PenpotTagTask>(PenpotTagTask.NAME).run() }
                    .message
                    .orEmpty()
                    .shouldContain("Set the `version` of the project")
                penpot.requests.shouldBeEmpty()
            }
        }
    }

    // endregion

    // region helpers

    private fun Project.configureTag(penpot: FakePenpot, version: String) {
        task<PenpotTagTask>(PenpotTagTask.NAME).apply {
            server.set(penpot.url)
            token.set("secret")
            this.version.set(version)
        }
    }

    private fun penpotServer(test: (FakePenpot) -> Unit) {
        FakePenpot().use(test)
    }

    private fun fixesProject(
        withCli: Boolean = true,
        files: List<String> = emptyList(),
        test: Project.(FakeCli) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                if (files.isNotEmpty()) screens { it.files(*files.toTypedArray()) }
            }
            evaluate()
            val cli = FakeCli(projectDir.resolve("fake-cli"))
            if (withCli) {
                listOf(PenpotApplyTask.NAME, PenpotUndoTask.NAME, PenpotAnalyzeTask.NAME).forEach {
                    task<PenpotCliTask>(it).cli.set(cli.main)
                }
            }
            test(cli)
        }
    }

    private inline fun <reified T : Task> Project.task(name: String): T =
        tasks.named(name).get() as T

    private fun Project.designDirectory(): File = projectDir.resolve("build/penpot/design")

    private fun Project.analysisDirectory(): File = projectDir.resolve("build/penpot/analysis")

    private fun Project.history() =
        PenpotFixesHistory(projectDir.resolve(".gradle/penpot/fixes.txt"))

    /** The faults that `penpotAnalyze` left. */
    private fun Project.analysis(faults: List<String>) {
        analysisDirectory().apply {
            mkdirs()
            resolve("faults.json").writeText(faults.joinToString(prefix = "[", postfix = "]"))
            resolve("index.html").writeText("<html></html>")
        }
    }

    /** The design that `penpotDownload` leaves: a library with the tokens and nothing more. */
    private fun Project.writeDesign() {
        val folder: File = designDirectory().apply { mkdirs() }
        val tokens: String =
            checkNotNull(PenpotFixesTasksTest::class.java.getResource("/penpot/tokens.json"))
                .readText()
        folder
            .resolve("files.json")
            .writeText(
                """[{"id":"$SampleFileId","name":"Library","file":"$SampleFileId.json","libraries":[]}]"""
            )
        folder
            .resolve("$SampleFileId.json")
            .writeText("""{"name":"Library","revn":1,"data":{"tokensLib":$tokens}}""")
    }

    private fun fault(
        id: String,
        file: String = "Library",
        layer: String = "Button / Primary > label",
        fix: String? = null,
        ask: Boolean = false,
        why: String? = null,
        warning: Boolean = false,
    ): String {
        fun text(value: String?): String = value?.let { "\"$it\"" } ?: "null"
        return """{"id":"$id","file":"$file","layer":"$layer","problem":"The color has no token",""" +
            """"fix":${text(fix)},"ask":$ask,"warning":$warning,"why":${text(why)}}"""
    }

    // endregion
}
