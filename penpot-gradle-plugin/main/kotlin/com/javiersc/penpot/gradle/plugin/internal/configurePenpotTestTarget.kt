package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTestsTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import java.io.File
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.ir.JsIrBinary
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetType
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec

/**
 * Compiles what draws the design in its tests in the `wasmJs` target of the project, in a
 * compilation of its own that sees `main`. The build of the app neither compiles it nor publishes
 * it. Without that target, the plugin never adds it to the project: see
 * [configurePenpotIsolatedTarget].
 */
internal fun Project.configurePenpotTestTarget(
    kotlin: KotlinMultiplatformExtension,
    extension: PenpotExtension,
) {
    // Now, as a compilation can't be created while Gradle creates something else
    kotlin.targets.withType(KotlinJsIrTarget::class.java).all { target ->
        if (!target.isWasmJs || target.name == PenpotIsolatedTarget) return@all
        val main: KotlinJsIrCompilation = target.compilations.getByName("main")
        val tests: KotlinJsIrCompilation = target.compilations.create(PenpotTestCompilation)
        tests.associateWith(main)
        configurePenpotTestCompilation(target, tests, main)
    }
    // Only the whole build script says that there is none
    afterBuildScript {
        val targets = kotlin.targets.withType(KotlinJsIrTarget::class.java)
        if (targets.none { it.isWasmJs }) configurePenpotIsolatedTarget(kotlin, extension)
    }
}

internal val KotlinJsIrTarget.isWasmJs: Boolean
    get() =
        platformType == KotlinPlatformType.wasm && wasmTargetType == KotlinWasmTargetType.JS

/**
 * Compiles the generated tests in [tests], and gives `penpotTest` the program, the resources that
 * [design] has, and Node.
 */
internal fun Project.configurePenpotTestCompilation(
    target: KotlinJsIrTarget,
    tests: KotlinJsIrCompilation,
    design: KotlinJsIrCompilation,
) {
    val generate = tasks.named<PenpotGenerateTestsTask>(PenpotGenerateTestsTask.NAME)
    tests.defaultSourceSet { sourceSet ->
        // Only the directory of the code: the task has other outputs
        sourceSet.kotlin.srcDir(generate.flatMap(PenpotGenerateTestsTask::kotlinDirectory))
        sourceSet.dependencies { //
            PenpotLibraries.ofTests().forEach(::implementation)
        }
    }
    val binary: JsIrBinary =
        target.binaries.executable(tests).first { it.mode == KotlinJsBinaryMode.DEVELOPMENT }
    tasks.named<PenpotTestTask>(PenpotTestTask.NAME).configure { task ->
        val program: Provider<File> = binary.mainFileSyncPath.map { it.asFile }
        task.dependsOn(binary.linkSyncTask)
        task.programDirectory.fileProvider(program.map(File::getParentFile))
        task.programFile.set(program.map(File::getName))
        task.resources.from(tasks.named(design.processResourcesTaskName))
        val node: WasmNodeJsEnvSpec = extensions.getByType()
        with(node) { task.dependsOn(project.nodeJsSetupTaskProvider) }
        task.node.set(node.executable)
        task.nodeVersion.set(node.version)
    }
}

/** The name of the compilation of the tests of the design, as in `wasmJsPenpotTest`. */
internal const val PenpotTestCompilation: String = "penpotTest"
