package com.javiersc.penpot.gradle.plugin.internal.inspector

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * The rule of the ids of `com.javiersc.storybook`: the title of a story is
 * `Components/<group>/<composable>`, its export is `Story`, and Storybook makes the id of both. If
 * that plugin changes it, the links of the inspector have to change here too.
 */
class PenpotInspectorStoriesTest {

    @Test
    fun `the story of a component is in the folder of its group in Penpot`() {
        address("Inputs & controls / text link", "TextLink")
            .shouldBe(
                "http://localhost:6006/?path=/story/components-inputs-controls-textlink--story"
            )
        address("Cards & lists / Rows / card", "RowsCard")
            .shouldBe(
                "http://localhost:6006/?path=/story/components-cards-lists-rows-rowscard--story"
            )
    }

    @Test
    fun `the letters of any language stay and the signs are only one`() {
        address("Años (2026) / día", "Día")
            .shouldBe("http://localhost:6006/?path=/story/components-años-2026-día--story")
    }

    @Test
    fun `the address of Storybook can end with a bar`() {
        PenpotInspectorStories.address("https://design.example.com/book/", "Actions / tag", "Tag")
            .shouldBe("https://design.example.com/book/?path=/story/components-actions-tag--story")
    }

    @Test
    fun `a component without a group has a place that only its plugin knows`() {
        address("tag", "Tag").shouldBeNull()
    }

    private fun address(component: String, function: String): String? =
        PenpotInspectorStories.address("http://localhost:6006", component, function)
}
