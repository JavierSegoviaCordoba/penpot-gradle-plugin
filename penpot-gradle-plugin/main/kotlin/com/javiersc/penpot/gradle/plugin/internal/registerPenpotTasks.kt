package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.CheckPenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.CheckPenpotTokensTask
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.GeneratePenpotTokensTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDrawingsTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotFileTask
import com.javiersc.penpot.gradle.plugin.tasks.UpdatePenpotComponentsTask
import com.javiersc.penpot.gradle.plugin.tasks.UpdatePenpotTokensTask
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.logging.Logging
import org.gradle.api.provider.Provider
import org.gradle.api.specs.Spec
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.of
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal fun Project.registerPenpotTasks(extension: PenpotExtension) {
    val token: Provider<String> =
        providers
            .environmentVariable(PenpotAccessToken)
            .orElse(providers.gradleProperty(PenpotAccessToken))
            .filter(String::isNotBlank)
    val isCi: Provider<Boolean> =
        providers
            .environmentVariable("CI")
            .map { it.equals("true", ignoreCase = true) || it == "1" }
            .orElse(false)

    fun PenpotFileTask.configureFile() {
        server.set(extension.server)
        fileId.set(extension.fileId)
        this.token.set(token)
    }

    val update: TaskProvider<UpdatePenpotTokensTask> =
        tasks.register<UpdatePenpotTokensTask>(UpdatePenpotTokensTask.NAME)
    update.configure { task ->
        task.configureFile()
        task.tokensFile.set(extension.tokensFile)
        task.onlyIf(PenpotTokenSpec, penpotTokenSpec(task.name, token, isCi))
    }

    val etag: Provider<String> =
        providers.of(PenpotETagValueSource::class) { source ->
            source.parameters.server.set(extension.server)
            source.parameters.fileId.set(extension.fileId)
            source.parameters.token.set(token)
        }

    val check: TaskProvider<CheckPenpotTokensTask> =
        tasks.register<CheckPenpotTokensTask>(CheckPenpotTokensTask.NAME)
    check.configure { task ->
        task.configureFile()
        task.etag.set(etag)
        task.tokensFile.set(extension.tokensFile)
        task.result.set(layout.buildDirectory.file("penpot/${task.name}/etag.txt"))
        task.onlyIf(PenpotTokenSpec, penpotTokenSpec(task.name, token, isCi))
        task.mustRunAfter(update)
    }

    val components: PenpotExtension.Components = extension.components
    val material3: PenpotExtension.Material3 = extension.material3
    val generate: TaskProvider<GeneratePenpotTokensTask> =
        tasks.register<GeneratePenpotTokensTask>(GeneratePenpotTokensTask.NAME)
    generate.configure { task ->
        task.tokensFile.set(extension.tokensFile)
        task.packageName.set(extension.packageName)
        task.themeName.set(extension.name)
        task.tokenVisibility.set(extension.tokenVisibility.map { it.keyword })
        task.material3.set(material3.isEnabled)
        task.material3Colors.set(material3.colors)
        task.material3Typography.set(material3.typography)
        task.material3Shapes.set(material3.shapes)
        // The theme reads the icons and the images of the components file
        task.componentsFile.from(
            components.isEnabled.map { enabled ->
                if (enabled) listOf(components.file) else emptyList()
            }
        )
        task.componentsIncludes.set(components.includes)
        task.componentsExcludes.set(components.excludes)
        task.customMarks.set(components.customMarks)
        task.material3ThemeGroup.set(components.material3ThemeGroup)
        task.material3Theme.set(components.material3Theme)
        task.outputDir.set(layout.buildDirectory.dir("generated/penpot/kotlin"))
        task.mustRunAfter(update)
    }

    plugins.withType<LifecycleBasePlugin> {
        tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME).configure { it.dependsOn(check) }
    }

    extension.whenComponentsEnabled {
        registerPenpotComponentsTasks(
            extension = extension,
            configureFile = { configureFile() },
            etag = etag,
            tokenSpec = { taskName -> penpotTokenSpec(taskName, token, isCi) },
            updateTokens = update,
        )
    }
}

private fun Project.registerPenpotComponentsTasks(
    extension: PenpotExtension,
    configureFile: PenpotFileTask.() -> Unit,
    etag: Provider<String>,
    tokenSpec: (String) -> Spec<Task>,
    updateTokens: TaskProvider<UpdatePenpotTokensTask>,
) {
    val components: PenpotExtension.Components = extension.components

    fun PenpotDrawingsTask.configureGroups() {
        iconsGroup.set(components.iconsGroup)
        imagesGroup.set(components.imagesGroup)
    }

    val update: TaskProvider<UpdatePenpotComponentsTask> =
        tasks.register<UpdatePenpotComponentsTask>(UpdatePenpotComponentsTask.NAME)
    update.configure { task ->
        task.configureFile()
        task.configureGroups()
        task.componentsFile.set(components.file)
        task.onlyIf(PenpotTokenSpec, tokenSpec(task.name))
    }

    val check: TaskProvider<CheckPenpotComponentsTask> =
        tasks.register<CheckPenpotComponentsTask>(CheckPenpotComponentsTask.NAME)
    check.configure { task ->
        task.configureFile()
        task.configureGroups()
        task.etag.set(etag)
        task.componentsFile.set(components.file)
        task.result.set(layout.buildDirectory.file("penpot/${task.name}/etag.txt"))
        task.onlyIf(PenpotTokenSpec, tokenSpec(task.name))
        task.mustRunAfter(update)
    }

    val generate: TaskProvider<GeneratePenpotComponentsTask> =
        tasks.register<GeneratePenpotComponentsTask>(GeneratePenpotComponentsTask.NAME)
    generate.configure { task ->
        task.configureGroups()
        task.componentsFile.set(components.file)
        task.tokensFile.set(extension.tokensFile)
        task.packageName.set(extension.packageName)
        task.themeName.set(extension.name)
        task.includes.set(components.includes)
        task.excludes.set(components.excludes)
        task.customMarks.set(components.customMarks)
        task.strict.set(components.strict)
        task.material3ThemeGroup.set(components.material3ThemeGroup)
        task.material3Theme.set(components.material3Theme)
        task.outputDir.set(layout.buildDirectory.dir("generated/penpotComponents/kotlin"))
        task.report.set(layout.buildDirectory.file("reports/penpot/components.txt"))
        task.mustRunAfter(update, updateTokens)
    }

    // The theme reads the icons and the images of the components file
    tasks.named(GeneratePenpotTokensTask.NAME).configure { it.mustRunAfter(update) }
    plugins.withType<LifecycleBasePlugin> {
        tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME).configure { it.dependsOn(check) }
    }
}

private const val PenpotTokenSpec: String =
    "a Penpot access token is set in PENPOT_ACCESS_TOKEN, or the build runs in CI"

/** Without a token, the Penpot tasks are skipped locally and fail in CI. */
internal fun penpotTokenSpec(
    taskName: String,
    token: Provider<String>,
    isCi: Provider<Boolean>,
): Spec<Task> = Spec {
    val run: Boolean = token.isPresent || isCi.get()
    if (!run) {
        Logging.getLogger(PenpotExtension::class.java)
            .warn(
                "w: $taskName is skipped: set PENPOT_ACCESS_TOKEN (environment variable or " +
                    "Gradle property) with a Penpot access token to compare the tokens with Penpot"
            )
    }
    run
}
