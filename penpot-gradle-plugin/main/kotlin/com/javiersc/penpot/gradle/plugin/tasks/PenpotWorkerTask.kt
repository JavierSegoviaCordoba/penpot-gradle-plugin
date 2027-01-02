package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotWork
import com.javiersc.penpot.gradle.plugin.internal.PenpotWorkers
import javax.inject.Inject
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Internal
import org.gradle.kotlin.dsl.registerIfAbsent
import org.gradle.kotlin.dsl.withType
import org.gradle.workers.WorkerExecutor

/** A task that reads, or brings, several Penpot files at the same time. */
public interface PenpotWorkerTask : Task {

    @get:Inject public val workerExecutor: WorkerExecutor

    /** What the workers do. Without it, the task does all in order. */
    @get:Internal public val workPieces: Property<PenpotWorkPieces>
}

/** How the task does the same with several files. */
internal val PenpotWorkerTask.work: PenpotWork
    get() =
        if (workPieces.isPresent) PenpotWorkers(workerExecutor, workPieces) else PenpotWork.InOrder

/** Gives the tasks with workers what those share. */
internal fun Project.configurePenpotWorkerTasks() {
    val pieces: Provider<PenpotWorkPieces> =
        gradle.sharedServices.registerIfAbsent(PenpotWorkPieces.Name, PenpotWorkPieces::class)
    tasks.withType<PenpotWorkerTask>().configureEach { task ->
        task.workPieces.set(pieces)
        task.usesService(pieces)
    }
}
