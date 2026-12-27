package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.toPascalName

/**
 * A value of a variant property that still has the name that Penpot gives it, as `Value 6`: it is
 * generated as an enum entry that says nothing.
 */
internal object PlaceholderValueRule : PenpotRule<PenpotComponent, String> {

    override val id: String = "placeholder-value"

    private val Placeholder: Regex = Regex("""Value \d+""")

    override fun check(subject: PenpotComponent): List<String> =
        subject.variants
            .flatMap { it.properties.entries }
            .filter { (_, value) -> Placeholder.matches(value) }
            .map { (property, value) -> property to value }
            .distinct()
            .map { (property, value) ->
                "`${subject.name}`: the variant value `$property=$value` is the placeholder of " +
                    "Penpot, so the code has `${value.toPascalName()}`: name it after what it is"
            }
}
