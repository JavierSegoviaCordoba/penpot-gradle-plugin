package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotTestReport
import com.javiersc.penpot.gradle.plugin.internal.cli.CliPictureLayer
import com.javiersc.penpot.gradle.plugin.tasks.PenpotSnapshotsTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.file.shouldExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project

/** The pictures of Penpot, with `penpot-cli` replaced by a program of the test. */
internal class PenpotSnapshotsTaskTest : GradleProjectTest() {

    @Test
    fun `the pictures are the ones that the answer names, with all the themes at the same time 1`() {
        fixesProject { cli ->
            // Out of order, and with a file whose name says nothing
            cli.answers(
                "picture",
                """
                { "type": "complete", "pictures": [
                  { "board": { "id": "", "name": "board-1" }, "path": "some/b.png",
                    "layers": [] },
                  { "board": { "id": "", "name": "board-0" }, "path": "a.png",
                    "layers": [{ "id": "l", "name": "dot", "type": "rect", "x": 1, "y": 2,
                      "width": 3, "height": 4.5, "text": "", "stroke": 0 }] } ] }
                """,
            )
            val pictures: File = paint(cli)
            pictures.resolve("tokens/ink.png").shouldExist()
            pictures.resolve("tokens/line.png").shouldExist()
            PenpotTestReport.layers(pictures)
                .shouldBe(
                    mapOf(
                        "tokens/ink.png" to
                            listOf(CliPictureLayer("dot", "rect", 1.0, 2.0, 3.0, 4.5, "")),
                        "tokens/line.png" to emptyList(),
                    )
                )
            cli.calls().shouldHaveSize(1)
            projectDir
                .resolve("fake-cli/themes.json")
                .readText()
                .shouldBe("""[[{"group":"Mode","name":"Dark"},{"group":"Brand","name":"Blue"}]]""")
        }
    }

    @Test
    fun `pictures that aren't whole, or that aren't there, fail 1`() {
        fixesProject { cli ->
            fun failure(): String = shouldThrow<GradleException> { paint(cli) }.message.orEmpty()
            cli.answers(
                "picture",
                """
                { "type": "partial", "pictures": [], "problems": [
                  { "type": "token-without-value", "combination": { "type": "as-saved" },
                    "token": "color.ink", "why": "it reads itself" } ] }
                """,
                code = 6,
            )
            failure().shouldContain("  - the token `color.ink`: it reads itself")
            cli.answers("picture", """{ "type": "complete", "pictures": [] }""")
            failure().shouldBe("penpot-cli didn't paint the picture `tokens/ink.png`")
        }
    }

    /** Paints two boards of tokens, and gives the directory with their pictures. */
    private fun Project.paint(cli: FakeCli): File {
        writeDesign()
        val list: File = projectDir.resolve("build/pictures.json")
        fun picture(name: String): String =
            """
            { "path": "tokens/$name.png", "board": { "type": "frame" }, "scale": 2.0,
              "combination": [{ "group": "Mode", "name": "Dark" },
                { "group": "Brand", "name": "Blue" }] }
            """
        list.writeText("[${picture("ink")}, ${picture("line")}]")
        val output: File = projectDir.resolve("build/pictures")
        val name = "paint"
        val task: PenpotSnapshotsTask =
            tasks.findByName(name) as PenpotSnapshotsTask?
                ?: tasks.register(name, PenpotSnapshotsTask::class.java).get()
        task.cli.set(cli.main)
        task.designDirectory.set(designDirectory())
        task.fileId.set("file-a")
        task.pictureList.set(list)
        task.directory.set(output)
        task.run()
        return output
    }
}
