package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateStoriesTask
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * With Storytale in the project, its gallery has a story for each piece of the design, unless
 * `gallery(false)`.
 */
internal fun Project.configurePenpotStories(
    kotlin: KotlinMultiplatformExtension,
    extension: PenpotExtension,
) {
    pluginManager.withPlugin(StorytalePluginId) {
        val generate = tasks.register<PenpotGenerateStoriesTask>(PenpotGenerateStoriesTask.NAME)
        generate.configure { task ->
            task.storyTheme.set(
                extension.testing.theme.orElse(
                    extension.packageName.zip(extension.name) { packageName, name ->
                        "$packageName.${name.toPascalName()}Theme"
                    }
                )
            )
            task.background.set(extension.testing.background)
            task.kotlinDirectory.set(layout.buildDirectory.dir("generated/penpot/stories"))
        }
        afterEvaluate {
            if (extension.gallery.get() && extension.components.isEnabled.get()) {
                kotlin.sourceSets
                    .matching { it.name == StoriesSourceSet }
                    .configureEach {
                        it.kotlin.srcDir(
                            generate.flatMap(PenpotGenerateStoriesTask::kotlinDirectory)
                        )
                    }
            }
        }
    }
}

private const val StorytalePluginId: String = "org.jetbrains.compose.storytale"

private const val StoriesSourceSet: String = "commonStories"
