package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringEntry
import com.javiersc.penpot.gradle.plugin.internal.PenpotStringValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemes
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import kotlinx.serialization.json.JsonObject

/**
 * The Penpot files of a design with what Penpot Blueprint says of them, which the plugin of Penpot
 * saves in their layers: https://github.com/JavierSegoviaCordoba/penpot-blueprint. The generation
 * reads the [files] as if they had the marks that say the same.
 */
internal class BlueprintDesign
private constructor(
    /** The files by id. Without data of Blueprint, they are the ones of Penpot. */
    val files: Map<String, JsonObject>,
    /** What Blueprint says and the code doesn't have. */
    val notes: List<BlueprintNote>,
    private val translations: BlueprintTranslations?,
) {
    /** The languages with translations in Blueprint, as `es` or `pt-rBR`. */
    val languages: Set<String>
        get() = translations?.languages.orEmpty()

    /** What the [entries], the strings of the screens, say in [language], by key. */
    fun translation(
        language: String,
        entries: List<PenpotStringEntry>,
    ): Map<String, PenpotStringValue> = translations?.of(language, entries).orEmpty()

    /** The key of the string that says the [words] of an example in other languages. */
    fun exampleKey(words: String): String? = translations?.keyOf(words)

    companion object {

        /** A design that has nothing of Blueprint. */
        val Empty: BlueprintDesign = BlueprintDesign(emptyMap(), emptyList(), null)

        /**
         * Reads the [files] by id, with the [customMarks] of the build and the [tokens] of the
         * design. If some data can't be read, it fails with all that is wrong.
         */
        fun read(
            files: Map<String, JsonObject>,
            customMarks: Set<String> = emptySet(),
            drawings: PenpotDrawingGroups = PenpotDrawingGroups(),
            tokens: () -> String = { "{}" },
        ): BlueprintDesign {
            val all: List<BlueprintFile> = files.map { (id, json) -> BlueprintFile(id, json) }
            val problems = BlueprintProblems()
            val reader = BlueprintReader(all, problems)
            val places: Map<BlueprintFile, List<BlueprintPlace>> = all.associateWith { file ->
                BlueprintPlaces(file, reader).all()
            }
            val oldMarks = BlueprintOldMarks(customMarks)
            places.forEach { (file, all) ->
                oldMarks.errors(file, all, reader).forEach(problems::oldMark)
            }
            val rooms = BlueprintRooms(reader, drawings, problems)
            places.forEach(rooms::check)
            val strings = BlueprintStringsReader(all, problems)
            val translations = BlueprintTranslations(strings, problems)
            val screens = BlueprintScreenName(reader)
            val edits = BlueprintEdits(reader, screens, drawings)
            val lowering =
                BlueprintLowering(
                    reader = reader,
                    edits = edits,
                    texts = BlueprintTextMarks(reader, strings, translations, problems),
                    clicks = BlueprintClickMarks(reader, screens, problems),
                    parts = BlueprintPartMarks(customMarks, problems),
                    rooms = BlueprintRoomMarks(edits, problems) { smallestTypography(tokens()) },
                    focus = BlueprintFocusMarks(edits, problems),
                    customMarks = customMarks,
                    problems = problems,
                )
            all.forEach { file ->
                file.tops.filter { reader.see(it).isNotScreen }.forEach(edits::skip)
                places.getValue(file).forEach { place ->
                    if (place.kind == BlueprintPlace.Kind.Screen) edits.screen(place.layer)
                    lowering.lower(place)
                }
            }
            if (problems.errors.isNotEmpty()) throw PenpotGenerationException(problems.errors)
            return BlueprintDesign(
                files = all.associate { it.id to edits.applied(it) },
                notes = problems.notes,
                translations = translations,
            )
        }

        /** The typography token of the [tokens] with the smallest size, or null without one. */
        private fun smallestTypography(tokens: String): String? {
            val themes = PenpotThemes(PenpotTokens.parse(tokens))
            return themes
                .tokensOfType("typography")
                .mapNotNull { name -> themes.fontSize(name)?.let { name to it } }
                .minByOrNull { it.second }
                ?.first
        }
    }
}
