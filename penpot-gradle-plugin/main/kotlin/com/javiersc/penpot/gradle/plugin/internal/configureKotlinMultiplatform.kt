package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Adds the generated code to `commonMain`, with the Compose libraries that it uses, and generates
 * it before the IDE imports the project.
 *
 * It is only called when the Kotlin Multiplatform plugin is applied, so the plugin doesn't need the
 * Kotlin Gradle plugin otherwise.
 */
internal fun Project.configureKotlinMultiplatform(extension: PenpotExtension) {
    val kotlin: KotlinMultiplatformExtension = extensions.getByType()
    val generate = tasks.named<PenpotGenerateTask>(PenpotGenerateTask.NAME)
    // Only the directory of the code: the task has other outputs
    val code: Provider<Directory> = generate.flatMap(PenpotGenerateTask::kotlinDirectory)

    kotlin.sourceSets.named(CommonMain) { sourceSet ->
        configurations.named(sourceSet.implementationConfigurationName) { configuration ->
            configuration.dependencies.addAllLater(composeLibraries(extension))
        }
    }
    // After the build script, as other plugins can replace the directories of the source sets
    // while it configures them, as with `setSrcDirs`, which would drop the generated ones
    afterEvaluate { kotlin.sourceSets.named(CommonMain) { it.kotlin.srcDir(code) } }
    extension.whenTestingEnabled { configurePenpotTestTarget(kotlin, extension) }
    configurePenpotStories(kotlin, extension)
    tasks.named { it == PrepareKotlinIdeaImport }.configureEach { it.dependsOn(generate) }
}

/** The Compose libraries that the generated code uses. */
internal fun Project.composeLibraries(extension: PenpotExtension): Provider<List<Dependency>> =
    provider {
        val hasComponents: Boolean = extension.components.isEnabled.get()
        PenpotLibraries.of(
                material3 =
                    extension.material3.isEnabled.get() ||
                        (hasComponents && extension.components.material3Theme.isPresent),
                components = hasComponents,
                images = hasComponents && pluginManager.hasPlugin("org.jetbrains.compose"),
                screens = extension.screens.isEnabled.get(),
            )
            .map(dependencies::create)
    }

internal const val CommonMain: String = "commonMain"

private const val PrepareKotlinIdeaImport: String = "prepareKotlinIdeaImport"
