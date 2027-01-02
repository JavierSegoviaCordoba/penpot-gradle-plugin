package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.PenpotScreenFile
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDesignTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDownloadTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotServerTask
import com.javiersc.penpot.gradle.plugin.tasks.configurePenpotWorkerTasks
import com.javiersc.penpot.gradle.plugin.tasks.set
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Registers the tasks of the design. What a task writes is what another one reads, so Gradle knows
 * what to run before without any `dependsOn`, and only `penpotDownload` reads Penpot.
 */
internal fun Project.registerPenpotTasks(extension: PenpotExtension) {
    val components: PenpotExtension.Components = extension.components
    val screens: PenpotExtension.Screens = extension.screens
    val accessToken: Provider<String> =
        providers
            .environmentVariable(PenpotAccessToken)
            .orElse(providers.gradleProperty(PenpotAccessToken))
            .filter(String::isNotBlank)
    limitPenpotTasks()
    configurePenpotWorkerTasks()
    tasks.withType<PenpotServerTask>().configureEach { task ->
        task.server.set(extension.server)
        task.token.set(accessToken)
    }

    val screenFiles: Provider<List<PenpotScreenFile>> =
        screens.isEnabled.zip(screens.files) { enabled, files ->
            if (enabled) files else emptyList()
        }
    val isInSync: Provider<Boolean> =
        providers.systemProperty(IdeSync).map(String::toBoolean).orElse(false)
    val isOffline: Boolean = gradle.startParameter.isOffline
    val download: TaskProvider<PenpotDownloadTask> =
        tasks.register<PenpotDownloadTask>(PenpotDownloadTask.NAME)
    download.configure { task ->
        task.fileIds.addAll(extension.fileId.map(::listOf).orElse(emptyList()))
        task.fileIds.addAll(screenFiles.map { files -> files.map(PenpotScreenFile::id) })
        task.version.set(extension.version)
        task.offline.set(isOffline)
        task.ideSync.set(isInSync)
        task.designDirectory.set(layout.buildDirectory.dir("penpot/design"))
        task.stateFile.set(layout.buildDirectory.file("penpot/${task.name}/state.json"))
    }
    val design: Provider<Directory> = download.flatMap(PenpotDownloadTask::designDirectory)

    tasks.withType<PenpotDesignTask>().configureEach { task ->
        task.designDirectory.set(design)
        task.fileId.set(extension.fileId)
        task.hasComponents.set(components.isEnabled)
        task.screenFiles.set(screenFiles)
        task.iconsGroup.set(components.iconsGroup)
        task.imagesGroup.set(components.imagesGroup)
        task.packageName.set(extension.packageName)
        task.themeName.set(extension.name)
        task.includes.set(components.includes)
        task.excludes.set(components.excludes)
        task.storybook.set(
            extension.storybook.map { it && pluginManager.hasPlugin(StorybookPlugin) }
        )
        task.material3.set(extension.material3.isEnabled)
        task.material3Colors.set(extension.material3.colors)
        task.material3Typography.set(extension.material3.typography)
        task.material3Shapes.set(extension.material3.shapes)
        task.material3DarkThemes.set(extension.material3.darkThemes)
        task.material3IsWithoutDark.set(extension.material3.isWithoutDark)
        task.material3ThemeGroup.set(components.material3ThemeGroup)
        task.material3Theme.set(components.material3Theme)
        task.fontFiles.from(
            screens.strings.directory.map { resources ->
                resources.dir("font").asFileTree.matching { it.include("*.ttf", "*.otf") }
            }
        )
    }

    val generate: TaskProvider<PenpotGenerateTask> =
        tasks.register<PenpotGenerateTask>(PenpotGenerateTask.NAME)
    generate.configure { task ->
        task.tokenVisibility.set(extension.tokenVisibility.map { it.keyword })
        task.strictComponents.set(components.strict)
        task.strictScreens.set(screens.strict)
        task.allowsMissing.set(screens.allowsMissing)
        task.hasStrings.set(screens.strings.isEnabled)
        task.stringsFileName.set(screens.strings.fileName)
        task.referenceScales.set(screens.references.scales)
        task.inspector.set(extension)
        task.kotlinDirectory.set(layout.buildDirectory.dir("generated/penpot/kotlin"))
        task.resourcesDirectory.set(layout.buildDirectory.dir("generated/penpot/resources"))
        task.reportDirectory.set(layout.buildDirectory.dir("reports/penpot/generate"))
    }
    configurePenpotCli()
    registerPenpotFixesTasks(extension, download)
    extension.whenTestingEnabled { registerPenpotTestTasks(extension) }
    pluginManager.withPlugin(ComposePluginId) { configureComposeResources(extension, generate) }
}

/** The environment variable, or the Gradle property, with the access token of Penpot. */
internal const val PenpotAccessToken: String = "PENPOT_ACCESS_TOKEN"

internal const val ComposePluginId: String = "org.jetbrains.compose"

/** What the IDEs set while they sync a project. */
private const val IdeSync: String = "idea.sync.active"

private const val StorybookPlugin: String = "com.javiersc.storybook"
