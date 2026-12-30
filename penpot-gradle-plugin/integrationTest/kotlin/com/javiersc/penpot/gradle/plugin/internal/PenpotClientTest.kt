package com.javiersc.penpot.gradle.plugin.internal

import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.OutputStream
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
    fun `an answer that stops halfway ends with an error 1`() {
        val release = CountDownLatch(1)
        drippingServer({ body ->
            body.write("{".toByteArray())
            body.flush()
            release.await(30, TimeUnit.SECONDS)
        }) { url ->
            val client = PenpotClient(url, "secret", silence = Duration.ofMillis(300))
            try {
                shouldThrow<PenpotUnreachableException> { client.file("f") }
                    .message
                    .orEmpty()
                    .shouldContain("the answer stopped halfway")
            } finally {
                release.countDown()
            }
        }
    }

    @Test
    fun `an answer that is slow and goes on is read whole 1`() {
        drippingServer({ body ->
            "{\"ok\":1}"
                .forEach {
                    Thread.sleep(200)
                    body.write(it.code)
                    body.flush()
                }
        }) { url ->
            // It takes more than a silence, and is never silent for so long
            PenpotClient(url, "secret", silence = Duration.ofMillis(1_000))
                .file("f")
                ?.json
                .shouldBe("{\"ok\":1}")
        }
    }

    /** A server whose answers have the bytes that [write] gives, when it gives them. */
    private fun drippingServer(write: (OutputStream) -> Unit, test: (url: String) -> Unit) {
        val threads = Executors.newCachedThreadPool()
        val server: HttpServer =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                executor = threads
                createContext("/") { exchange ->
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use(write)
                }
                start()
            }
        try {
            test("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
            threads.shutdownNow()
        }
    }

    @Test
    fun `unreachable penpot is its own error 1`() {
        penpot.stop()
        shouldThrow<PenpotUnreachableException> { client.file("f") }
            .message
            .orEmpty()
            .shouldContain("Penpot can't be reached at ${penpot.url}/api/rpc/command/get-file?id=f")
    }
}
