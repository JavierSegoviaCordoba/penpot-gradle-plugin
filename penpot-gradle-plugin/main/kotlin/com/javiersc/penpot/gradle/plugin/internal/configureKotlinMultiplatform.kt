package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotTokensTask
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Adds the generated theme and components to `commonMain`, with the Compose libraries that they
 * use, and generates them before the IDE imports the project.
 *
 * It is only called when the Kotlin Multiplatform plugin is applied, so the plugin doesn't need the
 * Kotlin Gradle plugin otherwise.
 */
internal fun Project.configureKotlinMultiplatform(extension: PenpotExtension) {
    val kotlin: KotlinMultiplatformExtension = extensions.getByType()
    val generateTokens = tasks.named<GeneratePenpotTokensTask>(GeneratePenpotTokensTask.NAME)

    kotlin.sourceSets.named(CommonMain) { sourceSet ->
        sourceSet.kotlin.srcDir(generateTokens)
        configurations.named(sourceSet.implementationConfigurationName) { configuration ->
            configuration.dependencies.addAllLater(composeLibraries(extension))
        }
    }
    tasks.named { it == PrepareKotlinIdeaImport }.configureEach { it.dependsOn(generateTokens) }

    extension.whenComponentsEnabled {
        val generateComponents =
            tasks.named<GeneratePenpotComponentsTask>(GeneratePenpotComponentsTask.NAME)
        kotlin.sourceSets.named(CommonMain) { sourceSet ->
            // Only the Kotlin directory: the report is an output of the task too
            sourceSet.kotlin.srcDir(
                generateComponents.flatMap(GeneratePenpotComponentsTask::outputDir)
            )
        }
        tasks
            .named { it == PrepareKotlinIdeaImport }
            .configureEach {
                it.dependsOn(generateComponents)
            }
    }
}

/** The Compose libraries that the generated code uses. */
private fun Project.composeLibraries(extension: PenpotExtension): Provider<List<Dependency>> {
    val components: PenpotExtension.Components = extension.components
    val material3: PenpotExtension.Material3 = extension.material3
    // A committed component is marked with `@shadow-from-image`, so the generated code reads the
    // colors of its photo with MaterialKolor
    val usesShadowFromImage: Provider<Boolean> =
        providers.fileContents(components.file).asText.map(PenpotComponents::usesShadowFromImage)
    return provider {
        val hasComponents: Boolean = components.isEnabled.get()
        PenpotLibraries.of(
                material3 =
                    material3.isEnabled.get() ||
                        (hasComponents && components.material3Theme.isPresent),
                components = hasComponents,
                shadowsFromImage = hasComponents && usesShadowFromImage.getOrElse(false),
            )
            .map(dependencies::create)
    }
}

private const val CommonMain: String = "commonMain"

private const val PrepareKotlinIdeaImport: String = "prepareKotlinIdeaImport"
