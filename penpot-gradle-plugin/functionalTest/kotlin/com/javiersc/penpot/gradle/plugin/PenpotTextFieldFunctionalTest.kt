package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotLibraries
import com.javiersc.penpot.gradle.plugin.internal.RequireDrawn
import com.javiersc.penpot.gradle.plugin.internal.SelectableTextField
import com.javiersc.penpot.gradle.plugin.internal.SelectableTextFieldImports
import com.javiersc.penpot.gradle.plugin.internal.TakenInput
import com.javiersc.penpot.gradle.plugin.internal.TakenInputImports
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test
import org.gradle.testkit.runner.TaskOutcome

/**
 * The generated text field, in a window: it is typed in as a person does. The other code of its
 * project is run too, as what fails for a combination of variants that isn't drawn.
 */
internal class PenpotTextFieldFunctionalTest : GradleTestKitTest() {

    @Test
    fun `nothing that is typed in a field is lost 1`() {
        gradleTestKitTest("penpot-text-field") {
            projectDir.resolve("src/main/kotlin/Field.kt").writeField()
            projectDir
                .resolve("src/main/kotlin/RequireDrawn.kt")
                .writeText(
                    "package com.example.design\n\n" +
                        RequireDrawn.replace("private fun", "internal fun")
                )
            // The one that the plugin adds to the projects
            val composeVersion: String = PenpotLibraries.ofTests().first().substringAfterLast(":")
            gradlew("test", "-Pcompose.version=$composeVersion", "--no-scan")
                .task(":test")
                .shouldNotBeNull()
                .outcome
                .shouldBe(TaskOutcome.SUCCESS)
        }
    }

    private fun File.writeField() {
        parentFile.mkdirs()
        val imports: String =
            (SelectableTextFieldImports + TakenInputImports).distinct().sorted().joinToString(
                "\n"
            ) {
                "import $it"
            }
        // Its test is in another file
        val field: String =
            SelectableTextField.replace(
                "private fun SelectableTextField",
                "internal fun SelectableTextField",
            )
        writeText("package com.example.design\n\n$imports\n\n$field\n$TakenInput")
    }
}
