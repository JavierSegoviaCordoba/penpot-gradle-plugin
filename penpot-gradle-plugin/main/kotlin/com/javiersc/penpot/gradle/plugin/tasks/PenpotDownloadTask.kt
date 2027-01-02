package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.internal.PenpotDownloader
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnreachableException
import com.javiersc.penpot.gradle.plugin.internal.cli.CliCommand
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFontsOutcome
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

/**
 * Downloads the design: the only task that reads it from Penpot, for all the other ones. It always
 * asks if some file has changed, which takes a moment, and only downloads those. With a fixed
 * [version] it downloads it once and doesn't ask again.
 *
 * Without a connection, or without a token, it leaves the last design that it downloaded, with a
 * warning.
 */
@CacheableTask
public abstract class PenpotDownloadTask
@Inject
constructor(private val execOperations: ExecOperations) :
    DefaultTask(), PenpotServerTask, PenpotCliTask, PenpotWorkerTask {

    init {
        group = PenpotGroup
        description = "Downloads the design from Penpot, only what has changed"
        outputs.upToDateWhen { version.isPresent && folder().has(fileIds.get()) }
        // What is in Penpot now can't come from a cache
        outputs.cacheIf("the design has a fixed version") {
            version.isPresent && !ideSync.get()
        }
    }

    /**
     * The ids of the Penpot files: the one of the components first, and the ones of the screens.
     */
    @get:Input public abstract val fileIds: ListProperty<String>

    /** The name of the version of the files in Penpot; as they are now without it. */
    @get:Input @get:Optional public abstract val version: Property<String>

    /** If Gradle runs with `--offline`. */
    @get:Internal public abstract val offline: Property<Boolean>

    /** If it is a sync of the IDE, which ends although there is no design yet. */
    @get:Internal public abstract val ideSync: Property<Boolean>

    @get:OutputDirectory public abstract val designDirectory: DirectoryProperty

    /** What Penpot said of each file, to ask if it has changed. */
    @get:LocalState public abstract val stateFile: RegularFileProperty

    @TaskAction
    public fun run() {
        val ids: List<String> = fileIds.get().distinct()
        if (ids.isEmpty()) {
            throw GradleException("Set the id of the Penpot file, as `penpot { fileId(\"…\") }`")
        }
        val version: String? = version.orNull
        val downloader =
            PenpotDownloader(
                folder = folder(),
                stateFile = stateFile.get().asFile,
                temporary = temporaryDir,
                server = server.get(),
                logger = logger,
                work = work,
            )
        try {
            if (offline.get()) throw PenpotUnreachableException("Gradle is offline")
            val hasChanged: Boolean = downloader.download(client(), ids, version)
            if (downloader.needsFonts(hasChanged, cliVersion.orNull)) downloadFonts(downloader)
        } catch (exception: PenpotUnreachableException) {
            val why: String = exception.message.orEmpty()
            when {
                downloader.isUsable(ids, version) ->
                    logger.warn("w: Penpot: $why. The design is the last one that was downloaded")
                ideSync.get() -> {
                    logger.warn("w: Penpot: $why. There is no design yet, so nothing is generated")
                    folder().directory.deleteRecursively()
                    folder().write(emptyList())
                }
                else ->
                    throw GradleException(
                        "$why. There is no design downloaded before to use in its place",
                        exception,
                    )
            }
        }
    }

    /**
     * The fonts of the design, which only `penpot-cli` paints with, and only it knows where Penpot
     * has them. Without `penpot-cli` nothing needs them.
     */
    private fun downloadFonts(downloader: PenpotDownloader) {
        if (!cli.isPresent || ideSync.get()) return
        val outcome: CliFontsOutcome =
            penpotCli(
                execOperations,
                CliCommand.Fonts,
                listOf(folder().directory.absolutePath),
                CliFontsOutcome.serializer(),
                account = this,
            )
        when (outcome) {
            is CliFontsOutcome.Done -> {
                outcome.said.forEach(logger::info)
                downloader.fontsAreHere(cliVersion.orNull)
            }
            is CliFontsOutcome.Failed ->
                throw GradleException(
                    "The fonts of the design can't be downloaded: ${outcome.error.text}"
                )
        }
    }

    private fun folder(): PenpotDesignFolder {
        val directory: File = designDirectory.get().asFile
        return PenpotDesignFolder(directory)
    }

    public companion object {
        public const val NAME: String = "penpotDownload"
    }
}
