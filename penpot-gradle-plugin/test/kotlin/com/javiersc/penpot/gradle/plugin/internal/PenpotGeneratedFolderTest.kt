package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test

/** What is left in the folder of the generated code after writing it again. */
internal class PenpotGeneratedFolderTest {

    private val root: File = createTempDirectory("generated").toFile()

    private val folder = PenpotGeneratedFolder(root)

    @AfterTest
    fun delete() {
        root.deleteRecursively()
    }

    private fun paths(): List<String> =
        root
            .walk()
            .filter { it != root }
            .map { it.toRelativeString(root).replace('\\', '/') }
            .sorted()
            .toList()

    @Test
    fun `only what has changed is written again 1`() {
        folder.write(mapOf("sample/A.kt" to "a", "sample/B.kt" to "b"))
        root.walk().filter(File::isFile).forEach { it.setLastModified(1_000_000) }
        folder.write(mapOf("sample/A.kt" to "a", "sample/B.kt" to "other"))
        root.resolve("sample/A.kt").lastModified().shouldBe(1_000_000)
        root.resolve("sample/B.kt").readText().shouldBe("other")
    }

    @Test
    fun `what is left over is deleted, with its folders 1`() {
        folder.write(mapOf("sample/orders/A.kt" to "a", "sample/B.kt" to "b"))
        root.resolve("by-hand.txt").writeText("x")
        folder.write(mapOf("sample/b.kt" to "b"))
        paths().shouldContainExactly("sample", "sample/b.kt")
        folder.write(emptyMap())
        paths().shouldBe(emptyList())
    }
}
