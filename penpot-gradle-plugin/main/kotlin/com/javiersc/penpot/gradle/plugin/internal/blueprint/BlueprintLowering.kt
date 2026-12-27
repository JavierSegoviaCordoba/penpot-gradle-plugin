package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarkSets
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.string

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
        val annotation: String =
            place.layer.file.components[component]?.string("annotation").orEmpty()
        val written: Set<String> = PenpotMarks.keysOf(annotation.lines())
        for (key: BlueprintKey in seen.own.keys + seen.inherited.keys) {
            val isOwn: Boolean = key in seen.own
            val part: BlueprintPart? = seen.all[key]
            val keys: Set<String> = BlueprintPartMarks.keys(key, part, customMarks)
            // What the component says with its own marks is newer than what it copies
            if (!isOwn && keys.any { it in written }) continue
            if (isOwn) edit.replace(keys)
            when (part) {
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
            BlueprintName(child.name, child.isText).base.endsWith("[]") ||
                reader.see(child).find<BlueprintList>() != null ||
                hasList(child)
        }

    /** A text, or a layer that isn't a copy, of a main or of a screen. */
    private fun layer(place: BlueprintPlace, seen: BlueprintSeen) {
        val edit: BlueprintEdit = edits.name(place.layer)
        val name = BlueprintName(place.layer.name, place.layer.isText)
        val written: Set<String> = PenpotMarks.keysOf(name.marks)
        for (key: BlueprintKey in seen.own.keys + seen.inherited.keys) {
            if (key !in place.kind.says) continue
            val isOwn: Boolean = key in seen.own
            val part: BlueprintPart? = seen.all[key]
            val keys: Set<String> = BlueprintPartMarks.keys(key, part, customMarks)
            if (!isOwn && keys.any { it in written }) continue
            if (isOwn) edit.replace(keys)
            when (part) {
                null -> Unit
                is BlueprintText -> texts.of(place)?.let(edit::add)
                is BlueprintRoom -> edit.add(rooms.of(part, place, name.base))
                is BlueprintClick -> edit.add(clickOf(part, place, written))
                is BlueprintList -> edit.isList = true
                is BlueprintKeyboard -> keyboard(part, place, name.base)
                else -> edit.add(parts.of(part, place))
            }
        }
    }

    private fun clickOf(
        click: BlueprintClick,
        place: BlueprintPlace,
        written: Set<String>,
    ): List<BlueprintMark> {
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
        if (destination.isEmpty() && written.none { it in PenpotMarkSets.ClickMarks })
            clicks.undecided(place)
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
