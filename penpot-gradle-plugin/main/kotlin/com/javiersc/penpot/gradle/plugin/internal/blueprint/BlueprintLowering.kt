package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact

/**
 * Gives what Blueprint says of the layers of the design to what the generation reads of them, as
 * their [com.javiersc.penpot.gradle.plugin.internal.PenpotFacts]: to a component, to a layer, or to
 * the board of a screen.
 */
internal class BlueprintLowering(
    private val reader: BlueprintReader,
    private val edits: BlueprintEdits,
    private val texts: BlueprintTextFacts,
    private val clicks: BlueprintClickFacts,
    private val parts: BlueprintPartFacts,
    private val rooms: BlueprintRoomFacts,
    private val focus: BlueprintFocusFacts,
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
        val edit: BlueprintEdit = edits.component(place.layer.file, component)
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
        val edit: BlueprintEdit = edits.layer(place.layer)
        for (key: BlueprintKey in seen.own.keys + seen.inherited.keys) {
            if (key !in place.kind.says) continue
            val part: BlueprintPart? = seen.all[key]
            if (key in seen.own) edit.replace(key)
            when (part) {
                null -> Unit
                is BlueprintText -> texts.of(place)?.let { edit.add(PenpotFact.Text(it)) }
                is BlueprintRoom -> edit.add(rooms.of(part, place, place.layer.name))
                is BlueprintClick -> edit.add(clickOf(part, place))
                is BlueprintList -> edit.isList = true
                is BlueprintKeyboard -> keyboard(part, place, place.layer.name)
                else -> edit.add(parts.of(part, place))
            }
        }
    }

    private fun clickOf(click: BlueprintClick, place: BlueprintPlace): List<PenpotFact> {
        val destination: List<PenpotFact> = clicks.destination(click, place)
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
