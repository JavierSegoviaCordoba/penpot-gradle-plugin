@file:OptIn(ExperimentalWasmDsl::class, ExperimentalKotlinGradlePluginApi::class)

package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.PenpotTesting
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinVariant
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget

/**
 * Compiles what draws the design in its tests in a web target of its own, for the projects without
 * `wasmJs`. It is out of the hierarchy of the source sets of the project, so nothing of it has to
 * compile for the web: it compiles the generated code of the design again, with the files of the
 * theme of the tests, and it is in no publication.
 */
internal fun Project.configurePenpotIsolatedTarget(
    kotlin: KotlinMultiplatformExtension,
    extension: PenpotExtension,
) {
    kotlin.applyDefaultHierarchyTemplate {
        common {
            excludeCompilations { it.target.name == PenpotIsolatedTarget }
            group("web") { excludeCompilations { it.target.name == PenpotIsolatedTarget } }
        }
    }
    kotlin.wasmJs(PenpotIsolatedTarget) { nodejs() }
    val target: KotlinJsIrTarget =
        kotlin.targets.withType(KotlinJsIrTarget::class.java).getByName(PenpotIsolatedTarget)
    val tests: KotlinJsIrCompilation = target.compilations.create(PenpotTestCompilation)
    val generate = tasks.named<PenpotGenerateTask>(PenpotGenerateTask.NAME)
    val commonMain: KotlinSourceSet = kotlin.sourceSets.getByName(CommonMain)
    tests.defaultSourceSet { sourceSet ->
        sourceSet.kotlin.srcDir(generate.flatMap(PenpotGenerateTask::kotlinDirectory))
        configurations.named(sourceSet.implementationConfigurationName) { configuration ->
            configuration.dependencies.addAllLater(composeLibraries(extension))
        }
    }
    tests.compileTaskProvider.configure { it.source(extension.testing.themeFiles) }
    pluginManager.withPlugin(ComposePluginId) {
        configureIsolatedComposeResources(extension, tests.defaultSourceSet)
    }
    configurePenpotTestCompilation(target, tests, tests)

    // The build of the app has nothing to compile here: only the tests use the target
    target.compilations.getByName("main").compileTaskProvider.configure { it.enabled = false }
    tasks.named { it == target.artifactsTaskName }.configureEach { it.enabled = false }

    val main: KotlinSourceSet = target.compilations.getByName("main").defaultSourceSet
    fun check() {
        if (commonMain !in main.withParents()) return
        throw GradleException(
            "The tests of Penpot need a web target out of the source sets of the project, and " +
                "`${main.name}` depends on `${commonMain.name}`. Add `wasmJs { browser() }` to " +
                "`kotlin {}`, or remove what links every target, as `dependsOn` in `all {}`"
        )
    }
    tasks.named<PenpotTestTask>(PenpotTestTask.NAME).configure {
        check()
        extension.testing.checkThemeFiles()
    }
    tasks.named { it == "compileCommonMainKotlinMetadata" }.configureEach { check() }
    pluginManager.withPlugin("maven-publish") { withoutPublication(target) }
}

/** Says that the tests need the files of the theme, as they compile nothing else of the project. */
private fun PenpotTesting.checkThemeFiles() {
    val name: String = theme.orNull ?: return
    val files: Set<File> = themeFiles.files
    val example = "`theme(\"$name\", \"src/commonMain/kotlin/${name.substringAfterLast(".")}.kt\")`"
    if (files.isEmpty()) {
        throw GradleException(
            "The tests of Penpot need the file of `$name`, as a project without `wasmJs` " +
                "compiles nothing else for them. Say it in `testing {}`: $example"
        )
    }
    val missing: List<File> = files.filterNot(File::exists)
    if (missing.isNotEmpty()) {
        throw GradleException(
            "The files of the theme of the tests of Penpot don't exist: " + missing.joinToString()
        )
    }
}

private fun KotlinSourceSet.withParents(): Set<KotlinSourceSet> =
    dependsOn + dependsOn.flatMap { it.withParents() }

/**
 * Takes [target] out of what the project publishes: Kotlin leaves a component that isn't
 * publishable out of the variants of the root module. Its own publication is made with the target,
 * so its tasks are the ones that do nothing.
 */
private fun Project.withoutPublication(target: KotlinJsIrTarget) {
    val variants: List<KotlinVariant> = target.kotlinComponents.filterIsInstance<KotlinVariant>()
    check(variants.isNotEmpty()) { "Kotlin has no component for the target `${target.name}`" }
    variants.forEach { it.publishable = false }
    val task: String = "publish${target.name.replaceFirstChar(Char::uppercase)}PublicationTo"
    tasks.withType<AbstractPublishToMaven>().configureEach {
        val isOfTarget: Boolean = it.name.startsWith(task)
        it.onlyIf("it is only for the tests of Penpot") { !isOfTarget }
    }
}

/** The name of the target that the projects without `wasmJs` have for the tests. */
internal const val PenpotIsolatedTarget: String = "penpotDesign"
