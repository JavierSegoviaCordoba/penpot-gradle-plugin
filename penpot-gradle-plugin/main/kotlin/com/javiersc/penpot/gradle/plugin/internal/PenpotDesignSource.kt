package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotScreenFile
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintDesign
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotFilePlaces
import java.io.Serializable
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
 * What the generation reads of a design: its [tokens], in JSON, its [components], null without
 * them, and its [screens], null without them. The Penpot files, which are much bigger, are read and
 * left.
 */
internal class PenpotDesignSource(
    val tokens: String,
    val components: JsonObject?,
    /** The screens whole, also the ones under construction. */
    val screens: JsonObject?,
    /** The photos that the components show, the data of their tests, by Penpot id. */
    val photos: Map<String, JsonElement> = emptyMap(),
    /** What Penpot Blueprint says of it that isn't in the other parts. */
    val blueprint: BlueprintDesign = BlueprintDesign.Empty,
    /** Where the pieces of each Penpot file are, by its id. */
    val places: Map<String, PenpotFilePlaces> = emptyMap(),
) {

    /** The screens as the generation draws them. */
    val drawnScreens: JsonObject? by lazy { screens?.let(PenpotUnderConstruction::reduced) }

    companion object {

        /** Reads the [files] of the design in [folder], or null if there is no design there. */
        fun read(
            folder: PenpotDesignFolder,
            files: PenpotDesignFiles,
            work: PenpotWork = PenpotWork.InOrder,
        ): PenpotDesignSource? {
            if (folder.entries().isEmpty()) return null
            val read: Map<String, JsonObject> =
                folder.files(listOf(files.library) + files.screens.map { it.id }, work)
            val blueprint: BlueprintDesign =
                BlueprintDesign.read(
                    files = read,
                    drawings = files.drawings,
                    tokens = { tokens(read.getValue(files.library)) },
                )
            val library: JsonObject = blueprint.files.getValue(files.library)
            val components: JsonObject? =
                if (!files.hasComponents) null
                else
                    PenpotComponents.extract(
                        file = library,
                        iconsGroup = files.drawings.icons,
                        imagesGroup = files.drawings.images,
                    )
            val screens: JsonObject? =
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
                        work = work,
                        image = folder::image,
                    )
            return PenpotDesignSource(
                tokens = tokens(library),
                components = components,
                screens = screens?.let(PenpotMenus::named),
                photos = components?.let { photos(it, folder) }.orEmpty(),
                blueprint = blueprint.withoutFiles(),
                places = blueprint.files.mapValues { (id, file) -> PenpotFilePlaces.of(id, file) },
            )
        }

        /** The tokens of a [file], which has them as Penpot exports them, in DTCG JSON. */
        private fun tokens(file: JsonObject): String =
            PenpotTokens.normalize(
                (file.child("data")?.child("tokensLib") ?: JsonObject(emptyMap())).toString()
            )

        private fun photos(
            components: JsonObject,
            folder: PenpotDesignFolder,
        ): Map<String, JsonElement> =
            PenpotComponentFiles.mains(components)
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
