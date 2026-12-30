package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.FakePenpot
import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCombination
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFaultPictures
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import com.javiersc.penpot.gradle.plugin.internal.cli.CliTheme
import com.javiersc.penpot.gradle.plugin.tasks.PenpotAnalyzeTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotApplyTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCheckTask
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
            analysis(listOf(fault("home-card-tokens", isWarning = true)))
            task<PenpotCheckTask>(PenpotCheckTask.NAME).run()
        }
    }

    @Test
    fun `the check fails with each fault and what to do with it 1`() {
        fixesProject {
            analysis(
                listOf(
                    fault("button-color", sure("Apply the token `color.ink`")),
                    fault("card-color", proposed("Apply the token `color.danger`")),
                    fault(
                        "icon-size",
                        CliRepair.Impossible("Apply a size", "Two sizes have this value"),
                    ),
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
                    fault("button-color", sure("Apply the token `color.ink`")),
                    fault("card-color", proposed("Apply the token `color.danger`")),
                    fault(
                        "icon-size",
                        CliRepair.Impossible("Apply a size", "Two sizes have this value"),
                    ),
                    fault("link"),
                    fault("tag-radius", sure("Apply the token `radius.md`")),
                )
            )
            cli.answers("fix", """{ "type": "saved", "job": "job-7", "files": [], "new": 1 }""")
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
                    fault("button-color", sure("Apply the token `color.ink`")),
                    fault("card-color", proposed("Apply the token `color.danger`")),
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
                listOf(
                    fault(
                        "icon-size",
                        CliRepair.Impossible("Apply a size", "Two sizes have this value"),
                    )
                )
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
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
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
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            cli.answers(
                "fix",
                """
                { "type": "nothing-written",
                  "error": { "message": "It has changed", "problems": ["Library"] } }
                """,
                code = 2,
            )
            shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                .message
                .shouldBe("The design isn't fixed. Nothing is written: It has changed\n  - Library")
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply fails with an answer that it can't read, and says where to look 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            fun apply(): String =
                shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                    .message
                    .orEmpty()
            cli.prints("fix", "Fixed. To undo it: `penpot-cli undo job-7`")
            apply().run {
                shouldContain("it is not an answer with the format 1")
                shouldContain("`penpot-cli history` lists what it wrote")
                shouldContain("doing fix")
            }
            // A field that isn't there isn't an empty one
            cli.prints(
                "fix",
                """{ "format": 1, "command": { "type": "fix" }, "outcome": { "type": "saved" } }""",
            )
            apply().shouldContain("'job'")
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply asks nothing that writes to a penpot-cli with another format 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            fun apply(): String =
                shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                    .message
                    .orEmpty()
            cli.prints(
                "version",
                """{ "format": 2, "command": { "type": "version" }, "outcome": {} }""",
            )
            apply()
                .shouldContain("it has the format 2, and this plugin reads the 1: use a newer Pen")
            // One of before the format, which has no such command
            cli.prints("version", "", code = 1)
            apply().shouldContain("the ones of an old penpot-cli: use a newer one")
            cli.calls().shouldBeEmpty()
        }
    }

    @Test
    fun `apply with a design that is already so keeps no history 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            cli.answers("fix", """{ "type": "nothing-to-change", "leftOut": [] }""")
            task<PenpotApplyTask>(PenpotApplyTask.NAME).run()
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply says how to take back what is left, or that it isn't known how it ended 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            fun apply(): String =
                shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                    .message
                    .orEmpty()
            val error = """{ "message": "no answer", "problems": [] }"""
            cli.answers(
                "fix",
                """{ "type": "rollback-failed", "job": "job-9", "error": $error }""",
                code = 4,
            )
            apply().shouldContain("not as it was: no answer\n`penpot-cli undo job-9` takes back")
            cli.answers("fix", """{ "type": "not-known", "error": $error }""", code = 4)
            apply().shouldContain("It isn't known if it is written, look at the design: no answer")
            history().entries().shouldBeEmpty()
        }
    }

    @Test
    fun `apply writes the fix that a person chooses, and never one of several by itself 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("icon-size", choice("icon-size"))))
            fun apply(only: String?) =
                task<PenpotApplyTask>(PenpotApplyTask.NAME).apply { this.only.set(only) }.run()
            fun failing(only: String): String =
                shouldThrow<GradleException> { apply(only) }.message.orEmpty()
            apply(only = null)
            failing("icon-size")
                .shouldBe(
                    "`icon-size` has several fixes, name one of them:\n" +
                        "  - Apply the token `size.sm`: `--only=icon-size:1`\n" +
                        "  - Apply the token `size.md`: `--only=icon-size:2`"
                )
            failing("icon-size:3").shouldBe("`icon-size:3` can't be written: The layer is locked")
            cli.calls().shouldBeEmpty()
            apply("icon-size:2")
            cli.calls()
                .shouldContainExactly(
                    "fix --design ${designDirectory().absolutePath} --only icon-size:2"
                )
            history().entries().single().fixes.shouldContainExactly("icon-size:2")
        }
    }

    @Test
    fun `apply says that penpot-cli is needed 1`() {
        fixesProject(withCli = false) {
            analysis(listOf(fault("button-color", sure("Apply the token `color.ink`"))))
            shouldThrow<GradleException> { task<PenpotApplyTask>(PenpotApplyTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("needs penpot-cli")
        }
    }

    @Test
    fun `apply with nothing to fix does not call penpot-cli 1`() {
        fixesProject { cli ->
            analysis(listOf(fault("card-color", proposed("Apply a token"))))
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
            cli.answers(
                "undo",
                """
                { "type": "rolled-back", "job": "job-2",
                  "error": { "message": "It has changed after it", "problems": [] } }
                """,
                code = 3,
            )
            shouldThrow<GradleException> { task<PenpotUndoTask>(PenpotUndoTask.NAME).run() }
                .message
                .shouldBe(
                    "The number 1 isn't taken back. It failed, and every file is as it was: " +
                        "It has changed after it"
                )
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
            cli.answers(
                "fixes",
                """
                { "type": "complete", "faults": [
                  { "id": "button-color", "from": "penpot-cli",
                    "file": { "id": "file-a", "name": "Library" }, "page": "Components",
                    "layer": { "id": "layer-a", "path": "Button > label" },
                    "kind": { "type": "without-token", "property": "color" },
                    "problem": "The color #1C2B33 has no token",
                    "repair": { "type": "proposed", "fix": "Apply the token `color.ink`",
                      "pictures": [
                        { "combination": { "type": "chosen", "themes": [
                            { "group": "Mode", "name": "Light" },
                            { "group": "Brand", "name": "Blue" } ] },
                          "before": "pictures/before-light.png",
                          "after": "pictures/after-light.png" } ] } } ] }
                """,
                code = 5,
            )
            task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run()
            val analysis: File = analysisDirectory()
            PenpotFault.read(analysis.resolve("faults.json").readText()).single().run {
                id.shouldBe("button-color")
                file.shouldBe("Library")
                layer.shouldBe("Button > label")
                repair.shouldBe(
                    CliRepair.Proposed(
                        fix = "Apply the token `color.ink`",
                        pictures =
                            listOf(
                                CliFaultPictures(
                                    combination =
                                        CliCombination.Chosen(
                                            listOf(
                                                CliTheme("Mode", "Light"),
                                                CliTheme("Brand", "Blue"),
                                            )
                                        ),
                                    before = "images/pictures/before-light.png",
                                    after = "images/pictures/after-light.png",
                                )
                            ),
                    )
                )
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
            cli.answers(
                "fixes",
                """{ "type": "failed", "error": { "message": "no memory", "problems": [] } }""",
                code = 1,
            )
            shouldThrow<GradleException> { task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run() }
                .message
                .orEmpty()
                .shouldBe("The design isn't checked: no memory")
        }
    }

    @Test
    fun `analyze fails if a file couldn't be looked at, as it can have faults 1`() {
        fixesProject { cli ->
            writeDesign()
            cli.answers(
                "fixes",
                """
                { "type": "partial", "faults": [], "notLooked": [
                  { "file": { "id": "file-b", "name": "Shop" }, "why": "a font is not there" } ] }
                """,
                code = 5,
            )
            shouldThrow<GradleException> { task<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME).run() }
                .message
                .orEmpty()
                .shouldContain("couldn't look at:\n  - Shop: a font is not there")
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

    // endregion
}
