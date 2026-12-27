package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotScreenFile
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import java.io.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** What the project generates of its design. */
internal data class PenpotDesignFiles(
    /** The file with the tokens and the components. */
    val library: String,
    val hasComponents: Boolean,
    /** The files with the screens, empty without them. */
    val screens: List<PenpotScreenFile>,
    val drawings: PenpotDrawingGroups,
) : Serializable

/**
 * What the generation reads of a design, each part in JSON: its [tokens], its [components], null
 * without them, and its [screens], null without them.
 */
internal class PenpotDesignSource(
    val tokens: String,
    val components: String?,
    /** The screens whole, also the ones under construction. */
    val screens: String?,
    /** The photos that the components show, the data of their tests, by Penpot id. */
    val photos: Map<String, JsonElement> = emptyMap(),
    /** What Penpot Blueprint says of it that isn't in the other parts. */
    val blueprint: BlueprintDesign = BlueprintDesign.Empty,
) {

    /** The screens as the generation draws them. */
    val drawnScreens: String?
        get() = screens?.let(PenpotUnderConstruction::reduced)

    companion object {

        /**
         * Reads the [files] of the design in [folder], where some components can have the
         * [customMarks] of the build, or null if there is no design there.
         */
        fun read(
            folder: PenpotDesignFolder,
            files: PenpotDesignFiles,
            customMarks: Set<String> = emptySet(),
        ): PenpotDesignSource? {
            if (folder.entries().isEmpty()) return null
            val blueprint: BlueprintDesign =
                BlueprintDesign.read(
                    files =
                        (listOf(files.library) + files.screens.map { it.id })
                            .distinct()
                            .associateWith(folder::file),
                    customMarks = customMarks,
                    drawings = files.drawings,
                    tokens = { tokens(folder.file(files.library)) },
                )
            val library: JsonObject = blueprint.files.getValue(files.library)
            val components: String? =
                if (!files.hasComponents) null
                else
                    PenpotComponents.extract(
                        file = library,
                        iconsGroup = files.drawings.icons,
                        imagesGroup = files.drawings.images,
                    )
            val screens: String? =
                if (components == null || files.screens.isEmpty()) null
                else
                    PenpotScreensExtractor.extract(
                        screenFiles =
                            files.screens.map { file ->
                                PenpotScreensExtractor.Source(
                                    file = blueprint.files.getValue(file.id),
                                    app = file.app?.let(PenpotDesignJson::slug),
                                    width = file.width,
                                )
                            },
                        libraryFile = library,
                        drawings = files.drawings,
                        image = folder::image,
                    )
            return PenpotDesignSource(
                tokens = tokens(library),
                components = components,
                screens = screens?.let(PenpotMenus::named),
                photos = components?.let { photos(it, folder) }.orEmpty(),
                blueprint = blueprint,
            )
        }

        /** The tokens of a [file], which has them as Penpot exports them, in DTCG JSON. */
        private fun tokens(file: JsonObject): String =
            PenpotTokens.normalize(
                (file.child("data")?.child("tokensLib") ?: JsonObject(emptyMap())).toString()
            )

        private fun photos(
            components: String,
            folder: PenpotDesignFolder,
        ): Map<String, JsonElement> =
            PenpotComponentFiles.mains(Json.parseToJsonElement(components) as JsonObject)
                .values
                .flatten()
                .flatMap(PenpotScreensExtractor::usedImages)
                .distinctBy { it.string("id") }
                .associate { photo ->
                    val id: String = photo.string("id").orEmpty()
                    id to PenpotScreensExtractor.photo(photo, folder.image(id))
                }
    }
}
