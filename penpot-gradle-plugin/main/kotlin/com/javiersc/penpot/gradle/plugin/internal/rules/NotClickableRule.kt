package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.ListMark
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.said

/** The layer of each `@not-clickable` is a copy of a clickable component. */
internal object NotClickableRule : PenpotComponentCheck {

    override val id: String = "not-clickable"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.marks.notClickable.forEach { name ->
                val mark: String = PenpotMarks.said(PenpotMarks.NotClickable, name)
                fun layers(shape: PenpotShape, inList: Boolean): List<Pair<PenpotShape, Boolean>> =
                    shape.children.flatMap { child ->
                        val isItem: Boolean = inList || shape.name.trim().endsWith(ListMark)
                        listOf(child to isItem) + layers(child, isItem)
                    }
                val found: List<Pair<PenpotShape, Boolean>> =
                    subject.component.variants
                        .flatMap { layers(it.root, inList = false) }
                        .filter { it.first.name.trim() == name }
                val target: PenpotShape? = found.firstOrNull { it.first.component != null }?.first
                val error: String? =
                    when {
                        found.isEmpty() ->
                            "there is no layer `$name`: write the name of the copy that isn't clicked, " +
                                "or remove it"
                        target == null ->
                            "the layer `$name` isn't a copy of a component, so it isn't clicked: remove " +
                                "it"
                        subject.componentsByName[target.component]?.marks?.clickable == null ->
                            "the copy `$name` is of `${target.component}`, which isn't clicked: " +
                                "remove it"
                        found.any { it.second } ->
                            "the copy `$name` is an item of a list, which the caller draws: remove " +
                                "it"
                        else -> null
                    }
                if (error != null) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the component has `$mark`, and $error",
                    )
                }
            }
        }
}
