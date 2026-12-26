package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant

/** Every variant has the same properties, and no two of them the same values. */
internal object VariantPropertiesRule : PenpotComponentCheck {

    override val id: String = "variant-properties"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val variants: List<PenpotVariant> = subject.component.variants
            val propertyNames: List<String> = subject.propertyNames
            if (subject.namesSeveralComponents) return@findings
            variants
                .filter { it.properties.keys != propertyNames.toSet() }
                .forEach { variant ->
                    violation(
                        PenpotComponentRule.Variants,
                        "the variant ${variant.label()} doesn't have the properties " +
                            "${propertyNames.joinToString { "`$it`" }}: add the ones it lacks",
                    )
                }
            variants
                .groupBy { it.properties }
                .filterValues { it.size > 1 }
                .keys
                .forEach { properties ->
                    violation(
                        PenpotComponentRule.Variants,
                        "${properties.entries.joinToString { "${it.key}=${it.value}" }} is two " +
                            "variants: change a property of one, or delete it",
                    )
                }
        }
}
