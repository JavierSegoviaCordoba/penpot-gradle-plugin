package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.io.File
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.io.TempDir

/** What is kept in memory of the files of a design. */
internal class PenpotDesignReaderTest {

    @TempDir lateinit var directory: File

    @Test
    fun `what Penpot computes of a layer isn't kept, wherever it is 1`() {
        read(
                """{ "objects": { "a": { "name": "title", "points": [{ "x": 1 }],
                "children": [{ "width": 20, "positionData": {} }] } } }"""
            )
            .shouldBe(
                Json.parseToJsonElement(
                    """{ "objects": { "a": { "name": "title", "children": [{ "width": 20 }] } } }"""
                )
            )
    }

    @Test
    fun `a whole file is read as its pages, their layers and the rest of it 1`() {
        fun file(computed: String): String =
            """
            { "id": "file", "data": {
              "pagesIndex": { "page": { "name": "Page", "objects": {
                "layer": { "name": "title", "width": 20.5, "hidden": null $computed },
                "empty": {} } } },
              "components": { "one": { "name": "tag" $computed } }, "options": [1, "two", true] } }
            """
        read(file(computed = """, "points": [{ "x": 1 }]"""))
            .shouldBe(Json.parseToJsonElement(file(computed = "")))
    }

    @Test
    fun `the same value of two files is once in memory 1`() {
        val reader = PenpotDesignReader()
        val one: JsonObject = read("""{ "sizing": "auto" }""", reader)
        val other: JsonObject = read("""{ "layout": "auto" }""", reader)
        one.getValue("sizing").shouldBeSameInstanceAs(other.getValue("layout"))
    }

    private fun read(json: String, reader: PenpotDesignReader = PenpotDesignReader()): JsonObject {
        val file: File = directory.resolve("design.json")
        file.writeText(json)
        return reader.read(file) as JsonObject
    }
}
