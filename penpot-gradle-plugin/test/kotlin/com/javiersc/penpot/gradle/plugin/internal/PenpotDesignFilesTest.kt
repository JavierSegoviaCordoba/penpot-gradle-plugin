package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The names of the components and of the boards, and the folder that the design is saved in. */
internal class PenpotDesignFilesTest {

    private val directory: File = createTempDirectory("design").toFile()

    private val folder = PenpotDesignFolder(directory)

    @AfterTest
    fun delete() {
        directory.deleteRecursively()
    }

    private fun board(screen: String, width: String, app: String? = null): JsonObject =
        Json.parseToJsonElement(
            """{ "screen": "$screen", "width": "$width"${app?.let { """, "app": "$it"""" }.orEmpty()} }"""
        ) as JsonObject

    @Test
    fun `each component has the group of its name 1`() {
        PenpotComponentFiles.path("Inputs / Text field").shouldBe("inputs/text-field.json")
        PenpotComponentFiles.group("Inputs / Text field").shouldBe("inputs")
        PenpotComponentFiles.group("Button").shouldBe("")
        PenpotComponentFiles.path("").shouldBe("component.json")
    }

    @Test
    fun `each board has the flow and the app of its screen 1`() {
        PenpotScreenFiles.path(board("Orders · Detail", "wide"))
            .shouldBe("orders/detail.wide.json")
        PenpotScreenFiles.path(board("Orders · Share (dialog)", "wide"))
            .shouldBe("orders/share.dialog.wide.json")
        PenpotScreenFiles.path(board("Orders · Share / Done (sheet)", "narrow"))
            .shouldBe("orders/share-done.sheet.narrow.json")
        PenpotScreenFiles.path(board("History", "wide")).shouldBe("history/history.wide.json")
        PenpotScreenFiles.path(board("History", "wide", app = "shop"))
            .shouldBe("shop/history/history.wide.json")
        PenpotScreenFiles.flow(board("History", "wide", app = "shop")).shouldBe("shop/history")
    }

    @Test
    fun `the list of files is written once and read again 1`() {
        folder.entries().shouldBeEmpty()
        val entries =
            listOf(
                PenpotDesignFolder.Entry("a-1", "Library", "a-1.json", libraries = listOf("b-2")),
                PenpotDesignFolder.Entry("b-2", "Shop", "b-2.json"),
            )
        folder.write(entries)
        folder.entries().shouldBe(entries)
        folder.list.setLastModified(0)
        folder.write(entries)
        // The same list isn't written again
        folder.list.lastModified().shouldBe(0)
    }

    @Test
    fun `the folder has a design only if every file of it is there 1`() {
        folder.write(
            listOf(
                PenpotDesignFolder.Entry("a-1", "Library", "a-1.json"),
                PenpotDesignFolder.Entry("b-2", "Shop", "b-2.json"),
            )
        )
        folder.jsonFile("a-1").writeText("{}")
        folder.has(listOf("a-1", "b-2")).shouldBe(false)
        folder.jsonFile("b-2").writeText("{}")
        folder.has(listOf("b-2", "a-1")).shouldBe(true)
        // Another list of ids is another design
        folder.has(listOf("a-1")).shouldBe(false)
    }

    @Test
    fun `a file or an image that isn't in the folder says which one 1`() {
        shouldThrow<PenpotGenerationException> { folder.json("a-1") }
            .message
            .orEmpty()
            .shouldContain("The Penpot file a-1 isn't in")
        shouldThrow<PenpotGenerationException> { folder.image("img-1") }
            .message
            .orEmpty()
            .shouldContain("The image img-1 of the design isn't in")
        folder.imageFile("img-1").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(1, 2))
        }
        folder.image("img-1").toList().shouldBe(listOf<Byte>(1, 2))
    }

    @Test
    fun `the images of a file are the ids of the layers with a media type 1`() {
        val file =
            Json.parseToJsonElement(
                """
                { "objects": { "x": { "fills": [{ "fillImage": { "id": "img-2", "mtype": "image/png" } }] },
                  "y": [{ "id": "img-1", "mtype": "image/jpeg" }, { "id": "not-an-image" }] } }
                """
            )
        PenpotDesignFolder.imagesOf(file).toList().shouldBe(listOf("img-1", "img-2"))
    }
}
