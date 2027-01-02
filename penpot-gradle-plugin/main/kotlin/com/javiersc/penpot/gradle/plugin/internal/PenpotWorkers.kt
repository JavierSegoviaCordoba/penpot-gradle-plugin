package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.tasks.PenpotWorkPieces
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReferenceArray
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkQueue
import org.gradle.workers.WorkerExecutor

/**
 * The [PenpotWork] of a task, in the workers of Gradle: as many at the same time as
 * `org.gradle.workers.max` lets, with all the other tasks.
 */
internal class PenpotWorkers(
    private val executor: WorkerExecutor,
    private val service: Provider<PenpotWorkPieces>,
) : PenpotWork {

    override fun <T, R> each(items: List<T>, atOnce: Int, action: (T) -> R): List<R> {
        if (items.size < 2 || atOnce < 2) return PenpotWork.InOrder.each(items, atOnce, action)
        val outcomes: AtomicReferenceArray<Result<R>?> = AtomicReferenceArray(items.size)
        val pieces: PenpotWorkPieces = service.get()
        val next = AtomicInteger()
        val hasFailed = AtomicBoolean()
        // They are taken in order, so the ones before the first failure are always done
        val id: Int = pieces.add {
            while (!hasFailed.get() && !Thread.currentThread().isInterrupted) {
                val index: Int = next.getAndIncrement()
                if (index >= items.size) break
                val outcome: Result<R> = runCatching { action(items[index]) }
                outcomes.set(index, outcome)
                val failure: Throwable = outcome.exceptionOrNull() ?: continue
                if (failure !is PenpotGenerationException) hasFailed.set(true)
            }
        }
        try {
            val queue: WorkQueue = executor.noIsolation()
            repeat(minOf(items.size, atOnce)) {
                queue.submit(PenpotWorkAction::class.java) { parameters ->
                    parameters.pieces.set(service)
                    parameters.piece.set(id)
                }
            }
            queue.await()
        } finally {
            pieces.remove(id)
        }
        val done: List<Result<R>> = items.indices.mapNotNull(outcomes::get)
        val values: List<R> = done.values()
        check(values.size == items.size) { "The work of the design was interrupted" }
        return values
    }
}

internal interface PenpotWorkParameters : WorkParameters {

    val pieces: Property<PenpotWorkPieces>

    val piece: Property<Int>
}

internal abstract class PenpotWorkAction : WorkAction<PenpotWorkParameters> {

    override fun execute() {
        parameters.pieces.get().run(parameters.piece.get())
    }
}
