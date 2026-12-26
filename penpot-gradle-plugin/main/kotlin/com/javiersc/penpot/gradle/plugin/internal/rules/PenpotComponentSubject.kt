package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnStates
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemeGroup
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemes
import com.javiersc.penpot.gradle.plugin.internal.PenpotToken
import com.javiersc.penpot.gradle.plugin.internal.SelectedValues

/** What the rules of a component read, before it is drawn. */
internal class PenpotComponentSubject(
    /** Without the variants that no caller chooses, as the ones of a field with the focus. */
    val component: PenpotComponent,
    /** As it is in Penpot, with those variants. */
    val source: PenpotComponent,
    val drawnStates: PenpotDrawnStates,
    /** The variants that no caller chooses, by component. */
    val states: Map<String, PenpotDrawnStates>,
    val functionName: String,
    /** It is a field which is a copy of another one, as the one of a password. */
    val hasFieldCopy: Boolean,
    val componentsByName: Map<String, PenpotComponent>,
    val themes: PenpotThemes,
    val tokensByName: Map<String, PenpotToken>,
    /** The theme group that says if a component is the official one of Material 3. */
    val material3Group: PenpotThemeGroup?,
    /** The layers that the `@lines` of its copies name, null for the only text. */
    val linesOfCopies: Set<String?>,
    /** The texts that `@collapse` hides, in its annotation or in its copies. */
    val collapsedTexts: Set<String>,
    /** The text [String] of the row [PenpotShape] has an icon next to it. */
    val hasIconNextTo: (PenpotShape, String) -> Boolean,
) {
    val marks: PenpotMarks = component.marks

    val propertyNames: List<String> = component.variants.flatMap { it.properties.keys }.distinct()

    /** A variant property says if it is selected or not. */
    val saysSelection: Boolean = propertyNames.any { property ->
        val values: List<String> =
            component.variants.mapNotNull { it.properties[property] }.distinct()
        val on: Int = values.count { it.trim().lowercase() in SelectedValues }
        on > 0 && on < values.size
    }

    /** Several components have its name, so their variants can't be told. */
    val namesSeveralComponents: Boolean =
        component.variants.size > 1 && component.variants.any { it.properties.isEmpty() }

    fun violation(rule: PenpotComponentRule, message: String): PenpotComponentViolation =
        PenpotComponentViolation(component.name, rule, message)
}

/** A rule of a component. */
internal typealias PenpotComponentCheck =
    PenpotRule<PenpotComponentSubject, PenpotComponentViolation>
