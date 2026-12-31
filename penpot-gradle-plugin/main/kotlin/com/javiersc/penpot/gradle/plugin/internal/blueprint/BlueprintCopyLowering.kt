package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextChoice

/**
 * Gives what a copy says that its component doesn't: Penpot and the generation already have the
 * rest from the component.
 */
internal class BlueprintCopyLowering(
    private val reader: BlueprintReader,
    private val edits: BlueprintEdits,
    private val texts: BlueprintTextFacts,
    private val clicks: BlueprintClickFacts,
    private val parts: BlueprintPartFacts,
    private val rooms: BlueprintRoomFacts,
    private val focus: BlueprintFocusFacts,
    private val problems: BlueprintProblems,
) {

    /** A copy of a main or of a screen: only what isn't of its component. */
    fun copy(place: BlueprintPlace, seen: BlueprintSeen) {
        val edit: BlueprintEdit = edits.layer(place.layer)
        val name: String = place.layer.name
        copyClick(place, seen, edit, name)
        for ((key: BlueprintKey, own: BlueprintPart?) in seen.own) {
            if (key !in place.kind.says || key == BlueprintKey.Click) continue
            edit.replace(key)
            if (own is BlueprintList) edit.isList = true
            val facts: List<PenpotFact> = own?.let { parts.of(it, place) }.orEmpty()
            val ofComponent: List<PenpotFact> =
                seen.inherited[key]?.let { parts.of(it, place) }.orEmpty()
            val lost: List<PenpotFact> = ofComponent.filter { before ->
                facts.none { it::class == before::class }
            }
            if (lost.isNotEmpty()) {
                problems.fault(
                    place,
                    "its `${key.key}` takes away what its component says, " +
                        "${lost.joinToString(" and ") { "`${it.said}`" }}, " +
                        "and a copy can only add to it: change the component, or use another one",
                )
            }
            edit.add(facts - ofComponent.toSet())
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
        val role: PenpotClickable? = ofComponent?.roleOrButton
        if (BlueprintKey.Click !in seen.own) {
            // A component doesn't say what the app does
            val isSaid: Boolean =
                ofComponent == null || clicks.isOfMain(ofComponent) || component.hasOwnLink
            if (!isSaid) edit.add(clicks.destination(ofComponent, place))
            return
        }
        val click: BlueprintClick? = seen.find<BlueprintClick>()
        if (click == null) {
            edit.replace(BlueprintKey.Click)
            val main: String? = place.main
            when {
                role == null -> Unit
                main == null -> edit.add(PenpotFact.NotClicked)
                else -> edits.variants(place.layer.file, main).add(PenpotFact.LayerNotClicked(name))
            }
            return
        }
        edit.replace(BlueprintKey.Click)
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
        val edit: BlueprintEdit = edits.layer(place.layer)
        val name: String = place.layer.name
        nestedText(place, seen, edit)
        nestedEffects(place, seen, edit)
        nestedAccessibleName(place, seen, edit)
        // A copy says the lines of its own texts, and not of the ones of its copies
        val copy: BlueprintLayer = place.closestCopy?.layer ?: return
        if (BlueprintKey.Room in seen.own) {
            val room: BlueprintRoom? = seen.find<BlueprintRoom>()
            val ofComponent: BlueprintRoom? = seen.findInherited<BlueprintRoom>()
            if (room != ofComponent) {
                edits.layer(copy).add(rooms.ofCopied(room, ofComponent, place, name))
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

    private fun nestedText(place: BlueprintPlace, seen: BlueprintSeen, edit: BlueprintEdit) {
        if (!place.layer.isText) return
        val choice: PenpotTextChoice? = texts.of(place)
        val ofComponent: PenpotTextChoice? = texts.ofOrigin(place)
        if (choice == ofComponent) return
        if (choice == null) {
            if (BlueprintKey.Text in seen.own) {
                problems.fault(
                    place,
                    "its `text` takes away what its component says, and doesn't say if it is " +
                        "fixed or data: choose one",
                )
            }
            return
        }
        edit.add(PenpotFact.Text(choice))
    }

    /** A picture that glows, or that turns, in the place of the one of its component. */
    private fun nestedEffects(place: BlueprintPlace, seen: BlueprintSeen, edit: BlueprintEdit) {
        if (BlueprintKey.Effects !in seen.own) return
        val effects: BlueprintEffects = seen.find<BlueprintEffects>() ?: BlueprintEffects()
        if (effects == seen.findInherited<BlueprintEffects>()) return
        edit.replace(BlueprintKey.Effects)
        edit.add(parts.of(effects, place))
    }

    /**
     * What a clicked layer is for in this copy, as the `+` of a bar that each screen gives a use.
     */
    private fun nestedAccessibleName(
        place: BlueprintPlace,
        seen: BlueprintSeen,
        edit: BlueprintEdit,
    ) {
        val name: BlueprintAccessibleName = seen.find<BlueprintAccessibleName>() ?: return
        if (name == seen.findInherited<BlueprintAccessibleName>()) return
        edit.replace(BlueprintKey.AccessibleName)
        edit.add(parts.of(name, place))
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
        edit.add(clicks.destination(click, place))
    }
}
