package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShrink
import com.javiersc.penpot.gradle.plugin.internal.string

/** The marks that say the same as the room that Blueprint gives to a text. */
internal class BlueprintRoomMarks(
    private val edits: BlueprintEdits,
    private val problems: BlueprintProblems,
    /** The typography token with the smallest size, or null if there is none. */
    smallestTypography: () -> String?,
) {
    private val smallest: String? by lazy(smallestTypography)

    /** The marks of the name of the text of [place], called [name]; its main can have others. */
    fun of(room: BlueprintRoom, place: BlueprintPlace, name: String): List<BlueprintMark> {
        val main: String? = place.main
        // A text that gets smaller, or that goes away, has one line without a mark
        val lines: List<BlueprintMark> =
            if (room.lines == 1 && room.tooLong != BlueprintRoom.TooLong.Ellipsis) emptyList()
            else listOf(BlueprintMark(PenpotMarks.Lines, "${room.lines}"))
        when {
            room.tooLong == BlueprintRoom.TooLong.Ellipsis -> Unit
            main == null ->
                problems.fault(
                    place,
                    "`room.tooLong` is `${room.tooLong.value}`, which is only of the texts of a " +
                        "component: make it one, or choose `ellipsis`",
                )
            room.tooLong == BlueprintRoom.TooLong.Icon ->
                edits
                    .annotationOfAll(place.layer.file, main)
                    .add(BlueprintMark(PenpotMarks.Collapse, name))
            // The mark says the smallest size too, and nobody has said it in Blueprint
            room.smallest == null && isShrunk(place.layer.file, main, name) -> Unit
            else -> {
                val token: String? = room.smallest ?: smallest
                if (token == null) {
                    problems.fault(
                        place,
                        "`room.tooLong` is `shrink`, and the design has no typography token that " +
                            "says the smallest size: add one",
                    )
                } else {
                    val annotations: BlueprintAnnotations =
                        edits.annotationOfAll(place.layer.file, main)
                    annotations.drop { mark -> shrinks(mark, name) }
                    annotations.add(
                        BlueprintMark(PenpotMarks.Shrink, PenpotShrink(name, token).value)
                    )
                }
            }
        }
        return lines
    }

    /** If the annotation of [component], or of one of its variants, says that [text] shrinks. */
    private fun isShrunk(file: BlueprintFile, component: String, text: String): Boolean =
        file.components
            .filterKeys { file.fullName(it) == file.fullName(component) }
            .values
            .any { variant ->
                shrinks(variant.string("annotation"), text)
            }

    private fun shrinks(annotation: String?, text: String): Boolean =
        PenpotMarks(annotation).shrinks.any { it.layer == text }

    /** The marks of the name of a copy, for the text [name] that it has in [place]. */
    fun ofCopied(
        room: BlueprintRoom?,
        ofComponent: BlueprintRoom?,
        place: BlueprintPlace,
        name: String,
    ): List<BlueprintMark> {
        val before: BlueprintRoom.TooLong = ofComponent?.tooLong ?: BlueprintRoom.TooLong.Ellipsis
        val canChange: Boolean =
            room != null &&
                (room.smallest == null || room.smallest == ofComponent?.smallest) &&
                (room.tooLong == before ||
                    room.tooLong == BlueprintRoom.TooLong.Icon &&
                        before == BlueprintRoom.TooLong.Ellipsis)
        if (room == null || !canChange) {
            problems.fault(
                place,
                "its `room` isn't the one of its component, and a copy can only change its lines, " +
                    "or leave only the icon: say it in the component",
            )
            return emptyList()
        }
        return listOfNotNull(
            BlueprintMark(PenpotMarks.Lines, "$name = ${room.lines}").takeIf {
                room.lines != ofComponent?.lines
            },
            BlueprintMark(PenpotMarks.Collapse, name).takeIf { room.tooLong != before },
        )
    }
}
