package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.AfterTest
import kotlin.test.Test
import org.gradle.api.GradleException

/** The Penpot API calls, against a local server: the tests never call Penpot. */
internal class PenpotClientTest {

    private val penpot = FakePenpot()

    private val client = PenpotClient(server = penpot.url, token = "secret")

    @AfterTest
    fun stop() {
        penpot.close()
    }

    @Test
    fun `a file comes with its etag 1`() {
        penpot.files["file-1"] = FakePenpot.File("""{"data":{}}""", "\"revn-42\"")
        val file: PenpotDownloadedFile = checkNotNull(client.file("file-1"))
        file.json.shouldBe("""{"data":{}}""")
        file.etag.shouldBe("\"revn-42\"")
        penpot.requests.shouldContainExactly("GET get-file?id=file-1")
    }

    @Test
    fun `a file that has not changed is not downloaded again 1`() {
        penpot.files["file-1"] = FakePenpot.File("""{"data":{}}""", "\"revn-42\"")
        client.file("file-1", etag = "\"revn-42\"").shouldBe(null)
        penpot.files.getValue("file-1").etag = "\"revn-43\""
        checkNotNull(client.file("file-1", etag = "\"revn-42\"")).etag.shouldBe("\"revn-43\"")
    }

    @Test
    fun `the libraries of a file are the direct ones, in order 1`() {
        penpot.files["file-1"] = FakePenpot.File("{}", "e", libraries = listOf("b", "a"))
        client.libraries("file-1").shouldContainExactly("a", "b")
    }

    @Test
    fun `the versions of a file and one of them 1`() {
        penpot.versions["file-1"] =
            mutableListOf(
                FakePenpot.Version("v1", "1.0.0", """{"name":"old"}"""),
                FakePenpot.Version("v2", "1.1.0", """{"name":"new"}"""),
            )
        client.versions("file-1").map { it.label }.shouldContainExactly("1.0.0", "1.1.0")
        client.fileVersion("file-1", "v1").shouldBe("""{"name":"old"}""")
    }

    @Test
    fun `the bytes of an image 1`() {
        penpot.media["img-1"] = byteArrayOf(1, 2, 3)
        client.media("img-1").toList().shouldBe(listOf<Byte>(1, 2, 3))
    }

    @Test
    fun `a missing file or image is an answer with its status 1`() {
        shouldThrow<PenpotAnswerException> { client.file("none") }
            .run {
                status.shouldBe(404)
                message.shouldBe(
                    "Penpot answered ${penpot.url}/api/rpc/command/get-file?id=none with 404: the file doesn't exist"
                )
            }
        shouldThrow<PenpotAnswerException> { client.media("none") }.status.shouldBe(404)
    }

    @Test
    fun `the server of the address may end with a slash 1`() {
        penpot.files["file-1"] = FakePenpot.File("{}", "e")
        PenpotClient(server = "${penpot.url}/", token = "secret").file("file-1")
        penpot.requests.shouldContainExactly("GET get-file?id=file-1")
    }

    @Test
    fun `wrong token fails without showing it 1`() {
        val message: String =
            shouldThrow<GradleException> {
                    PenpotClient(server = penpot.url, token = "wrong").file("file-1")
                }
                .message
                .orEmpty()
        message.shouldBe(
            "Penpot answered ${penpot.url}/api/rpc/command/get-file?id=file-1 with 403: the " +
                "access token is not valid or has no access to the file"
        )
        message.shouldNotContain("wrong")
    }

    @Test
    fun `unreachable penpot is its own error 1`() {
        penpot.stop()
        shouldThrow<PenpotUnreachableException> { client.file("f") }
            .message
            .shouldBe("Penpot can't be reached at ${penpot.url}/api/rpc/command/get-file?id=f")
    }
}
