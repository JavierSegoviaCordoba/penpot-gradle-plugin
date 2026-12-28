package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.testkit.test.extensions.GradleTestKitTest
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.net.InetSocketAddress
import kotlin.test.Test
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome

/**
 * A Kotlin Multiplatform project downloads its design from a Penpot server and generates its theme,
 * reusing what has not changed, and a project without `wasmJs` doesn't publish the target of the
 * tests.
 */
internal class PenpotPluginFunctionalTest : GradleTestKitTest() {

    private val file: String =
        """
        {"name":"Library","revn":1,"data":{"tokensLib":{
          "base":{"color":{"ink":{"${'$'}type":"color","${'$'}value":"#1C2B33"}}},
          "${'$'}themes":[{"name":"Light","group":"Mode","selectedTokenSets":{"base":"enabled"}}],
          "${'$'}metadata":{"tokenSetOrder":["base"]}
        }}}
        """
            .trimIndent()

    @Test
    fun `download the design and generate the theme, and reuse what has not changed 1`() {
        val requests: MutableList<String> = mutableListOf()
        val server: HttpServer =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/api/rpc/command/") { exchange ->
                    val command: String = exchange.requestURI.path.substringAfterLast("/")
                    requests += command
                    when (command) {
                        "get-file" ->
                            if (exchange.requestHeaders.getFirst("If-None-Match") == "\"one\"") {
                                exchange.reply(304)
                            } else {
                                exchange.responseHeaders.add("ETag", "\"one\"")
                                exchange.reply(200, file)
                            }
                        "get-file-libraries" -> exchange.reply(200, "[]")
                        else -> exchange.reply(404)
                    }
                }
                start()
            }
        try {
            gradleTestKitTest("penpot") {
                val arguments: Array<String> =
                    arrayOf(
                        "penpotGenerate",
                        "-Pdesign.server=http://127.0.0.1:${server.address.port}",
                        "-PPENPOT_ACCESS_TOKEN=secret",
                        "--configuration-cache",
                        "-Dorg.gradle.unsafe.isolated-projects=true",
                        "--no-scan",
                    )
                val build: BuildResult = gradlew(*arguments)
                build.outcome(":penpotDownload").shouldBe(TaskOutcome.SUCCESS)
                build.outcome(":penpotGenerate").shouldBe(TaskOutcome.SUCCESS)
                with(
                    projectDir.resolve(
                        "build/generated/penpot/kotlin/com/example/design/SampleTheme.kt"
                    )
                ) {
                    readText().shouldContain("public object SampleTheme {\n")
                    readText().shouldContain("MaterialTheme(")
                }
                requests.shouldBe(listOf("get-file", "get-file-libraries"))

                requests.clear()
                val reused: BuildResult = gradlew(*arguments)
                reused.output.shouldContain("Reusing configuration cache")
                // It asks Penpot every time, and Penpot says that nothing changed
                reused.outcome(":penpotDownload").shouldBe(TaskOutcome.SUCCESS)
                reused.outcome(":penpotGenerate").shouldBe(TaskOutcome.UP_TO_DATE)
                requests.shouldBe(listOf("get-file", "get-file-libraries"))
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `a project without wasmJs doesn't publish the target of the tests 1`() {
        gradleTestKitTest("penpot-publication") {
            gradlew(
                "generateMetadataFileForKotlinMultiplatformPublication",
                "--no-scan",
            )
            val module: String =
                projectDir.resolve("build/publications/kotlinMultiplatform/module.json").readText()
            module.shouldContain("\"name\": \"jvmApiElements-published\"")
            module.shouldNotContain("penpotDesign")
        }
    }

    private fun BuildResult.outcome(task: String): TaskOutcome =
        task(task).shouldNotBeNull().outcome

    private fun HttpExchange.reply(status: Int, body: String? = null) {
        if (body == null) {
            sendResponseHeaders(status, -1)
        } else {
            val bytes: ByteArray = body.toByteArray()
            sendResponseHeaders(status, bytes.size.toLong())
            responseBody.write(bytes)
        }
        close()
    }
}
