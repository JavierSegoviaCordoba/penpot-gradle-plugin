package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.tasks.PenpotCliTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotServerTask
import com.javiersc.penpot.gradle.plugin.tasks.PenpotTestTask
import java.time.Duration
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.kotlin.dsl.withType

/**
 * Gives a limit to the tasks that wait for another program or for Penpot, which could never end. A
 * project changes it with the `timeout` of the task.
 */
internal fun Project.limitPenpotTasks() {
    fun limit(task: Task) {
        task.timeout.convention(PenpotTaskLimit)
    }
    tasks.withType<PenpotCliTask>().configureEach(::limit)
    tasks.withType<PenpotServerTask>().configureEach(::limit)
    tasks.withType<PenpotTestTask>().configureEach(::limit)
}

internal val PenpotTaskLimit: Duration = Duration.ofHours(1)
