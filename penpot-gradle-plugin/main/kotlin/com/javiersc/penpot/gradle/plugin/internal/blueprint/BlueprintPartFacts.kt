package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotKey
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyAction
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyBinding
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Component
import com.javiersc.penpot.gradle.plugin.internal.PenpotStateVariant
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField

/**
 * What the generation knows of the parts of Blueprint which are only of their layer: how it is
 * written, how it moves, and what draws it. The clicks and the texts, which depend on other layers,
 * are in [BlueprintClickFacts] and [BlueprintTextFacts].
 */
internal class BlueprintPartFacts(private val problems: BlueprintProblems) {

    fun of(part: BlueprintPart, place: BlueprintPlace): List<PenpotFact> =
        when (part) {
            is BlueprintField -> field(part, place)
            is BlueprintKeyboard -> keyboard(part)
            is BlueprintEffects -> effects(part, place)
            is BlueprintScroll ->
                if (part == BlueprintScroll.Vertical) emptyList() else listOf(PenpotFact.Scrolls)
            is BlueprintCalendar -> listOf(PenpotFact.Calendar(part.view))
            is BlueprintResponsive ->
                listOfNotNull(variant(part.variant, place)?.let(PenpotFact::Scaled))
            is BlueprintCustom -> listOf(PenpotFact.Custom(part.name))
            is BlueprintNavigation -> listOf(PenpotFact.Navigation)
            is BlueprintNotice -> listOf(PenpotFact.Notice)
            is BlueprintSystemBar -> listOf(PenpotFact.SystemBar(part.bar))
            is BlueprintAccessibleName -> listOf(PenpotFact.AccessibleName(part.words))
            is BlueprintProgress ->
                listOf(PenpotFact.Progress(isHorizontal = part == BlueprintProgress.Width))
            is BlueprintVariantMeaning -> listOf(variants(part, place))
            is BlueprintClick,
            is BlueprintDescription,
            is BlueprintList,
            is BlueprintNative,
            is BlueprintPicture,
            is BlueprintRoom,
            is BlueprintScreen,
            is BlueprintShared,
            is BlueprintText -> emptyList()
        }

    private fun field(field: BlueprintField, place: BlueprintPlace): List<PenpotFact> {
        val type: PenpotTextField =
            when (field.type) {
                BlueprintField.Type.Lines -> PenpotTextField.Multiline
                BlueprintField.Type.Password -> PenpotTextField.Password
                BlueprintField.Type.Search -> PenpotTextField.Search
                BlueprintField.Type.Code -> PenpotTextField.Code
                BlueprintField.Type.Choice -> PenpotTextField.Choice
                BlueprintField.Type.Email -> PenpotTextField.Email
                BlueprintField.Type.Number -> PenpotTextField.Number
                BlueprintField.Type.Amount -> PenpotTextField.Amount
                BlueprintField.Type.Phone -> PenpotTextField.Phone
                BlueprintField.Type.Text,
                // The keyboards of numbers of some phones have no separator of a date
                BlueprintField.Type.Date -> PenpotTextField.Plain
            }
        val focused: PenpotStateVariant? = field.focusedVariant?.let { variant(it, place) }
        val error: PenpotStateVariant? = field.errorVariant?.let { variant(it, place) }
        return listOfNotNull(
            PenpotFact.Field(type),
            focused?.let { PenpotFact.Focused(it, field.duration) },
            field.error?.let { text -> error?.let { PenpotFact.Error(text, it) } },
            PenpotFact.SelectsAll.takeIf { field.selectsAll },
        )
    }

    private fun variants(variants: BlueprintVariantMeaning, place: BlueprintPlace): PenpotFact =
        PenpotFact.Variants(
            selected = variants.selected?.let { variant(it, place) },
            disabled = variants.disabled?.let { variant(it, place) },
            chosenByApp = variants.chosenByApp,
        )

    /** What the code of a [field] of [place] doesn't have. */
    fun checkField(field: BlueprintField, place: BlueprintPlace) {
        if (field.error != null && field.errorVariant == null) {
            problems.fault(
                place,
                "`field.error` says that `${field.error}` has the message of the error, but not " +
                    "how the field is drawn with it: choose its `errorVariant` too",
            )
        }
        if (field.errorVariant != null && field.error == null) {
            problems.fault(
                place,
                "`field.errorVariant` says how the field is drawn with an error, but not which " +
                    "layer has its message: choose its `error` too",
            )
        }
        if (field.duration != null && field.focusedVariant == null) {
            problems.fault(
                place,
                "`field.duration` says that `${field.duration}` is the time of its change, but not " +
                    "how the field is drawn while it is written in: choose its `focusedVariant` too",
            )
        }
    }

    /** All but `tabSkips`, which is said around the layer. */
    private fun keyboard(keyboard: BlueprintKeyboard): List<PenpotFact> {
        val arrows: Map<PenpotKey, PenpotKeyAction> =
            if (!keyboard.arrowsStep) emptyMap()
            else
                mapOf(
                    PenpotKey.ArrowUp to PenpotKeyAction.Increment,
                    PenpotKey.ArrowDown to PenpotKeyAction.Decrement,
                )
        // What one key says is more precise than what all the arrows do
        val keys: List<PenpotFact> =
            (arrows + keyboard.keys).map { (key, action) ->
                PenpotFact.Key(PenpotKeyBinding(key, action))
            }
        return listOfNotNull(
            PenpotFact.StartsFocus.takeIf { keyboard.startsHere },
            keyboard.enter?.let(PenpotFact::Enter),
        ) + keys
    }

    private fun effects(effects: BlueprintEffects, place: BlueprintPlace): List<PenpotFact> =
        listOfNotNull(
            PenpotFact.Spins.takeIf { effects.spins },
            effects.glow?.let(PenpotFact::Glow),
            effects.hover.takeIf { it.isNotEmpty() }?.let(PenpotFact::Hover),
            // The copies have the one of their component
            PenpotFact.ShadowOfPicture.takeIf {
                effects.hasShadowOfPicture && place.kind == BlueprintPlace.Kind.Main
            },
        )

    private fun variant(written: String, place: BlueprintPlace): PenpotStateVariant? =
        PenpotStateVariant.of(written)
            ?: run {
                problems.fault(
                    place,
                    "`$written` isn't a variant: choose one, as `state = focused`",
                )
                null
            }

    /**
     * The official component of Material that a main is, which Blueprint doesn't name: the one that
     * is clicked as this one, by its [role], or that has a list, with [hasList].
     */
    fun material(
        native: BlueprintNative,
        place: BlueprintPlace,
        role: PenpotClickable?,
        hasList: Boolean,
    ): PenpotFact? {
        if (BlueprintNative.System.Apple in native.systems) {
            problems.warning(
                place,
                "`native` has `apple`, and the code draws the component of the design on iOS",
            )
        }
        if (BlueprintNative.System.Material !in native.systems) return null
        val official: PenpotMaterial3Component? =
            PenpotMaterial3Component.entries.singleOrNull {
                it.clickable == role && it.needsList == hasList
            }
        if (official == null) {
            problems.fault(
                place,
                "`native` has `material`, and it is none of the components of Material that the " +
                    "generator has: a tab of a navigation bar, which is clicked as a `tab`, or a " +
                    "navigation bar, which has a list",
            )
        }
        return official?.let(PenpotFact::Official)
    }
}
