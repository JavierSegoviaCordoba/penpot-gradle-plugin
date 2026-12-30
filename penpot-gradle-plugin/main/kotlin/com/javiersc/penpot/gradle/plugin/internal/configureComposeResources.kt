package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import org.gradle.api.Project
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.resources.ResourcesExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet

/**
 * Takes the class of the resources of Compose that the images and the strings are read from, and
 * gives Compose a directory with the resources of the project and the generated ones, as it takes
 * only one for `commonMain`.
 *
 * It is only called when the Compose plugin is applied, so the plugin doesn't need it otherwise.
 */
internal fun Project.configureComposeResources(
    extension: PenpotExtension,
    generate: TaskProvider<PenpotGenerateTask>,
) {
    generate.configure { task ->
        val resources: Provider<ResourcesExtension> =
            extension.components.isEnabled.map { if (it) resourcesExtension() else null }
        task.resourcesPackage.set(resources.map { it.packageOfResClass })
        task.resourcesClass.set(resources.map { it.nameOfResClass })
    }
    val merge: TaskProvider<Sync> =
        tasks.register<Sync>(MergePenpotResources) {
            description = "Puts the resources of the Penpot design with the ones of the project"
            from(extension.screens.strings.directory)
            from(generate.flatMap(PenpotGenerateTask::resourcesDirectory))
            // One of the project with the name of one of Penpot would be lost
            duplicatesStrategy = DuplicatesStrategy.FAIL
            into(layout.buildDirectory.dir("generated/penpotResources"))
        }
    afterBuildScript {
        if (extension.components.isEnabled.get()) {
            val resources: ResourcesExtension = resourcesExtension()
            // Compose only looks for its library in the dependencies that the build script adds
            if (resources.generateResClass == ResourcesExtension.ResourceClassGeneration.Auto) {
                resources.generateResClass = ResourcesExtension.ResourceClassGeneration.Always
            }
            // Said here, so the generated code and Compose can't have different ones
            if (resources.packageOfResClass.isEmpty()) resources.packageOfResClass = resPackage()
            resources.customDirectory(CommonMain, layout.dir(merge.map(Sync::getDestinationDir)))
        }
    }
}

/**
 * Gives [sourceSet], which doesn't see `commonMain`, the same resources, as the fonts, and the
 * class that they are read from.
 */
internal fun Project.configureIsolatedComposeResources(
    extension: PenpotExtension,
    sourceSet: KotlinSourceSet,
) {
    if (!extension.components.isEnabled.get()) return
    val merge: TaskProvider<Sync> = tasks.named<Sync>(MergePenpotResources)
    resourcesExtension()
        .customDirectory(sourceSet.name, layout.dir(merge.map(Sync::getDestinationDir)))
    sourceSet.kotlin.srcDir(tasks.named { it == GenerateResClass })
}

private fun Project.resourcesExtension(): ResourcesExtension =
    extensions.getByType<ComposeExtension>().extensions.getByType<ResourcesExtension>()

/** Runs [action] after the build script, or now if it is already evaluated. */
internal fun Project.afterBuildScript(action: () -> Unit) {
    if (state.executed) action() else afterEvaluate { action() }
}

/** The package of the resources of a project that says none: the one that it has in Compose. */
private fun Project.resPackage(): String {
    fun String.identifier(): String =
        lowercase().replace("-", "_").let {
            if (it.firstOrNull()?.isDigit() == true) "_$it" else it
        }
    return listOf("$group".identifier(), name.identifier(), "generated.resources")
        .filter(String::isNotEmpty)
        .joinToString(".")
}

/** The task of Compose that writes the class of the resources. */
private const val GenerateResClass: String = "generateComposeResClass"

internal const val MergePenpotResources: String = "mergePenpotResources"
