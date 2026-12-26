package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotClient
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask

/**
 * Saves a version of each Penpot file of the design with the same name, as `1.2.0`, so a release of
 * the app has its design: in all of them or in none.
 */
@UntrackedTask(because = "It writes in Penpot")
public abstract class PenpotTagTask : DefaultTask(), PenpotServerTask {

    init {
        group = PenpotGroup
        description = "Saves a version of the design in Penpot, with the version of the project"
    }

    /** The ids of the Penpot files, the one of the components too. */
    @get:Input public abstract val fileIds: ListProperty<String>

    /** The name of the version, the one of the project by default. */
    @get:Input public abstract val version: Property<String>

    @TaskAction
    public fun run() {
        val version: String = version.get()
        if (version.isBlank() || version == Unspecified) {
            throw GradleException("Set the `version` of the project, which is the one in Penpot")
        }
        val ids: List<String> = fileIds.get().distinct()
        if (ids.isEmpty()) {
            throw GradleException("Set the id of the Penpot file, as `penpot { fileId(\"…\") }`")
        }
        val client: PenpotClient = client()
        val taken: List<String> = ids.filter { id ->
            client.versions(id).any { it.label == version }
        }
        if (taken.isNotEmpty()) {
            throw GradleException(
                "The version `$version` is already in Penpot, in ${taken.joinToString()}: use " +
                    "another one, or delete it in the history of the file"
            )
        }
        val created: MutableMap<String, String> = linkedMapOf()
        try {
            ids.forEach { created[it] = client.createVersion(it, version) }
        } catch (exception: GradleException) {
            val left: List<String> =
                created.filterNot { (file, id) -> delete(client, file, id) }.keys.toList()
            val state: String =
                if (left.isEmpty()) "no file has it"
                else "it couldn't be deleted in ${left.joinToString()}"
            throw GradleException("The version `$version` isn't saved, and $state", exception)
        }
        logger.lifecycle("The version `$version` is in Penpot, in ${ids.size} files")
    }

    private fun delete(client: PenpotClient, file: String, id: String): Boolean =
        try {
            client.deleteVersion(file, id)
            true
        } catch (exception: GradleException) {
            logger.warn("w: Penpot: ${exception.message}")
            false
        }

    public companion object {
        public const val NAME: String = "penpotTag"

        /** The version of a project without one. */
        private const val Unspecified: String = "unspecified"
    }
}
