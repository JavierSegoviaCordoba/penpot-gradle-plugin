package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What [PenpotScreensExtractor] keeps of one of the Penpot files with screens. */
internal class PenpotFileScreens
private constructor(
    /** Its boards with the suffix of a width. */
    val screens: List<JsonObject>,
    /** The other ones, which could be a screen without it. */
    val ignored: List<JsonObject>,
    /** The photos of its screens, which can be there more than once. */
    val photos: List<JsonObject>,
) {
    companion object {

        /**
         * Reads a [file], whose copies are of the [components] and the [libraryObjects] of the
         * library, or of its own ones. Several files share [values] at the same time.
         */
        fun of(
            file: PenpotScreensExtractor.Source,
            components: Map<String, JsonObject>,
            libraryObjects: Map<String, JsonObject>,
            drawings: PenpotDrawingGroups,
            values: PenpotSortedValues,
        ): PenpotFileScreens {
            val screens: MutableList<JsonObject> = mutableListOf()
            val ignored: MutableList<JsonObject> = mutableListOf()
            val photos: MutableList<JsonObject> = mutableListOf()
            val data: JsonObject = file.file["data"] as JsonObject
            val fileName: String = file.file.string("name").orEmpty()
            val localComponents: Map<String, JsonObject> =
                (data["components"] as? JsonObject).orEmpty().mapValues { it.value as JsonObject }
            val extractor =
                PenpotScreenShapeExtractor(
                    components = components + localComponents,
                    libraryObjects = libraryObjects + PenpotScreensExtractor.objects(data),
                    drawings = drawings,
                )
            for (page: JsonElement in (data["pagesIndex"] as JsonObject).values) {
                val objects: JsonObject = (page as JsonObject)["objects"] as JsonObject
                val pageRoot: JsonObject =
                    objects[PenpotScreensExtractor.RootId] as? JsonObject ?: continue
                for (id: String in pageRoot.strings("shapes")) {
                    val board: JsonObject = objects[id] as? JsonObject ?: continue
                    if (PenpotScreensExtractor.SuffixRegex.containsMatchIn(board.title)) {
                        val screen: JsonObject = screen(file, fileName, board, objects, extractor)
                        photos += PenpotScreensExtractor.usedImages(screen)
                        screens += values.layer(screen)
                    } else if (PenpotScreensExtractor.isIgnored(board)) {
                        ignored += ignored(file, fileName, page, board)
                    }
                }
            }
            return PenpotFileScreens(screens, ignored, photos)
        }

        private fun screen(
            file: PenpotScreensExtractor.Source,
            fileName: String,
            board: JsonObject,
            objects: JsonObject,
            extractor: PenpotScreenShapeExtractor,
        ): JsonObject {
            val suffix: Regex = PenpotScreensExtractor.SuffixRegex
            val width: String = checkNotNull(suffix.find(board.title)).groupValues[1]
            extractor.interactions = PenpotScreensExtractor.interactions(objects, board)
            return JsonObject(
                buildMap {
                    file.app?.let { put(PenpotScreenFiles.AppKey, JsonPrimitive(it)) }
                    put("file", JsonPrimitive(fileName))
                    // A board in the file of the ones of the other width
                    if (file.width != null && file.width != width) {
                        put(PenpotScreensExtractor.FileWidthKey, JsonPrimitive(file.width))
                    }
                    put("screen", JsonPrimitive(board.title.replace(suffix, "").trim()))
                    put("width", JsonPrimitive(width))
                    board[PenpotFacts.Key]?.let { put(PenpotFacts.Key, it) }
                    put("root", extractor.screen(objects, board, isRoot = true)!!)
                    PenpotScreensExtractor.rawValues(board, objects, extractor)?.let {
                        put(PenpotRawValues.Key, it)
                    }
                }
            )
        }

        private fun ignored(
            file: PenpotScreensExtractor.Source,
            fileName: String,
            page: JsonObject,
            board: JsonObject,
        ): JsonObject =
            JsonObject(
                buildMap {
                    file.app?.let { put(PenpotScreenFiles.AppKey, JsonPrimitive(it)) }
                    put("file", JsonPrimitive(fileName))
                    put("page", JsonPrimitive(page.string("name").orEmpty()))
                    put("board", JsonPrimitive(board.title.trim()))
                }
            )

        private val JsonObject.title: String
            get() = string("name").orEmpty()
    }
}
