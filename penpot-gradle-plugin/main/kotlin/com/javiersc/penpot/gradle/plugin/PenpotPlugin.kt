package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.configureKotlinMultiplatform
import com.javiersc.penpot.gradle.plugin.internal.pascalCase
import com.javiersc.penpot.gradle.plugin.internal.registerPenpotTasks
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.create

/**
 * Generates a Compose Multiplatform theme, and optionally a composable per component, from a Penpot
 * file, configured with the [PenpotExtension] `penpot {}`.
 *
 * The generated code is added to `commonMain` when the Kotlin Multiplatform plugin is applied.
 */
public class PenpotPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        val extension: PenpotExtension =
            target.extensions.create<PenpotExtension>(PenpotExtension.NAME)
        extension.packageName.convention(
            target.provider { "${target.group}.${target.name}".replace("-", ".") }
        )
        extension.name.convention(target.name.pascalCase())

        target.registerPenpotTasks(extension)
        target.pluginManager.withPlugin(KotlinMultiplatformPluginId) {
            target.configureKotlinMultiplatform(extension)
        }
    }
}

private const val KotlinMultiplatformPluginId: String = "org.jetbrains.kotlin.multiplatform"
