package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliCombination
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFaultPictures
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.test.Test
import org.junit.jupiter.api.io.TempDir

internal class PenpotFixesPageTest {

    @TempDir lateinit var directory: File

    @Test
    fun `the page has the faults with the paths of their pictures 1`() {
        val faults: List<PenpotFault> =
            listOf(
                PenpotFault(
                    id = "card-line-color",
                    file = "Sample </script>",
                    layer = "Cards / card > line",
                    problem = "Its color is a raw value",
                    repair =
                        CliRepair.Sure(
                            "Apply the token `color.line`",
                            listOf(
                                CliFaultPictures(
                                    CliCombination.AsSaved,
                                    "before/card.png",
                                    "after/card.png",
                                )
                            ),
                        ),
                ),
                PenpotFault(
                    id = "card-title-color",
                    file = "Sample",
                    layer = "Cards / card > title",
                    problem = "Two tokens have this color",
                    repair = CliRepair.Proposed("Apply the token `color.ink`", emptyList()),
                ),
            )

        val page: File = PenpotFixesPage.write(faults, directory, "./gradlew penpotApply")

        page.name.shouldBe("index.html")
        val text: String = page.readText()
        text.shouldContain(""""before":"before/card.png"""")
        text.shouldContain(""""after":"after/card.png"""")
        text.shouldContain(""""command":"./gradlew penpotApply"""")
        text.shouldContain(""""type":"proposed"""")
        // A name can't close the script
        text.shouldNotContain("Sample </script>")
        // The style is the one of the other page
        text.shouldNotContain("PENPOT_")
    }
}
