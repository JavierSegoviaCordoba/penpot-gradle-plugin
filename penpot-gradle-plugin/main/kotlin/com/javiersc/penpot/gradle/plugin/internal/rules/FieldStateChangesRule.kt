package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnStates

/** The states of a field only change what does not move its text. */
internal object FieldStateChangesRule : PenpotComponentCheck {

    override val id: String = "field-state-changes"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            (subject.drawnStates.focused.map { it to null } +
                    subject.drawnStates.error.map { it to subject.facts.error?.text })
                .forEach { (state, message) ->
                    val changes: List<String> =
                        state.changes(
                            message,
                            isOverCopy = subject.hasFieldCopy,
                            isSameCopy = { default, drawn ->
                                val states: PenpotDrawnStates? = subject.states[drawn.component]
                                states != null &&
                                    default.component == drawn.component &&
                                    states.properties(default.copyProperties) ==
                                        states.properties(drawn.copyProperties)
                            },
                        )
                    if (changes.isEmpty()) return@forEach
                    violation(
                        PenpotComponentRule.Variants,
                        "the variant ${state.label} changes ${changes.joinToString()}: the " +
                            "states of a field only change its colors, its borders and " +
                            "its message, so nothing moves while it is edited",
                    )
                }
        }
}
