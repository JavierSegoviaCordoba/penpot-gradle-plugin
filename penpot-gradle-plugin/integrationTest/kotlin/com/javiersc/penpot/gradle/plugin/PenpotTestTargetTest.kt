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
import org.gradle.kotlin.dsl.get
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile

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

    @Test
    fun `without wasmJs the tests compile the files that the build says for the theme 1`() {
        val file = "src/commonMain/kotlin/TestTheme.kt"
        testProject(
            hasWasm = false,
            beforeEvaluate = {
                projectDir.resolve(file).apply { parentFile.mkdirs() }.writeText("package a")
                projectDir.resolve("src/commonMain/kotlin/Other.kt").writeText("package a")
                testing { it.theme("com.example.design.TestTheme", file) }
            },
        ) { kotlin ->
            tasks.getByName(PenpotTestTask.NAME)
            val tests = kotlin.targets.getByName("penpotDesign").compilations["penpotTest"]
            val compile: Kotlin2JsCompile =
                tasks.withType(Kotlin2JsCompile::class.java).getByName(tests.compileKotlinTaskName)
            compile.sources.files
                .map { it.name }
                .run {
                    shouldContain("TestTheme.kt")
                    shouldNotContain("Other.kt")
                }
        }
    }

    @Test
    fun `without wasmJs a theme without its file says what to write 1`() {
        fun message(vararg files: String): String =
            shouldThrow<Exception> {
                    testProject(
                        hasWasm = false,
                        beforeEvaluate = {
                            testing { it.theme("com.example.design.TestTheme", *files) }
                        },
                    ) {
                        tasks.getByName(PenpotTestTask.NAME)
                    }
                }
                .stackTraceToString()
        message().run {
            shouldContain("need the file of `com.example.design.TestTheme`")
            shouldContain(
                "`theme(\"com.example.design.TestTheme\", \"src/commonMain/kotlin/TestTheme.kt\")`"
            )
        }
        message("src/Missing.kt").run {
            shouldContain("The files of the theme of the tests of Penpot don't exist")
            shouldContain("Missing.kt")
        }
    }

    private fun Project.testing(configure: (PenpotTesting) -> Unit) {
        extensions.getByType<PenpotExtension>().testing { configure(it) }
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
