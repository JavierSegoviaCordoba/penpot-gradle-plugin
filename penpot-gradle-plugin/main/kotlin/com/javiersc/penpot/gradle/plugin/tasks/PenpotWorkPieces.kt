package com.javiersc.penpot.gradle.plugin.tasks

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/**
 * What the workers of the tasks do. They share the memory of their task, as the design is too big
 * to be written and read again for each one, but Gradle only gives them values: this keeps the rest
 * by its id.
 */
public abstract class PenpotWorkPieces : BuildService<BuildServiceParameters.None> {

    private val last = AtomicInteger()

    private val pieces: MutableMap<Int, () -> Unit> = ConcurrentHashMap()

    internal fun add(piece: () -> Unit): Int = last.incrementAndGet().also { pieces[it] = piece }

    internal fun run(id: Int): Unit = pieces.getValue(id)()

    internal fun remove(id: Int) {
        pieces.remove(id)
    }

    internal companion object {
        const val Name: String = "penpotWorkPieces"
    }
}
