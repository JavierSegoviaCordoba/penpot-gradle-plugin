package com.javiersc.penpot.gradle.plugin.internal

import java.io.File

/**
 * A [directory] that only has what a task generates. What is equal isn't written again, so the
 * tools that look at the files, as an IDE, only see what has changed.
 */
internal class PenpotGeneratedFolder(private val directory: File) {

    /** Leaves the [files], by their paths, with their texts, and nothing else. */
    fun write(files: Map<String, String>) {
        directory.mkdirs()
        // First what is left over: the name of a file can only change its capital letters
        directory
            .walkBottomUp()
            .filter { it != directory }
            .forEach { file ->
                val isLeftOver: Boolean =
                    if (file.isDirectory) file.list().isNullOrEmpty()
                    else file.relativeTo(directory).invariantSeparatorsPath !in files
                if (isLeftOver) file.delete()
            }
        files.forEach { (path, text) ->
            val file: File = directory.resolve(path)
            val bytes: ByteArray = text.toByteArray()
            if (!file.exists() || !file.readBytes().contentEquals(bytes)) {
                file.parentFile.mkdirs()
                file.writeBytes(bytes)
            }
        }
    }
}
