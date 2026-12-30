package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PenpotStoryAnnotationsTest {

    @Test
    fun `with Storybook each component says its folder, the one of its Penpot group`() {
        generated(storybook = true)
            .shouldContain(
                "@com.javiersc.storybook.StoryComponent(group = \"Cards & lists/Rows\", " +
                    "id = \"com-example-design-rowscard\")\n" +
                    "@Composable\n" +
                    "public fun RowsCard("
            )
    }

    @Test
    fun `a component without a group has only its id, with lowercase letters and digits`() {
        storyAnnotation("día", "com.example.my_design", "Día2")
            .shouldBe("@com.javiersc.storybook.StoryComponent(id = \"com-example-my-design-día2\")")
    }

    @Test
    fun `without Storybook nothing is annotated`() {
        generated(storybook = false).shouldNotContain("StoryComponent")
    }

    private fun generated(storybook: Boolean): String =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """
                        { "components": { "Cards & lists / Rows / card": [{
                          "properties": {},
                          "root": { "name": "card", "type": "frame", "width": 300, "height": 40,
                            "layout": "flex", "layoutFlexDir": "column",
                            "layoutItemHSizing": "auto", "layoutItemVSizing": "auto" }
                        }] } }
                        """
                    ),
                tokens = PenpotTokens.parse("""{ "${'$'}themes": [] }"""),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                        storybook = storybook,
                    ),
            )
            .generate()
            .files
            .single { it.fileName.endsWith("Card.kt") }
            .content
}
