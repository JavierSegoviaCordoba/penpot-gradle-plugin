package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignJson
import com.javiersc.penpot.gradle.plugin.internal.PenpotFocusedChange
import com.javiersc.penpot.gradle.plugin.internal.PenpotKey
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyAction
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyBinding
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarkSets
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Component
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenReferences
import com.javiersc.penpot.gradle.plugin.internal.PenpotScroll
import com.javiersc.penpot.gradle.plugin.internal.PenpotStateVariant
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField

/**
 * The marks that say the same as the parts of Blueprint which are only of their layer: how it is
 * written, how it moves, and what draws it. The clicks and the texts, which depend on other layers,
 * are in [BlueprintClickMarks] and [BlueprintTextMarks].
 */
internal class BlueprintPartMarks(
    private val customMarks: Set<String>,
    private val problems: BlueprintProblems,
) {

    fun of(part: BlueprintPart, place: BlueprintPlace): List<BlueprintMark> =
        when (part) {
            is BlueprintField -> field(part, place)
            is BlueprintKeyboard -> keyboard(part)
            is BlueprintEffects -> effects(part, place)
            is BlueprintScroll ->
                if (part == BlueprintScroll.Vertical) emptyList()
                else listOf(BlueprintMark(PenpotMarks.Scroll, PenpotScroll.Horizontal.value))
            is BlueprintCalendar -> listOf(BlueprintMark(PenpotMarks.Calendar, part.view.value))
            is BlueprintResponsive ->
                variant(part.variant, place)
                    ?.let {
                        listOf(BlueprintMark(PenpotMarks.Scaled, it.value))
                    }
                    .orEmpty()
            is BlueprintCustom -> listOf(custom(part, place))
            is BlueprintNavigation -> listOf(BlueprintMark(PenpotMarks.Navigation))
            is BlueprintNotice -> listOf(BlueprintMark(PenpotMarks.UnderConstruction))
            is BlueprintSystemBar -> listOf(BlueprintMark(systemBar(part)))
            is BlueprintAccessibleName ->
                listOf(BlueprintMark(PenpotMarks.AccessibleName, part.words))
            is BlueprintClick,
            is BlueprintDescription,
            is BlueprintList,
            is BlueprintNative,
            is BlueprintPicture,
            is BlueprintRoom,
            is BlueprintScreen,
            is BlueprintText -> emptyList()
        }

    private fun field(field: BlueprintField, place: BlueprintPlace): List<BlueprintMark> {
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
            BlueprintMark(PenpotMarks.TextField, type.value),
            focused?.let {
                BlueprintMark(PenpotMarks.Focused, PenpotFocusedChange(it, field.duration).value)
            },
            error
                ?.takeIf { field.error != null }
                ?.let {
                    val text: String = BlueprintName(field.error.orEmpty(), isText = true).base
                    BlueprintMark(PenpotMarks.Error, "$text | ${it.value}")
                },
            BlueprintMark(PenpotMarks.SelectOnFocus).takeIf { field.selectsAll },
        )
    }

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
    private fun keyboard(keyboard: BlueprintKeyboard): List<BlueprintMark> {
        val arrows: Map<PenpotKey, PenpotKeyAction> =
            if (!keyboard.arrowsStep) emptyMap()
            else
                mapOf(
                    PenpotKey.ArrowUp to PenpotKeyAction.Increment,
                    PenpotKey.ArrowDown to PenpotKeyAction.Decrement,
                )
        // What one key says is more precise than what all the arrows do
        val keys: List<PenpotKeyBinding> =
            (arrows + keyboard.keys).map { (key, action) -> PenpotKeyBinding(key, action) }
        return listOfNotNull(
            BlueprintMark(PenpotMarks.Focus, "start").takeIf { keyboard.startsHere },
            keyboard.enter?.let { BlueprintMark(PenpotMarks.Enter, it.value) },
        ) + keys.map { BlueprintMark(PenpotMarks.Key, it.value) }
    }

    private fun effects(effects: BlueprintEffects, place: BlueprintPlace): List<BlueprintMark> =
        listOfNotNull(
            BlueprintMark(PenpotMarks.Spin).takeIf { effects.spins },
            effects.glow?.let { BlueprintMark(PenpotMarks.Glow, it.value) },
            effects.hover
                .takeIf { it.isNotEmpty() }
                ?.let { hover ->
                    BlueprintMark(PenpotMarks.PictureHover, hover.joinToString { it.value })
                },
            // The copies have the one of their component
            BlueprintMark(PenpotMarks.ShadowFromImage).takeIf {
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

    /** The mark of the project with the name, or in a main, the one of what nobody generates. */
    private fun custom(custom: BlueprintCustom, place: BlueprintPlace): BlueprintMark {
        val mark: String = PenpotDesignJson.slug(custom.name)
        val isDeclared: Boolean = mark in customMarks
        return if (isDeclared || place.kind != BlueprintPlace.Kind.Main) BlueprintMark(mark)
        else BlueprintMark(PenpotMarks.Codegen, "skip")
    }

    private fun systemBar(bar: BlueprintSystemBar): String =
        when (bar) {
            BlueprintSystemBar.Status -> PenpotScreenReferences.StatusBarMark
            BlueprintSystemBar.Navigation -> PenpotScreenReferences.NavigationBarMark
            BlueprintSystemBar.Pinned -> PenpotScreenReferences.BarInsetMark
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
    ): BlueprintMark? {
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
        return official?.let { BlueprintMark(PenpotMarks.Material, it.officialName) }
    }

    companion object {

        /** The keys of the marks that the [part] of [key] takes the place of. */
        fun keys(
            key: BlueprintKey,
            part: BlueprintPart?,
            customMarks: Set<String>,
        ): Set<String> =
            // Until somebody decides it in Blueprint, a mark can say where a click goes
            if (part is BlueprintClick.Undecided) setOf(PenpotMarks.Clickable)
            else keys(key, customMarks)

        private fun keys(key: BlueprintKey, customMarks: Set<String>): Set<String> =
            when (key) {
                BlueprintKey.Text -> setOf(PenpotMarks.Data, PenpotMarks.Text, PenpotMarks.Plural)
                BlueprintKey.Room -> PenpotMarkSets.RoomMarks
                BlueprintKey.Click -> PenpotMarkSets.ClickMarks + PenpotMarks.Clickable
                BlueprintKey.Scroll -> setOf(PenpotMarks.Scroll)
                BlueprintKey.Field ->
                    setOf(
                        PenpotMarks.TextField,
                        PenpotMarks.Focused,
                        PenpotMarks.Error,
                        PenpotMarks.SelectOnFocus,
                    )
                BlueprintKey.Keyboard ->
                    setOf(PenpotMarks.Focus, PenpotMarks.Enter, PenpotMarks.Key)
                BlueprintKey.Effects ->
                    setOf(PenpotMarks.Spin, PenpotMarks.Glow, PenpotMarks.ShadowFromImage)
                BlueprintKey.Native -> setOf(PenpotMarks.Material)
                BlueprintKey.Calendar -> setOf(PenpotMarks.Calendar)
                BlueprintKey.Custom ->
                    customMarks - PenpotScreenReferences.BarMarks + PenpotMarks.Codegen
                BlueprintKey.Navigation -> setOf(PenpotMarks.Navigation)
                BlueprintKey.Notice -> setOf(PenpotMarks.UnderConstruction)
                BlueprintKey.SystemBar -> PenpotScreenReferences.BarMarks
                BlueprintKey.Responsive -> setOf(PenpotMarks.Scaled)
                BlueprintKey.AccessibleName -> setOf(PenpotMarks.AccessibleName)
                BlueprintKey.List,
                BlueprintKey.Screen,
                BlueprintKey.Picture,
                BlueprintKey.Description -> emptySet()
            }
    }
}
