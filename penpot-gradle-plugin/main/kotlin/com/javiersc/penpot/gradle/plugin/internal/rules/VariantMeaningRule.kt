package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotStateVariant

/** What a component says of its variants is of variants and properties that it has. */
internal object VariantMeaningRule : PenpotComponentCheck {

    override val id: String = "variant-meaning"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val said: PenpotFact.Variants = subject.facts.variants ?: return@findings
            val variants = subject.source.variants
            fun missing(name: String, variant: PenpotStateVariant?) {
                if (variant == null || variants.any { variant.isOf(it.properties) }) return
                violation(
                    PenpotComponentRule.Blueprint,
                    "`variants.$name` is `${variant.value}`, and it has no variant with it: choose " +
                        "another one",
                )
            }
            missing("selected", said.selected)
            missing("disabled", said.disabled)
            val properties: Set<String> = variants.flatMap { it.properties.keys }.toSet()
            (said.chosenByApp - properties).forEach { property ->
                violation(
                    PenpotComponentRule.Blueprint,
                    "`variants.chosenByApp` has `$property`, and it has no property with that " +
                        "name: choose one of ${properties.joinToString { "`$it`" }.ifEmpty { "none" }}",
                )
            }
        }
}
