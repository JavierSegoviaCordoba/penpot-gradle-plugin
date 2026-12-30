package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test
import org.junit.jupiter.api.io.TempDir

/** What `penpotApply` writes in Penpot, line by line, for `penpotUndo`. */
internal class PenpotFixesHistoryTest {

    @TempDir lateinit var directory: File

    private val file: File
        get() = directory.resolve("penpot/fixes.txt")

    @Test
    fun `without a file there is nothing 1`() {
        PenpotFixesHistory(file).entries().shouldBeEmpty()
    }

    @Test
    fun `each apply takes the next number and is read again 1`() {
        val history = PenpotFixesHistory(file)
        history.add("job-1", "2025-01-01T00:00:00Z", listOf("a")).shouldBe(1)
        history.add("job-2", "2025-01-02T00:00:00Z", listOf("b", "c")).shouldBe(2)
        history.undone(1)
        PenpotFixesHistory(file).entries().run {
            map { it.number }.shouldContainExactly(1, 2)
            map { it.isUndone }.shouldContainExactly(true, false)
            last().fixes.shouldContainExactly("b", "c")
            last().job.shouldBe("job-2")
        }
        // It is written apart and takes the place of the one of before
        file.parentFile.list().orEmpty().toList().shouldContainExactly("fixes.txt")
        // An undone number isn't used again
        history.add("job-3", "2025-01-03T00:00:00Z", listOf("d")).shouldBe(3)
    }

    @Test
    fun `a line that isn't of penpotApply says so 1`() {
        file.parentFile.mkdirs()
        file.writeText("1\tjob-1\tnot enough\n")
        shouldThrow<PenpotGenerationException> { PenpotFixesHistory(file).entries() }
            .message
            .orEmpty()
            .shouldContain("has a line that isn't of penpotApply")
    }
}
