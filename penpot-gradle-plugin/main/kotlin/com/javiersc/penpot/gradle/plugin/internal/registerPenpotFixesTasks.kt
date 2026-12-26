package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotAnalyzeTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotApplyTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotCheckTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDownloadTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTagTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotUndoTask
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.register

/** Registers the tasks that find the faults of the design, fix them in Penpot, and tag it. */
internal fun Project.registerPenpotFixesTasks(
    extension: PenpotExtension,
    download: TaskProvider<PenpotDownloadTask>,
) {
    val strings: PenpotExtension.Strings = extension.screens.strings
    val analyze = tasks.register<PenpotAnalyzeTask>(PenpotAnalyzeTask.NAME)
    analyze.configure { task ->
        task.hasStrings.set(strings.isEnabled)
        task.allowsHandChanges.set(extension.components.allowsHandChanges)
        task.allowsMissing.set(extension.screens.allowsMissing)
        task.translations.from(
            strings.isEnabled
                .zip(strings.fileName) { isEnabled, name -> name.takeIf { isEnabled }.orEmpty() }
                .zip(strings.directory) { name, directory ->
                    directory.asFileTree.matching {
                        // Without strings no file has an empty name
                        it.include("${PenpotAnalyzeTask.ValuesPrefix}*/$name")
                    }
                }
        )
        task.languages.set(strings.languages)
        task.strictTranslations.set(strings.strict)
        task.directory.set(layout.buildDirectory.dir("penpot/analysis"))
    }
    val analysis: Provider<Directory> = analyze.flatMap(PenpotAnalyzeTask::directory)
    val history: RegularFile = layout.projectDirectory.file(".gradle/penpot/fixes.txt")

    val check = tasks.register<PenpotCheckTask>(PenpotCheckTask.NAME)
    check.configure { it.analysisDirectory.set(analysis) }
    checkWith(check)

    tasks.register<PenpotApplyTask>(PenpotApplyTask.NAME).configure { task ->
        task.analysisDirectory.set(analysis)
        task.designDirectory.set(download.flatMap(PenpotDownloadTask::designDirectory))
        task.version.set(extension.version)
        task.history.set(history)
    }
    tasks.register<PenpotUndoTask>(PenpotUndoTask.NAME).configure { task ->
        task.history.set(history)
        task.list.convention(false)
    }
    tasks.register<PenpotTagTask>(PenpotTagTask.NAME).configure { task ->
        task.fileIds.set(download.flatMap { it.fileIds })
        task.version.convention(provider { project.version.toString() })
    }
}
