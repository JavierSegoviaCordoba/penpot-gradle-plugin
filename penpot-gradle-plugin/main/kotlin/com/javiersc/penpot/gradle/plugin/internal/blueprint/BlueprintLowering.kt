package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable

/**
 * Writes what Blueprint says of the layers of the design as the marks that the generation reads, so
 * both have the same rules: in the annotation of a main, in the name of a layer, and in the one of
 * the board of a screen. What Blueprint says takes the place of the marks that say the same thing.
 */
internal class BlueprintLowering(
    private val reader: BlueprintReader,
    private val edits: BlueprintEdits,
    private val texts: BlueprintTextMarks,
    private val clicks: BlueprintClickMarks,
    private val parts: BlueprintPartMarks,
    private val rooms: BlueprintRoomMarks,
    private val focus: BlueprintFocusMarks,
    private val customMarks: Set<String>,
    private val problems: BlueprintProblems,
) {
    private val checks = BlueprintChecks(parts, problems)

    private val copies =
        BlueprintCopyLowering(
            reader,
            edits,
            texts,
            clicks,
            parts,
            rooms,
            focus,
            customMarks,
            problems,
        )

    fun lower(place: BlueprintPlace) {
        val seen: BlueprintSeen = reader.see(place.layer)
        if (seen.isEmpty) return
        if (place.isGenerated) checks.check(place, seen)
        when (place.kind) {
            BlueprintPlace.Kind.Main -> main(place, seen)
            BlueprintPlace.Kind.Copy -> copies.copy(place, seen)
            BlueprintPlace.Kind.Nested -> copies.nested(place, seen)
            BlueprintPlace.Kind.Text,
            BlueprintPlace.Kind.Layer,
            BlueprintPlace.Kind.Board,
            BlueprintPlace.Kind.Shape -> layer(place, seen)
            // Its name is the one of its screen
            BlueprintPlace.Kind.Screen,
            BlueprintPlace.Kind.Variants -> Unit
        }
    }

    private fun main(place: BlueprintPlace, seen: BlueprintSeen) {
        val component: String = place.main ?: return
        val edit: BlueprintEdit = edits.annotation(place.layer.file, component)
        for (key: BlueprintKey in seen.own.keys + seen.inherited.keys) {
            when (val part: BlueprintPart? = seen.all[key]) {
                null -> Unit
                is BlueprintClick -> {
                    edit.add(clicks.clickable(part.role))
                    if (clicks.isOfMain(part)) edit.add(clicks.destination(part, place))
                }
                is BlueprintNative ->
                    parts
                        .material(
                            native = part,
                            place = place,
                            role = seen.find<BlueprintClick>()?.roleOrButton,
                            hasList = hasList(place.layer),
                        )
                        ?.let(edit::add)
                else -> edit.add(parts.of(part, place))
            }
        }
    }

    private fun hasList(layer: BlueprintLayer): Boolean =
        layer.children.mapNotNull(layer.file.layers::get).any { child ->
            child.name.endsWith("[]") ||
                reader.see(child).find<BlueprintList>() != null ||
                hasList(child)
        }

    /** A text, or a layer that isn't a copy, of a main or of a screen. */
    private fun layer(place: BlueprintPlace, seen: BlueprintSeen) {
        val edit: BlueprintEdit = edits.name(place.layer)
        for (key: BlueprintKey in seen.own.keys + seen.inherited.keys) {
            if (key !in place.kind.says) continue
            val part: BlueprintPart? = seen.all[key]
            if (key in seen.own) edit.replace(BlueprintPartMarks.keys(key, part, customMarks))
            when (part) {
                null -> Unit
                is BlueprintText -> texts.of(place)?.let(edit::add)
                is BlueprintRoom -> edit.add(rooms.of(part, place, place.layer.plainName))
                is BlueprintClick -> edit.add(clickOf(part, place))
                is BlueprintList -> edit.isList = true
                is BlueprintKeyboard -> keyboard(part, place, place.layer.plainName)
                else -> edit.add(parts.of(part, place))
            }
        }
    }

    private fun clickOf(click: BlueprintClick, place: BlueprintPlace): List<BlueprintMark> {
        val destination: List<BlueprintMark> = clicks.destination(click, place)
        // Only a layer of a component has a click before it has a destination
        if (place.kind == BlueprintPlace.Kind.Layer) {
            return listOf(clicks.clickable(click.role)) + destination
        }
        val role: PenpotClickable = click.roleOrButton
        if (role != PenpotClickable.Button) {
            problems.fault(
                place,
                "it is clicked as a `${role.value}`, and only a component can be it: make it " +
                    "a copy of one",
            )
        }
        if (destination.isEmpty()) clicks.undecided(place)
        return destination
    }

    /** The only thing of the keyboard that a layer without a text to edit has. */
    private fun keyboard(keyboard: BlueprintKeyboard, place: BlueprintPlace, name: String) {
        if (keyboard.tabSkips) focus.skip(place, name)
        if (keyboard.copy(tabSkips = false) != BlueprintKeyboard()) {
            problems.fault(
                place,
                "it is ${place.kind.what}, and only `keyboard.tabSkips` is of it: say the rest in " +
                    "the component of the field, or in a copy of it",
            )
        }
    }
}
