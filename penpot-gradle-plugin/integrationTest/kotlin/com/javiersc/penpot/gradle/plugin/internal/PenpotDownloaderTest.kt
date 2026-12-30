package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.logging.Logging

/** The download of a design into its folder, against a local server. */
internal class PenpotDownloaderTest {

    private val penpot = FakePenpot()

    private val root: File = createTempDirectory("download").toFile()

    private val folder = PenpotDesignFolder(root.resolve("design"))

    private val client = PenpotClient(penpot.url, "secret")

    private val downloader =
        PenpotDownloader(
            folder = folder,
            stateFile = root.resolve("state.json"),
            temporary = root.resolve("temporary"),
            server = penpot.url,
            logger = Logging.getLogger(PenpotDownloaderTest::class.java),
        )

    @AfterTest
    fun delete() {
        penpot.close()
        root.deleteRecursively()
    }

    private fun file(name: String, revision: Int, image: String? = null): String {
        val layer: String =
            image?.let { """"fill": { "id": "$it", "mtype": "image/png" }""" } ?: """"fill": null"""
        return """{"name":"$name","revn":$revision,"data":{"objects":{"x":{$layer}}}}"""
    }

    private fun add(id: String, name: String, revision: Int, image: String? = null) {
        penpot.files[id] =
            FakePenpot.File(file(name, revision, image), "\"$id-$revision\"", listOf("lib"))
    }

    private fun downloads(): List<String> =
        penpot.requests.filter { it.startsWith("GET get-file?") }

    @Test
    fun `the files, their images and their libraries are saved 1`() {
        add("a", "Library", 1)
        add("b", "Shop", 3, image = "img-1")
        penpot.media["img-1"] = byteArrayOf(7)
        downloader.download(client, listOf("a", "b"), version = null).shouldBe(true)
        folder
            .entries()
            .map { it.id to it.name }
            .shouldContainExactly("a" to "Library", "b" to "Shop")
        folder.entries().first().libraries.shouldContainExactly("lib")
        folder.jsonFile("b").readText().shouldContain(""""revn":3""")
        folder.image("img-1").toList().shouldBe(listOf<Byte>(7))
        downloader.isUsable(listOf("a", "b"), version = null).shouldBe(true)
        downloader.isUsable(listOf("a"), version = null).shouldBe(false)
        downloader.isUsable(listOf("a", "b"), version = "1.0.0").shouldBe(false)
    }

    @Test
    fun `a file that has not changed is asked with its etag and says no change 1`() {
        add("a", "Library", 1)
        downloader.download(client, listOf("a"), null).shouldBe(true)
        penpot.requests.clear()
        downloader.download(client, listOf("a"), null).shouldBe(false)
        folder.jsonFile("a").readText().shouldContain(""""revn":1""")
        // The libraries are asked every time, as an `ETag` doesn't change with them
        penpot.requests.shouldContainExactly(
            "GET get-file?id=a",
            "GET get-file-libraries?file-id=a",
        )
        add("a", "Library", 2)
        downloader.download(client, listOf("a"), null).shouldBe(true)
        folder.jsonFile("a").readText().shouldContain(""""revn":2""")
    }

    @Test
    fun `an image that is saved is not downloaded again 1`() {
        add("a", "Library", 1, image = "img-1")
        penpot.media["img-1"] = byteArrayOf(7)
        downloader.download(client, listOf("a"), null)
        add("a", "Library", 2, image = "img-1")
        penpot.requests.clear()
        downloader.download(client, listOf("a"), null)
        penpot.requests.filter { it.contains("img-1") }.shouldBe(emptyList())
    }

    @Test
    fun `an image that is not in penpot any more is left out 1`() {
        add("a", "Library", 1, image = "gone")
        downloader.download(client, listOf("a"), null)
        folder.imageFile("gone").exists().shouldBe(false)
        folder.entries().single().id.shouldBe("a")
    }

    @Test
    fun `an image that is not any layer's any more is removed 1`() {
        add("a", "Library", 1, image = "img-1")
        penpot.media["img-1"] = byteArrayOf(7)
        downloader.download(client, listOf("a"), null)
        add("a", "Library", 2)
        downloader.download(client, listOf("a"), null)
        folder.imageFile("img-1").exists().shouldBe(false)
        folder.list.exists().shouldBe(true)
    }

    @Test
    fun `a download that fails halfway leaves the last design 1`() {
        add("a", "Library", 1)
        add("b", "Shop", 1)
        downloader.download(client, listOf("a", "b"), null)
        add("a", "Library", 2)
        penpot.files.remove("b")
        shouldThrow<PenpotAnswerException> { downloader.download(client, listOf("a", "b"), null) }
        folder.jsonFile("a").readText().shouldContain(""""revn":1""")
        folder.jsonFile("b").readText().shouldContain(""""revn":1""")
    }

    @Test
    fun `a fixed version is downloaded from the versions, and only one 1`() {
        add("a", "Library", 5)
        penpot.versions["a"] =
            mutableListOf(
                FakePenpot.Version("v1", "1.0.0", file("Library", 2)),
                FakePenpot.Version("v2", "2.0.0", file("Library", 4)),
            )
        downloader.download(client, listOf("a"), version = "1.0.0").shouldBe(true)
        folder.jsonFile("a").readText().shouldContain(""""revn":2""")
        downloader.isUsable(listOf("a"), version = "1.0.0").shouldBe(true)
        shouldThrow<GradleException> { downloader.download(client, listOf("a"), "9.9.9") }
            .message
            .shouldBe("The Penpot file a has no version named `9.9.9`")
        penpot.versions.getValue("a").add(FakePenpot.Version("v3", "1.0.0", file("Library", 3)))
        shouldThrow<GradleException> { downloader.download(client, listOf("a"), "1.0.0") }
            .message
            .orEmpty()
            .shouldContain("has 2 versions named `1.0.0`")
    }

    @Test
    fun `without connection the error is its own and the design stays 1`() {
        add("a", "Library", 1)
        downloader.download(client, listOf("a"), null)
        penpot.stop()
        shouldThrow<PenpotUnreachableException> { downloader.download(client, listOf("a"), null) }
        folder.jsonFile("a").readText().shouldContain(""""revn":1""")
        downloader.isUsable(listOf("a"), null).shouldBe(true)
    }
}
