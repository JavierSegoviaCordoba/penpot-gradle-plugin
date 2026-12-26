package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotClient
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnreachableException
import org.gradle.api.Task
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal

internal const val PenpotGroup: String = "penpot"

/** A task that talks to Penpot, with an access token, which is never a task input. */
public interface PenpotServerTask : Task {

    @get:Input public val server: Property<String>

    @get:Internal public val token: Property<String>
}

internal fun PenpotServerTask.client(): PenpotClient {
    val token: String =
        token.orNull
            ?: throw PenpotUnreachableException(
                "Set the PENPOT_ACCESS_TOKEN environment variable or Gradle property with a " +
                    "Penpot access token (Penpot → Your account → Access tokens)"
            )
    return PenpotClient(server = server.get(), token = token)
}
