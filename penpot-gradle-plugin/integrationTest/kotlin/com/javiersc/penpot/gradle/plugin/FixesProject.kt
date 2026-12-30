package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.FakePenpot
import com.javiersc.penpot.gradle.plugin.internal.PenpotFault
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import com.javiersc.penpot.gradle.plugin.tasks.PenpotAnalyzeTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotApplyTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCliTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTagTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotUndoTask
import java.io.File
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal fun Project.configureTag(penpot: FakePenpot, version: String) {
    task<PenpotTagTask>(PenpotTagTask.NAME).apply {
        server.set(penpot.url)
        token.set("secret")
        this.version.set(version)
    }
}

internal fun penpotServer(test: (FakePenpot) -> Unit) {
    FakePenpot().use(test)
}

internal fun GradleProjectTest.fixesProject(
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

internal inline fun <reified T : Task> Project.task(name: String): T = tasks.named(name).get() as T

internal fun Project.designDirectory(): File = projectDir.resolve("build/penpot/design")

internal fun Project.analysisDirectory(): File = projectDir.resolve("build/penpot/analysis")

internal fun Project.history() = PenpotFixesHistory(projectDir.resolve(".gradle/penpot/fixes.txt"))

/** The faults that `penpotAnalyze` left. */
internal fun Project.analysis(faults: List<PenpotFault>) {
    analysisDirectory().apply {
        mkdirs()
        resolve("faults.json").writeText(PenpotFault.write(faults))
        resolve("index.html").writeText("<html></html>")
    }
}

/** The design that `penpotDownload` leaves: a library with the tokens and nothing more. */
internal fun Project.writeDesign() {
    val folder: File = designDirectory().apply { mkdirs() }
    val tokens: String =
        checkNotNull(PenpotFixesTasksTest::class.java.getResource("/penpot/tokens.json")).readText()
    folder
        .resolve("files.json")
        .writeText(
            """[{"id":"$SampleFileId","name":"Library","file":"$SampleFileId.json","libraries":[]}]"""
        )
    folder
        .resolve("$SampleFileId.json")
        .writeText("""{"name":"Library","revn":1,"data":{"tokensLib":$tokens}}""")
}

internal fun fault(
    id: String,
    repair: CliRepair = CliRepair.ByHand,
    file: String = "Library",
    layer: String = "Button / Primary > label",
    isWarning: Boolean = false,
): PenpotFault =
    PenpotFault(
        id = id,
        file = file,
        layer = layer,
        problem = "The color has no token",
        repair = repair,
        isWarning = isWarning,
    )

internal fun sure(fix: String): CliRepair = CliRepair.Sure(fix, emptyList())

internal fun proposed(fix: String): CliRepair = CliRepair.Proposed(fix, emptyList())

/** A fault with two fixes to choose from, and one that can't be written. */
internal fun choice(id: String): CliRepair =
    CliRepair.Choice(
        options =
            listOf(
                CliRepair.Choice.Option("$id:1", "Apply the token `size.sm`", emptyList()),
                CliRepair.Choice.Option("$id:2", "Apply the token `size.md`", emptyList()),
            ),
        discarded =
            listOf(CliRepair.Choice.Discarded("$id:3", "Apply `size.lg`", "The layer is locked")),
    )
