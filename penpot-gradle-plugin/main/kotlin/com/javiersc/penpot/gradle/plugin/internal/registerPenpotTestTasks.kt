package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.PenpotTesting
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCliProperty
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCliTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDownloadTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTestsTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotSnapshotsTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import com.javiersc.penpot.gradle.plugin.tasks.penpotCliDirectory
import com.javiersc.penpot.gradle.plugin.tasks.penpotCliVersion
import java.io.File
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileTree
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/** Gives the tasks that use `penpot-cli` its path, from the project directory, and its version. */
internal fun Project.configurePenpotCli() {
    val directory: File = projectDir
    val cli: Provider<File> =
        providers.gradleProperty(PenpotCliProperty).filter(String::isNotBlank).map { path ->
            directory.resolve(path)
        }
    val version: Provider<String> = cli.map { penpotCliVersionOrNone(it) }
    val code: Provider<List<FileTree>> =
        cli.map { program ->
                val root: File? = penpotCliDirectory(program)
                val tree: FileTree =
                    if (root == null) files(program).asFileTree
                    else fileTree(root) { it.include("cli/**", "build/program/**") }
                listOf(tree)
            }
            .orElse(emptyList())
    tasks.withType<PenpotCliTask>().configureEach { task ->
        task.cli.set(cli.map(File::getPath))
        task.cliVersion.set(version)
        task.cliCode.from(code)
    }
}

/**
 * Registers the tasks of the screenshot tests, once `testing {}` enables them. The Kotlin target
 * that compiles what they draw is in [configurePenpotTestTarget].
 */
internal fun Project.registerPenpotTestTasks(extension: PenpotExtension) {
    val testing: PenpotTesting = extension.testing
    val generate = tasks.register<PenpotGenerateTestsTask>(PenpotGenerateTestsTask.NAME)
    generate.configure { task ->
        task.testsComponents.set(testing.hasComponents)
        task.testsAssets.set(testing.hasAssets)
        task.testsScreens.set(testing.hasScreens)
        task.testsTokens.set(testing.hasTokens)
        task.themes.set(testing.themes)
        task.background.set(testing.background)
        task.testTheme.set(
            testing.theme.orElse(
                extension.packageName.zip(extension.name) { packageName, name ->
                    "$packageName.${name.toPascalName()}Theme"
                }
            )
        )
        task.scale.set(testing.scale)
        task.strict.set(extension.components.strict)
        task.referenceScales.set(extension.screens.references.scales)
        task.kotlinDirectory.set(layout.buildDirectory.dir("generated/penpot/tests"))
        task.pictureList.set(layout.buildDirectory.file("penpot/tests/pictures.json"))
        task.report.set(layout.buildDirectory.file("reports/penpot/generate-tests.txt"))
    }
    val snapshots = tasks.register<PenpotSnapshotsTask>(PenpotSnapshotsTask.NAME)
    snapshots.configure { task ->
        task.designDirectory.set(
            tasks
                .named<PenpotDownloadTask>(PenpotDownloadTask.NAME)
                .flatMap(PenpotDownloadTask::designDirectory)
        )
        task.fileId.set(extension.fileId)
        task.pictureList.set(generate.flatMap(PenpotGenerateTestsTask::pictureList))
        task.directory.set(layout.buildDirectory.dir("penpot/snapshots"))
    }
    val test = tasks.register<PenpotTestTask>(PenpotTestTask.NAME)
    test.configure { task ->
        task.snapshotsDirectory.set(snapshots.flatMap(PenpotSnapshotsTask::directory))
        task.threshold.set(testing.threshold)
        task.reportDirectory.set(layout.buildDirectory.dir("reports/penpot/tests"))
    }
    checkWith(test)
}

/** Runs [task] with `check`, in the projects that have it. */
internal fun Project.checkWith(task: Provider<out Task>) {
    tasks.named { it == Check }.configureEach { it.dependsOn(task) }
}

private fun penpotCliVersionOrNone(cli: File): String = penpotCliVersion(cli) ?: "unknown"

private const val Check: String = "check"
