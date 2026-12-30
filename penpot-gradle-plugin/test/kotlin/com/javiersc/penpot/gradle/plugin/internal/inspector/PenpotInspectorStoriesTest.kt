package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.storyAnnotation
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class PenpotInspectorStoriesTest {

    @Test
    fun `the link has the id that the annotation asks for`() {
        val id = "com-example-design-rowscard"
        storyAnnotation("Cards & lists / Rows / card", "com.example.design", "RowsCard")
            .shouldContain("id = \"$id\"")
        storyAddress("http://localhost:6006", "com.example.design", "RowsCard")
            .shouldBe("http://localhost:6006/?path=/story/$id--story")
    }

    @Test
    fun `the address of Storybook can end with a bar`() {
        storyAddress("https://design.example.com/book/", "com.example.design", "Tag")
            .shouldBe("https://design.example.com/book/?path=/story/com-example-design-tag--story")
    }
}
