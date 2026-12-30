package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What `penpotApply` has written in Penpot, in [file]: a line for each time. */
internal class PenpotFixesHistory(private val file: File) {

    /** The fixes that one `penpotApply` wrote. */
    data class Entry(
        val number: Int,
        /** The job of `penpot-cli`, which undoes it. */
        val job: String,
        val date: String,
        val isUndone: Boolean,
        /** The names of the fixes. */
        val fixes: List<String>,
    )

    fun entries(): List<Entry> =
        if (!file.exists()) emptyList()
        else
            file.readLines().filter(String::isNotBlank).map { line ->
                val parts: List<String> = line.split("\t")
                if (parts.size != Parts)
                    penpotFail("$file has a line that isn't of penpotApply: $line")
                Entry(
                    number = parts[0].toInt(),
                    job = parts[1],
                    date = parts[2],
                    isUndone = parts[3] == Undone,
                    fixes = parts[4].split(","),
                )
            }

    /** Adds what a [job] wrote, and gives its number. */
    fun add(job: String, date: String, fixes: List<String>): Int {
        val entries: List<Entry> = entries()
        val number: Int = (entries.maxOfOrNull(Entry::number) ?: 0) + 1
        write(entries + Entry(number, job, date, isUndone = false, fixes = fixes))
        return number
    }

    fun undone(number: Int): Unit =
        write(entries().map { if (it.number == number) it.copy(isUndone = true) else it })

    /** All at once: if it is cut halfway, the history is still the one of before. */
    private fun write(entries: List<Entry>) {
        file.parentFile.mkdirs()
        val next: File = file.resolveSibling("${file.name}.next")
        next.writeText(
            entries.joinToString("") { entry ->
                val state: String = if (entry.isUndone) Undone else Applied
                val fixes: String = entry.fixes.joinToString(",")
                listOf("${entry.number}", entry.job, entry.date, state, fixes).joinToString("\t") +
                    "\n"
            }
        )
        Files.move(
            next.toPath(),
            file.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    }

    private companion object {
        const val Parts: Int = 5
        const val Applied: String = "applied"
        const val Undone: String = "undone"
    }
}
