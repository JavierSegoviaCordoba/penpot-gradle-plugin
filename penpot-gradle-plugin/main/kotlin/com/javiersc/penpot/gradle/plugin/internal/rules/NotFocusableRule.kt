package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.said

/** The layer of each `@not-focusable` is a clicked board or a copy of a component. */
internal object NotFocusableRule : PenpotComponentCheck {

    override val id: String = "not-focusable"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.marks.notFocusable.forEach { name ->
                val found: List<PenpotShape> =
                    subject.component.variants
                        .flatMap { layersOf(it.root) }
                        .filter { it.name.trim() == name }
                val focusable: Boolean = found.any {
                    (it.clicked != null && it.type == "frame") ||
                        (it.component != null && it.componentKind == PenpotComponentKind.Component)
                }
                val error: String? =
                    when {
                        found.isEmpty() ->
                            "there is no layer `$name`: write the name of the layer that the focus " +
                                "skips, or remove it"
                        !focusable ->
                            "the layer `$name` isn't a clicked board nor a copy of a component, so the focus " +
                                "doesn't stop in it: remove it"
                        else -> null
                    }
                if (error != null) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "`${PenpotMarks.said(PenpotMarks.NotFocusable, name)}`: $error",
                    )
                }
            }
        }
}
