package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarkSets
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks

/**
 * Writes what a copy says that its component doesn't: Penpot and the generation already have the
 * rest from the component.
 */
internal class BlueprintCopyLowering(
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

    /** A copy of a main or of a screen: only what isn't of its component. */
    fun copy(place: BlueprintPlace, seen: BlueprintSeen) {
        val edit: BlueprintEdit = edits.name(place.layer)
        val name: String = BlueprintName(place.layer.name, isText = false).base
        copyClick(place, seen, edit, name)
        for ((key: BlueprintKey, own: BlueprintPart?) in seen.own) {
            if (key !in place.kind.says || key == BlueprintKey.Click) continue
            edit.replace(BlueprintPartMarks.keys(key, own, customMarks))
            if (own is BlueprintList) edit.isList = true
            val marks: List<BlueprintMark> = own?.let { parts.of(it, place) }.orEmpty()
            val ofComponent: List<BlueprintMark> =
                seen.inherited[key]?.let { parts.of(it, place) }.orEmpty()
            val lost: Set<String> =
                ofComponent.map { it.key }.toSet() - marks.map { it.key }.toSet()
            if (lost.isNotEmpty()) {
                problems.fault(
                    place,
                    "its `${key.key}` takes away what its component says, " +
                        "${ofComponent.filter { it.key in lost }.joinToString(" and ") { "`${it.text}`" }}, " +
                        "and a copy can only add to it: change the component, or use another one",
                )
            }
            edit.add(marks - ofComponent.toSet())
        }
        if (seen.find<BlueprintKeyboard>()?.tabSkips == true) focus.skip(place, name)
    }

    private fun copyClick(
        place: BlueprintPlace,
        seen: BlueprintSeen,
        edit: BlueprintEdit,
        name: String,
    ) {
        val component = BlueprintCopied(place.layer, reader)
        val ofComponent: BlueprintClick? = seen.findInherited<BlueprintClick>()
        val role: PenpotClickable? = ofComponent?.roleOrButton ?: component.role
        if (BlueprintKey.Click !in seen.own) {
            // The annotation of a component doesn't say what the app does
            val isSaid: Boolean =
                ofComponent == null || clicks.isOfMain(ofComponent) || component.hasOwnLink
            if (!isSaid) edit.add(clicks.destination(ofComponent, place))
            return
        }
        val click: BlueprintClick? = seen.find<BlueprintClick>()
        if (click == null) {
            edit.replace(BlueprintPartMarks.keys(BlueprintKey.Click, part = null, customMarks))
            val main: String? = place.main
            when {
                role == null -> Unit
                main == null -> edit.add(BlueprintMark(PenpotMarks.NotClickable))
                else ->
                    edits
                        .annotationOfAll(place.layer.file, main)
                        .add(BlueprintMark(PenpotMarks.NotClickable, name))
            }
            return
        }
        edit.replace(BlueprintPartMarks.keys(BlueprintKey.Click, click, customMarks))
        if (
            click is BlueprintClick.Undecided &&
                ofComponent != null &&
                ofComponent !is BlueprintClick.Undecided
        ) {
            clicks.undecided(place)
        }
        when {
            // A field or a drawing with a link is only a link
            role == null && !component.isField && !component.isDrawing(edits.drawings) ->
                edit.add(clicks.clickable(click.role))
            role != null && click.role != null && click.role != role ->
                edit.add(clicks.clickable(click.role))
        }
        edit.add(clicks.destination(click, place))
    }

    /** A layer inside a copy, whose component draws it: only what is of its own changes. */
    fun nested(place: BlueprintPlace, seen: BlueprintSeen) {
        val edit: BlueprintEdit = edits.name(place.layer)
        val name: String = BlueprintName(place.layer.name, place.layer.isText).base
        nestedText(place, seen, edit)
        nestedEffects(place, seen, edit)
        // The name of a copy says the lines of its own texts, and not of the ones of its copies
        val copy: BlueprintLayer = place.closestCopy?.layer ?: return
        if (BlueprintKey.Room in seen.own) {
            val room: BlueprintRoom? = seen.find<BlueprintRoom>()
            val ofComponent: BlueprintRoom? = seen.findInherited<BlueprintRoom>()
            if (room != ofComponent) {
                edits.name(copy).add(rooms.ofCopied(room, ofComponent, place, name))
            }
        }
        if (BlueprintKey.Click in seen.own) nestedClick(place, seen, edit)
        val keyboard: BlueprintKeyboard? = seen.find<BlueprintKeyboard>()
        val ofComponent: BlueprintKeyboard? = seen.findInherited<BlueprintKeyboard>()
        if (BlueprintKey.Keyboard in seen.own && keyboard != ofComponent) {
            val own: BlueprintKeyboard = keyboard ?: BlueprintKeyboard()
            val before: BlueprintKeyboard = ofComponent ?: BlueprintKeyboard()
            when {
                own.copy(tabSkips = before.tabSkips) != before || before.tabSkips ->
                    problems.fault(
                        place,
                        "its `keyboard` isn't the one of its component, and a layer inside a copy " +
                            "can only say `tabSkips`: say the rest in the component",
                    )
                own.tabSkips -> focus.skip(place, name)
            }
        }
    }

    /** If a mark in the name of a text, or of a copy or a board around it, says what it is. */
    private fun isMarked(place: BlueprintPlace): Boolean {
        val keys: Set<String> = BlueprintPartMarks.keys(BlueprintKey.Text, part = null, customMarks)
        val name = BlueprintName(place.layer.name, isText = true)
        if (PenpotMarks.keysOf(name.marks).any { it in keys }) return true
        return place.names.dropLast(1).any { around ->
            BlueprintName(around, isText = false).marks.any { mark ->
                val layers: List<String> =
                    mark.substringAfter(":", "").substringBefore("=").split(",").map(String::trim)
                PenpotMarks.keysOf(listOf(mark)).any { it in keys } &&
                    (layers == listOf("") || name.base in layers)
            }
        }
    }

    private fun nestedText(place: BlueprintPlace, seen: BlueprintSeen, edit: BlueprintEdit) {
        if (!place.layer.isText) return
        // What a copy says with its own marks is newer than what it has of its component
        if (BlueprintKey.Text !in seen.own && isMarked(place)) return
        val marks: List<BlueprintMark>? = texts.of(place)
        val ofComponent: List<BlueprintMark>? = texts.ofOrigin(place)
        if (marks == ofComponent) return
        if (marks == null) {
            if (BlueprintKey.Text in seen.own) {
                problems.fault(
                    place,
                    "its `text` takes away what its component says, and doesn't say if it is " +
                        "fixed or data: choose one",
                )
            }
            return
        }
        edit.replace(BlueprintPartMarks.keys(BlueprintKey.Text, part = null, customMarks))
        edit.add(marks)
        // Penpot only says that the copy gives it a name if somebody renames it
        edit.isRenamed = true
    }

    /** A picture that glows, or that turns, in the place of the one of its component. */
    private fun nestedEffects(place: BlueprintPlace, seen: BlueprintSeen, edit: BlueprintEdit) {
        if (BlueprintKey.Effects !in seen.own) return
        val effects: BlueprintEffects = seen.find<BlueprintEffects>() ?: BlueprintEffects()
        if (effects == seen.findInherited<BlueprintEffects>()) return
        edit.replace(BlueprintPartMarks.keys(BlueprintKey.Effects, effects, customMarks))
        edit.add(parts.of(effects, place))
    }

    private fun nestedClick(place: BlueprintPlace, seen: BlueprintSeen, edit: BlueprintEdit) {
        val click: BlueprintClick? = seen.find<BlueprintClick>()
        val ofComponent: BlueprintClick? = seen.findInherited<BlueprintClick>()
        if (click == ofComponent) return
        val why: String? =
            when {
                click == null -> "it takes away the click of its component"
                click.role != null &&
                    ofComponent != null &&
                    click.role != ofComponent.roleOrButton ->
                    "it is clicked as a `${click.roleOrButton.value}`, and its component as a " +
                        "`${ofComponent.roleOrButton.value}`"
                else -> null
            }
        if (why != null) {
            problems.fault(
                place,
                "$why, and a layer inside a copy can only say where its click goes: change the " +
                    "component, or use another one",
            )
            return
        }
        if (click is BlueprintClick.Undecided && ofComponent !is BlueprintClick.Undecided) {
            clicks.undecided(place)
        }
        if (click == null || click is BlueprintClick.Undecided) return
        edit.replace(PenpotMarkSets.ClickMarks)
        edit.add(clicks.destination(click, place))
    }
}
