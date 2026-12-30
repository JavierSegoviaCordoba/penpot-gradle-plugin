package com.javiersc.penpot.gradle.plugin.internal

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** What a program writes: all of it is kept, and [tell] has each line as soon as it comes. */
internal class PenpotProgramLines(private val tell: (String) -> Unit) : OutputStream() {

    private val all = ByteArrayOutputStream()

    private val line = ByteArrayOutputStream()

    val text: String
        get() = all.toString(Charsets.UTF_8)

    override fun write(byte: Int) {
        all.write(byte)
        if (byte == '\n'.code) end() else line.write(byte)
    }

    /** Tells the last line, which can have no end of line. */
    fun end() {
        val last: String = line.toString(Charsets.UTF_8).trimEnd('\r')
        line.reset()
        if (last.isNotBlank()) tell(last)
    }
}
