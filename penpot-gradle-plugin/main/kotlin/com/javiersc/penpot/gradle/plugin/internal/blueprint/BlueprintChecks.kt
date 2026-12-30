package com.javiersc.penpot.gradle.plugin.internal.blueprint

/** Finds what Blueprint says where it can't be, and what the code doesn't have. */
internal class BlueprintChecks(
    private val parts: BlueprintPartFacts,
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
        checkShadow(place, seen)
        for (part: BlueprintPart in own.values.filterNotNull()) {
            when (part) {
                is BlueprintField -> parts.checkField(part, place)
                is BlueprintRoom -> checkRoom(part, place)
                is BlueprintScreen -> checkScreen(part, place)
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
                BlueprintShared ->
                    problems.warning(
                        place,
                        "`shared` says that the app gives its data once, and the code asks for it " +
                            "in each screen that has it",
                    )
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

    /** The shadow with the color of its picture is of a whole component, and its copies have it. */
    private fun checkShadow(place: BlueprintPlace, seen: BlueprintSeen) {
        if (place.kind == BlueprintPlace.Kind.Main || BlueprintKey.Effects !in seen.own) return
        val hasIt: Boolean = seen.find<BlueprintEffects>()?.hasShadowOfPicture == true
        val hadIt: Boolean = seen.findInherited<BlueprintEffects>()?.hasShadowOfPicture == true
        if (hasIt == hadIt) return
        problems.fault(
            place,
            if (hasIt)
                "`effects.glow` is `shadow`, and it is ${place.kind.what}: only a component says " +
                    "that its shadow has the color of its picture"
            else
                "its `effects` takes away that its shadow has the color of its picture, and only " +
                    "its component says it: change the component, or use another one",
        )
    }

    private fun checkRoom(room: BlueprintRoom, place: BlueprintPlace) {
        if (room.smallest == null || room.tooLong == BlueprintRoom.TooLong.Shrink) return
        problems.warning(
            place,
            "`room.smallest` is `${room.smallest}`, and the text doesn't get smaller, as " +
                "`room.tooLong` is `${room.tooLong.value}`",
        )
    }

    private fun checkScreen(screen: BlueprintScreen, place: BlueprintPlace) {
        if (screen.opens != BlueprintScreen.Opens.Panel) return
        if (!BlueprintScreenName.isNamedDrawer(place.layer)) return
        problems.warning(
            place,
            "`screen.opens` is `panel`, and the name of its board says that it is a drawer, so " +
                "it opens at the start side: choose `drawer`, or take `(drawer)` out of its name",
        )
    }
}
