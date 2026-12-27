package com.javiersc.penpot.gradle.plugin

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import java.io.File
import kotlin.test.Test

internal class PenpotSourceSizeTest {

    @Test
    fun `no source file is too long for a person to review 1`() {
        val sources: List<File> = File("main").walk().filter { it.extension == "kt" }.toList()
        sources.shouldNotBeEmpty()

        sources
            .map { file -> file.name to file.useLines { lines -> lines.count() } }
            .filter { (_, lines) -> lines > MaxLines }
            .map { (name, lines) -> "$name has $lines lines: split it by what each part does" }
            .shouldBeEmpty()
    }

    private companion object {
        /** About 500 lines is the size to aim for: this leaves room for a last change. */
        const val MaxLines: Int = 600
    }
}
