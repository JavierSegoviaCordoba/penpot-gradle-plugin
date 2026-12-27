package com.javiersc.penpot.gradle.plugin.internal.blueprint

/** Finds what Blueprint says where it can't be, and what the code doesn't have. */
internal class BlueprintChecks(
    private val parts: BlueprintPartMarks,
    private val problems: BlueprintProblems,
) {

    /** What nobody can say in this place, or what the code doesn't have wherever it is said. */
    fun check(place: BlueprintPlace, seen: BlueprintSeen) {
        // What a copy has of its component is said there
        val own: Map<BlueprintKey, BlueprintPart?> =
            seen.own.filter { (key, part) -> part != seen.inherited[key] }
        own.keys
            .filter { it !in place.kind.says && it != BlueprintKey.Description }
            .forEach { key ->
                problems.fault(
                    place,
                    "it is ${place.kind.what}, which can't say `${key.key}` in the code: remove " +
                        "it, or say it in the layer that it describes",
                )
            }
        for (part: BlueprintPart in own.values.filterNotNull()) {
            when (part) {
                is BlueprintField -> parts.checkField(part, place)
                is BlueprintEffects ->
                    part.appears?.let {
                        problems.warning(
                            place,
                            "`effects.appears` is `${it.value}`, and the code shows it at once",
                        )
                    }
                is BlueprintPicture ->
                    part.data?.let {
                        problems.warning(
                            place,
                            "`picture` says that the app puts `$it`, and the code decides it from " +
                                "where the picture is",
                        )
                    }
                BlueprintScroll.Vertical ->
                    if (place.kind != BlueprintPlace.Kind.Screen) {
                        problems.warning(
                            place,
                            "`scroll` is `vertical`, and the code only scrolls so a whole screen " +
                                "that is higher than its window",
                        )
                    }
                BlueprintScroll.Horizontal ->
                    if (place.kind == BlueprintPlace.Kind.Screen) {
                        problems.fault(
                            place,
                            "`scroll` is `horizontal`, and a whole screen only scrolls vertically: " +
                                "say it in the row that scrolls",
                        )
                    }
                else -> Unit
            }
        }
    }
}
