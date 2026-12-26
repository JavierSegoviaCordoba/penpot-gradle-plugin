@file:OptIn(ExperimentalWasmDsl::class, ExperimentalKotlinGradlePluginApi::class)

package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.api.publish.tasks.GenerateModuleMetadata
import org.gradle.api.specs.Spec
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget

/**
 * Compiles what draws the design in its tests in a web target of its own, for the projects without
 * `wasmJs`. It is out of the hierarchy of the source sets of the project, so nothing of it has to
 * compile for the web: it compiles the generated code of the design again, with the file of the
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
    val theme: Provider<String> = extension.testing.theme.orElse("")
    tests.compileTaskProvider.configure { task ->
        task.source(commonMain.kotlin.filter(DeclaresFunction(theme)))
    }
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
    tasks.named<PenpotTestTask>(PenpotTestTask.NAME).configure { check() }
    tasks.named { it == "compileCommonMainKotlinMetadata" }.configureEach { check() }
    pluginManager.withPlugin("maven-publish") { withoutPublication(target) }
}

/** The files that declare the composable of [name], as `com.example.design.TestTheme`. */
private class DeclaresFunction(private val name: Provider<String>) : Spec<File> {

    override fun isSatisfiedBy(file: File): Boolean {
        val name: String = name.get()
        if (name.isEmpty() || file.extension != "kt") return false
        val code: String = file.readText()
        val packageName: String = Regex.escape(name.substringBeforeLast(".", ""))
        val function: String = Regex.escape(name.substringAfterLast("."))
        return Regex("(?m)^package\\s+$packageName\\s*$").containsMatchIn(code) &&
            Regex("\\bfun\\s+$function\\s*\\(").containsMatchIn(code)
    }
}

private fun KotlinSourceSet.withParents(): Set<KotlinSourceSet> =
    dependsOn + dependsOn.flatMap { it.withParents() }

/** Takes [target] out of what the project publishes: its module and its variants of the root. */
private fun Project.withoutPublication(target: KotlinJsIrTarget) {
    val name: String = target.name
    val task: String = "publish${name.replaceFirstChar(Char::uppercase)}PublicationTo"
    tasks.withType<AbstractPublishToMaven>().configureEach {
        val isOfTarget: Boolean = it.name.startsWith(task)
        it.onlyIf("it is only for the tests of Penpot") { !isOfTarget }
    }
    val elements: List<String> =
        listOf(
            target.apiElementsConfigurationName,
            target.runtimeElementsConfigurationName,
            target.sourcesElementsConfigurationName,
            // The one of the resources of Compose, whose name Kotlin doesn't give
            "${name}ResourcesElements",
        )
    val variants: Set<String> = (elements + elements.map { "$it-published" }).toSet()
    tasks.withType<GenerateModuleMetadata>().configureEach { metadata ->
        val file = metadata.outputFile
        metadata.doLast { file.get().asFile.change { it.withoutVariants(variants) } }
    }
    tasks
        .named { it == "generateProjectStructureMetadata" }
        .configureEach { metadata ->
            val files = metadata.outputs.files
            metadata.doLast {
                files.filter(File::isFile).forEach { file ->
                    file.change { json ->
                        val structure: JsonObject =
                            json.child(Structure) ?: return@change json
                        JsonObject(json + (Structure to structure.withoutVariants(variants)))
                    }
                }
            }
        }
}

private fun File.change(change: (JsonObject) -> JsonObject) {
    val json: JsonObject = Json.parseToJsonElement(readText()).asObject(name)
    writeText(PrettyJson.encodeToString(JsonObject.serializer(), change(json)))
}

private fun JsonObject.withoutVariants(names: Set<String>): JsonObject {
    val variants: JsonArray = this[Variants] as? JsonArray ?: return this
    val rest: List<JsonObject> =
        variants.filterIsInstance<JsonObject>().filter { it.string("name") !in names }
    return JsonObject(this + (Variants to JsonArray(rest)))
}

private val PrettyJson: Json = Json {
    prettyPrint = true
}

private const val Structure: String = "projectStructure"

private const val Variants: String = "variants"

/** The name of the target that the projects without `wasmJs` have for the tests. */
internal const val PenpotIsolatedTarget: String = "penpotDesign"
