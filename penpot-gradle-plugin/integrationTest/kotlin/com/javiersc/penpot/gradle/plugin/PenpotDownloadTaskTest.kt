package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.FakePenpot
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.tasks.PenpotDownloadTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** `penpotDownload`, against a local server: it is the only task that reads Penpot. */
internal class PenpotDownloadTaskTest : GradleProjectTest() {

    private fun FakePenpot.library(revision: Int = 1) {
        files[SampleFileId] =
            FakePenpot.File(
                """{"name":"Library","revn":$revision,"data":{"tokensLib":{}}}""",
                "\"revn-$revision\"",
            )
    }

    @Test
    fun `it downloads the files, and asks again only if they changed 1`() {
        FakePenpot().use { penpot ->
            penpot.library()
            downloadProject(penpot) { download, folder ->
                download.run()
                folder.entries().map { it.name }.shouldContainExactly("Library")
                folder.jsonFile(SampleFileId).readText().shouldContain("\"revn\":1")
                penpot.requests.clear()
                download.run()
                // The same `ETag` is a `304`, and the libraries are asked every time
                penpot.requests.shouldContainExactly(
                    "GET get-file?id=$SampleFileId",
                    "GET get-file-libraries?file-id=$SampleFileId",
                )
                penpot.library(revision = 2)
                download.run()
                folder.jsonFile(SampleFileId).readText().shouldContain("\"revn\":2")
            }
        }
    }

    @Test
    fun `offline it leaves the last design, and without one it fails 1`() {
        FakePenpot().use { penpot ->
            penpot.library()
            downloadProject(penpot) { download, folder ->
                download.offline.set(true)
                shouldThrow<GradleException> { download.run() }
                    .message
                    .orEmpty()
                    .shouldContain("There is no design downloaded before to use in its place")
                download.offline.set(false)
                download.run()
                penpot.requests.clear()
                download.offline.set(true)
                download.run()
                penpot.requests.shouldBe(emptyList())
                folder.jsonFile(SampleFileId).readText().shouldContain("\"revn\":1")
            }
        }
    }

    @Test
    fun `without a token it fails with how to give it, or keeps the last design 1`() {
        FakePenpot().use { penpot ->
            penpot.library()
            downloadProject(penpot, token = null) { download, _ ->
                shouldThrow<GradleException> { download.run() }
                    .message
                    .orEmpty()
                    .shouldContain("PENPOT_ACCESS_TOKEN")
            }
        }
    }

    @Test
    fun `in a sync of the IDE without a design it ends with an empty one 1`() {
        FakePenpot().use { penpot ->
            downloadProject(penpot, token = null) { download, folder ->
                download.ideSync.set(true)
                download.run()
                folder.entries().shouldBe(emptyList())
            }
        }
    }

    @Test
    fun `a file that isn't in penpot is an error with the file 1`() {
        FakePenpot().use { penpot ->
            downloadProject(penpot) { download, _ ->
                shouldThrow<GradleException> { download.run() }
                    .message
                    .orEmpty()
                    .shouldContain("the file doesn't exist")
            }
        }
    }

    @Test
    fun `the fonts are brought again only for a text that needs another one 1`() {
        val directory: File = createTempDirectory("cli").toFile()
        val cli = FakeCli(directory)
        cli.answers("fonts", """{"type":"done","said":[]}""")
        FakePenpot().use { penpot ->
            penpot.text("Orders paid", revision = 1)
            downloadProject(penpot) { download, folder ->
                download.cli.set(cli.main)
                fun fontsAfter(text: String, revision: Int): Int {
                    val before: Int = cli.calls().size
                    penpot.text(text, revision)
                    download.run()
                    // `penpot-cli` makes it
                    folder.fonts.mkdirs()
                    return cli.calls().size - before
                }
                fontsAfter("Orders paid", revision = 1).shouldBe(1)
                fontsAfter("Orders paid", revision = 1).shouldBe(0)
                fontsAfter("Order paid", revision = 2).shouldBe(0)
                fontsAfter("Order paid →", revision = 3).shouldBe(1)
                // The ones that were brought before are still there
                fontsAfter("Order paid", revision = 2).shouldBe(0)
                fontsAfter("Order paid →", revision = 3).shouldBe(0)
                download.cliVersion.set("9.9.9")
                fontsAfter("Order paid →", revision = 3).shouldBe(1)
                folder.fonts.deleteRecursively()
                fontsAfter("Order paid →", revision = 3).shouldBe(1)
                cli.answers("fonts", """{"type":"failed","error":{"message":"no"}}""", code = 1)
                shouldThrow<GradleException> { fontsAfter("Order paid ★", revision = 4) }
                cli.answers("fonts", """{"type":"done","said":[]}""")
                fontsAfter("Order paid ★", revision = 4).shouldBe(1)
            }
        }
        directory.deleteRecursively()
    }

    private fun FakePenpot.text(text: String, revision: Int) {
        files[SampleFileId] =
            FakePenpot.File(
                """{"name":"Library","revn":$revision,"data":{"text":"$text","fontId":"sans"}}""",
                "\"text-$revision\"",
            )
    }

    private fun downloadProject(
        penpot: FakePenpot,
        token: String? = "secret",
        test: Project.(PenpotDownloadTask, PenpotDesignFolder) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().fileId(SampleFileId)
            evaluate()
            val download = tasks.named(PenpotDownloadTask.NAME).get() as PenpotDownloadTask
            download.server.set(penpot.url)
            download.token.set(provider { token })
            download.offline.set(false)
            download.ideSync.set(false)
            test(download, PenpotDesignFolder(download.designDirectory.get().asFile))
        }
    }
}
