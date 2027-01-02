package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What says which fonts the texts of a design need: the [faces] that they have, and their
 * [characters], as Penpot draws with a font of its own the ones that a face lacks, as an arrow or
 * an emoji.
 */
internal data class PenpotUsedFonts(val faces: Set<String>, val characters: Set<Int>) {

    /** If a text has a font that somebody uploaded to Penpot, and not one of its own. */
    val hasUploaded: Boolean
        get() = faces.any { it.startsWith(Uploaded) }

    operator fun plus(other: PenpotUsedFonts): PenpotUsedFonts =
        PenpotUsedFonts(faces + other.faces, characters + other.characters)

    /** If the fonts for this are enough for the [other] ones. */
    fun has(other: PenpotUsedFonts): Boolean =
        faces.containsAll(other.faces) && characters.containsAll(other.characters)

    fun json(): JsonObject =
        JsonObject(
            mapOf(
                FacesKey to JsonArray(faces.sorted().map(::JsonPrimitive)),
                CharactersKey to
                    JsonPrimitive(characters.sorted().joinToString("", transform = ::text)),
            )
        )

    companion object {

        private const val FacesKey: String = "faces"

        private const val CharactersKey: String = "characters"

        /** What the id of an uploaded font starts with. */
        private const val Uploaded: String = "custom-"

        /** The keys of a span of text that say its face. */
        private val FaceKeys: List<String> = listOf("fontId", "fontWeight", "fontStyle")

        private val Halves: IntRange = Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code

        val None: PenpotUsedFonts = PenpotUsedFonts(emptySet(), emptySet())

        fun of(json: JsonObject): PenpotUsedFonts =
            PenpotUsedFonts(
                faces = json.strings(FacesKey).toSet(),
                characters = json.string(CharactersKey).orEmpty().codePoints().toArray().toSet(),
            )

        /** The ones of the texts of a Penpot [file], wherever they are. */
        fun ofFile(file: JsonElement): PenpotUsedFonts {
            val faces: MutableSet<String> = mutableSetOf()
            val characters: MutableSet<Int> = mutableSetOf()
            fun visit(element: JsonElement) {
                when (element) {
                    is JsonObject -> {
                        val text: String? = element.string("text")
                        if (text != null) {
                            faces += FaceKeys.joinToString(" ") { element.string(it) ?: "-" }
                            // Half of a pair isn't a character, and it can't be written either
                            text.codePoints().filter { it !in Halves }.forEach(characters::add)
                        }
                        element.values.forEach(::visit)
                    }
                    is JsonArray -> element.forEach(::visit)
                    is JsonPrimitive -> Unit
                }
            }
            visit(file)
            return PenpotUsedFonts(faces, characters)
        }

        private fun text(codePoint: Int): String = String(Character.toChars(codePoint))
    }
}
