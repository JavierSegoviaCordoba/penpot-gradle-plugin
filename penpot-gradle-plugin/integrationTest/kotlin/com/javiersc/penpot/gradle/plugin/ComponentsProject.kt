package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** A click on a layer, with the effects of the theme. */
internal fun clickable(onClick: String, role: String? = null): Regex =
    Regex(
        """Modifier\.clickable\(\n\s+enabled = true,\n""" +
            (role?.let { """\s+role = Role\.$it,\n""" } ?: "") +
            """\s+interactionSource = null,\n\s+indication = effects,\n""" +
            """\s+onClick = $onClick,\n"""
    )

internal fun GradleProjectTest.componentsProject(
    fixture: String,
    tokens: String = "tokens",
    components: PenpotExtension.Components.() -> Unit = {},
    test: Project.(PenpotGenerateTask) -> Unit,
) {
    gradleProjectTest(name = "sample-design") {
        group = "com.example"
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.javiersc.penpot")
        extensions.getByType<KotlinMultiplatformExtension>().jvm()
        extensions.getByType<PenpotExtension>().apply {
            fileId(SampleFileId)
            packageName("com.example.design")
            name("Sample")
            components {
                it.strict(false)
                it.components()
            }
        }
        evaluate()
        tokensFile.writeFixture("$tokens.json")
        componentsFile.writeFixture("components/$fixture.json")
        test(generateTask())
    }
}

internal fun Project.generatedTheme(): String {
    val generate: PenpotGenerateTask = generateTask()
    generate.generateFiles()
    return generate.generated("SampleTheme")
}
