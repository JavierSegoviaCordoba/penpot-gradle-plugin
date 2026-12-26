package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant
import com.javiersc.penpot.gradle.plugin.internal.toCamelName
import com.javiersc.penpot.gradle.plugin.internal.toPascalName

/** Properties and their values are valid names of parameters and of enum entries. */
internal object VariantNamesRule : PenpotComponentCheck {

    override val id: String = "variant-names"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val variants: List<PenpotVariant> = subject.component.variants
            val propertyNames: List<String> = subject.propertyNames
            if (subject.namesSeveralComponents) return@findings
            propertyNames.forEach { property ->
                val parameter: String = property.toCamelName()
                if (parameter.isEmpty() || parameter.first().isDigit()) {
                    violation(
                        PenpotComponentRule.Names,
                        "the variant property `$property` is not a valid parameter name: rename " +
                            "it, starting with a letter",
                    )
                }
                variants
                    .mapNotNull { it.properties[property] }
                    .distinct()
                    .groupBy { it.toPascalName() }
                    .forEach { (entry, values) ->
                        if (entry.isEmpty() || entry.first().isDigit()) {
                            violation(
                                PenpotComponentRule.Names,
                                "the variant `$property=${values.first()}` is not a valid enum " +
                                    "entry: start it with a letter",
                            )
                        } else if (values.size > 1) {
                            violation(
                                PenpotComponentRule.Names,
                                "the variants ${values.joinToString { "`$property=$it`" }} are " +
                                    "the same enum entry `$entry`: rename one",
                            )
                        }
                    }
            }
        }
}
