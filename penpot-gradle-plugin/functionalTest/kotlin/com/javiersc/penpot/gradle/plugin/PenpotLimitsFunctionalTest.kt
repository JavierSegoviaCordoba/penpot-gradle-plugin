package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotFixesHistory
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test

/** What a build does with a program that never ends, and with a design with faults. */
internal class PenpotLimitsFunctionalTest : GradleTestKitTest() {

    @Test
    fun `a penpot-cli that hangs ends with the limit of its task 1`() {
        gradleTestKitTest("penpot-limits") {
            val cli: File = projectDir.resolve("cli/main.mjs").apply { parentFile.mkdirs() }
            cli.writeText("console.error('... waiting for Penpot')\nsetInterval(() => {}, 1000)\n")
            PenpotFixesHistory(projectDir.resolve(".gradle/penpot/fixes.txt"))
                .add("job-1", "2025-01-01T00:00:00Z", listOf("button-color"))
            val output: String =
                withArguments(
                        "penpotUndo",
                        "-Ppenpot.cli=${cli.invariantSeparatorsPath}",
                        "-PPENPOT_ACCESS_TOKEN=secret",
                        "--no-scan",
                    )
                    .buildAndFail()
                    .output
            output.shouldContain("... waiting for Penpot")
            output.shouldContain("Timeout has been exceeded")
        }
    }

    @Test
    fun `the boxes in the place of the faults are asked for with a property 1`() {
        gradleTestKitTest("penpot-limits") {
            gradlew("strict", "--no-scan").output.shouldContain("strict: [true, true]")
            gradlew("strict", "-Ppenpot.boxes=true", "--no-scan")
                .output
                .shouldContain("strict: [false, false]")
        }
    }
}
