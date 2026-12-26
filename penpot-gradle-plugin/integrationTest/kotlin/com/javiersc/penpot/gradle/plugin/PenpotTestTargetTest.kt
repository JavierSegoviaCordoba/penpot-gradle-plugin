package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet

/** The Kotlin target that compiles what draws the design in its tests. */
internal class PenpotTestTargetTest : GradleProjectTest() {

    @Test
    fun `with wasmJs the tests are a compilation of it that sees main, out of the build of the app 1`() {
        testProject(hasWasm = true) { kotlin ->
            kotlin.targets.names.shouldNotContain("penpotDesign")
            val wasm = kotlin.targets.getByName("wasmJs")
            val tests = wasm.compilations.getByName("penpotTest")
            tests.associatedCompilations.map { it.name }.shouldContain("main")
            val compile: String = tests.compileKotlinTaskName
            val assemble: Task = tasks.getByName("assemble")
            transitiveDependencies(assemble).shouldNotContain(compile)
            // `penpotTest` does compile it
            transitiveDependencies(tasks.getByName(PenpotTestTask.NAME)).shouldContain(compile)
        }
    }

    @Test
    fun `without wasmJs a web target of its own has no link to the source sets of the project 1`() {
        testProject(hasWasm = false) { kotlin ->
            val target = kotlin.targets.getByName("penpotDesign")
            val main: KotlinSourceSet = target.compilations.getByName("main").defaultSourceSet
            main.dependsOn.shouldBeEmpty()
            target.compilations.names.shouldContain("penpotTest")
            // The build of the app has nothing to compile nor to pack of it
            val assemble: Task = tasks.getByName("assemble")
            transitiveDependencies(assemble)
                .filter { it.contains("PenpotDesign", ignoreCase = true) }
                .filter { it.startsWith("compile") || it.endsWith("Jar") }
                .filter { tasks.getByName(it).enabled }
                .shouldBeEmpty()
            // Its main isn't even compiled by the project
            tasks
                .getByName(target.compilations.getByName("main").compileKotlinTaskName)
                .enabled
                .shouldBe(false)
            // It never gets the project's `commonMain`
            kotlin.sourceSets.getByName("commonMain").dependsOn.shouldBeEmpty()
        }
    }

    @Test
    fun `without wasmJs a target that ends linked to commonMain says what to do 1`() {
        shouldThrow<Exception> {
                testProject(
                    hasWasm = false,
                    beforeEvaluate = { kotlin ->
                        // As `all { dependsOn(commonMain) }` of a build script does
                        kotlin.sourceSets
                            .matching { it.name == "penpotDesignMain" }
                            .all {
                                it.dependsOn(kotlin.sourceSets.getByName("commonMain"))
                            }
                    },
                ) {
                    tasks.getByName(PenpotTestTask.NAME)
                }
            }
            .stackTraceToString()
            .run {
                shouldContain("The tests of Penpot need a web target out of the source sets")
                shouldContain("`penpotDesignMain` depends on `commonMain`")
                shouldContain("Add `wasmJs { browser() }`")
            }
    }

    /** The names of the tasks that [task] needs, and the ones that those need. */
    private fun Project.transitiveDependencies(task: Task): Set<String> {
        val seen: MutableSet<Task> = linkedSetOf()
        fun visit(current: Task) {
            // The tasks of npm can't say their dependencies without Node
            val dependencies: Set<Task> =
                try {
                    current.taskDependencies.getDependencies(current)
                } catch (_: org.gradle.api.internal.tasks.TaskDependencyResolveException) {
                    emptySet()
                }
            dependencies.forEach { if (seen.add(it)) visit(it) }
        }
        visit(task)
        return seen.map(Task::getName).toSet()
    }

    @OptIn(ExperimentalWasmDsl::class)
    private fun testProject(
        hasWasm: Boolean,
        beforeEvaluate: Project.(KotlinMultiplatformExtension) -> Unit = {},
        test: Project.(KotlinMultiplatformExtension) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.javiersc.penpot")
            val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
            kotlin.jvm()
            if (hasWasm) kotlin.wasmJs { nodejs() }
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                components()
                testing { it.components() }
            }
            beforeEvaluate(kotlin)
            evaluate()
            test(kotlin)
        }
    }
}
