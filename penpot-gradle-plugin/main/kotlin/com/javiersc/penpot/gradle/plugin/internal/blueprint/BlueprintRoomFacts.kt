package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotFact

/** What the generation knows of the room that Blueprint gives to a text. */
internal class BlueprintRoomFacts(
    private val edits: BlueprintEdits,
    private val problems: BlueprintProblems,
    /** The typography token with the smallest size, or null if there is none. */
    smallestTypography: () -> String?,
) {
    private val smallest: String? by lazy(smallestTypography)

    /** What the text of [place], called [name], says; its component can say something too. */
    fun of(room: BlueprintRoom, place: BlueprintPlace, name: String): List<PenpotFact> {
        val main: String? = place.main
        // A text that gets smaller, or that goes away, has one line without saying it
        val lines: List<PenpotFact> =
            if (room.lines == 1 && room.tooLong !in SaysLines) emptyList()
            else listOf(PenpotFact.Lines(room.lines))
        when {
            room.tooLong in SaysLines -> Unit
            main == null ->
                problems.fault(
                    place,
                    "`room.tooLong` is `${room.tooLong.value}`, which is only of the texts of a " +
                        "component: make it one, or choose `ellipsis` or `wrap`",
                )
            room.tooLong == BlueprintRoom.TooLong.Icon ->
                edits.variants(place.layer.file, main).add(PenpotFact.Collapses(name))
            else -> {
                val token: String? = room.smallest ?: smallest
                if (token != null) return lines + PenpotFact.Shrinks(token)
                problems.fault(
                    place,
                    "`room.tooLong` is `shrink`, and the design has no typography token that " +
                        "says the smallest size: add one",
                )
            }
        }
        return lines
    }

    /** What a copy says of the text [name] that it has in [place]. */
    fun ofCopied(
        room: BlueprintRoom?,
        ofComponent: BlueprintRoom?,
        place: BlueprintPlace,
        name: String,
    ): List<PenpotFact> {
        val before: BlueprintRoom.TooLong = ofComponent?.tooLong ?: BlueprintRoom.TooLong.Ellipsis
        val canChange: Boolean =
            room != null &&
                (room.smallest == null || room.smallest == ofComponent?.smallest) &&
                (room.tooLong == before ||
                    room.tooLong in SaysLines && before in SaysLines ||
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
            PenpotFact.Lines(room.lines, name).takeIf {
                room.lines != ofComponent?.lines
            },
            PenpotFact.Collapses(name).takeIf {
                room.tooLong == BlueprintRoom.TooLong.Icon && room.tooLong != before
            },
        )
    }

    private companion object {
        /** What a text does that only its lines say, with nothing in its component. */
        val SaysLines: Set<BlueprintRoom.TooLong> =
            setOf(BlueprintRoom.TooLong.Ellipsis, BlueprintRoom.TooLong.Wrap)
    }
}
